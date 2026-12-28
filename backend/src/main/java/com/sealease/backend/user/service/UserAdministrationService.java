package com.sealease.backend.user.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.branch.dto.BranchRef;
import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.branch.service.BranchService;
import com.sealease.backend.branch.service.InvestorBranchService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.referral.dto.ReferralScheme;
import com.sealease.backend.permission.entity.Permission;
import com.sealease.backend.referral.service.ReferralSchemeService;
import com.sealease.backend.role.entity.Role;
import com.sealease.backend.role.entity.UserRole;
import com.sealease.backend.user.dto.AdminUserDetail;
import com.sealease.backend.user.dto.AdminUserSummary;
import com.sealease.backend.user.dto.UserKind;
import com.sealease.backend.user.dto.UserSearchCriteria;
import com.sealease.backend.user.entity.KycStatus;
import com.sealease.backend.user.entity.User;
import com.sealease.backend.user.entity.UserCodes;
import com.sealease.backend.user.entity.UserProfile;
import com.sealease.backend.user.entity.UserStatus;
import com.sealease.backend.user.event.UserStatusChangedEvent;
import com.sealease.backend.user.repository.UserProfileRepository;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Staff operations on accounts: directory search and suspension. */
@Service
public class UserAdministrationService {

	private final UserProfileRepository profiles;
	private final AuthorityGuard authorityGuard;
	private final AuditService audit;
	private final ApplicationEventPublisher events;
	private final Clock clock;
	private final ReferralSchemeService schemes;
	private final InvestorBranchService investorBranches;
	private final BranchService branches;

	public UserAdministrationService(UserProfileRepository profiles,
			AuthorityGuard authorityGuard, AuditService audit, ApplicationEventPublisher events, Clock clock,
			ReferralSchemeService schemes, InvestorBranchService investorBranches, BranchService branches) {
		this.investorBranches = investorBranches;
		this.branches = branches;
		this.schemes = schemes;
		this.profiles = profiles;
		this.authorityGuard = authorityGuard;
		this.audit = audit;
		this.events = events;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Page<AdminUserSummary> search(UserSearchCriteria criteria, Pageable pageable) {
		Page<UserProfile> page = profiles.findAll(matching(criteria), pageable);
		// Which accounts on the page are investors, in one query (the rest are employees).
		List<UUID> ids = page.getContent().stream().map(p -> p.getUser().getId()).toList();
		Set<UUID> investors = ids.isEmpty() ? Set.of() : profiles.findAll((root, query, cb) -> cb.and(
				root.get("user").get("id").in(ids), investor(root.get("user"), query, cb))).stream()
			.map(p -> p.getUser().getId()).collect(Collectors.toSet());
		Set<UUID> network = schemes.networkInvestorsAmong(investors);
		Map<UUID, BranchRef> branches = investorBranches.of(investors);
		return page.map(p -> AdminUserSummary.from(p,
				investors.contains(p.getUser().getId()) ? UserKind.INVESTOR : UserKind.EMPLOYEE,
				network.contains(p.getUser().getId()) ? ReferralScheme.NETWORK : ReferralScheme.ONLINE,
				branches.get(p.getUser().getId())));
	}

	@Transactional(readOnly = true)
	public AdminUserDetail detail(UUID userId) {
		UserProfile profile = profiles.findByUserId(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
		boolean investor = profiles.count((root, query, cb) -> cb.and(
				cb.equal(root.get("user").get("id"), userId), investor(root.get("user"), query, cb))) > 0;
		return AdminUserDetail.from(profile, investor ? UserKind.INVESTOR : UserKind.EMPLOYEE,
				investor ? schemes.schemeOf(userId) : null,
				investor ? investorBranches.of(userId) : null);
	}

	/** One account; with {@code investorsOnly}, a staff account is not found. */
	@Transactional(readOnly = true)
	public AdminUserDetail detail(UUID userId, boolean investorsOnly) {
		if (investorsOnly && profiles.count((root, query, cb) -> cb.and(
				cb.equal(root.get("user").get("id"), userId), investor(root.get("user"), query, cb))) == 0) {
			throw new ResourceNotFoundException("User", userId);
		}
		return detail(userId);
	}

	/** An employee opens an account's page: every view of someone else's account is audited. */
	@Transactional
	public AdminUserDetail view(UUID viewerId, UUID userId, boolean investorsOnly) {
		AdminUserDetail detail = detail(userId, investorsOnly);
		if (!viewerId.equals(userId)) {
			audit.record(AuditRecord.of(viewerId, AuditAction.USER_PROFILE_VIEWED, "USER", userId));
		}
		return detail;
	}

	/**
	 * Suspends an active account: it is signed out everywhere and, until reactivated, earns nothing - its rent is
	 * held back (credited on reactivation) and the commission it would earn as an upline is forfeited.
	 */
	@Transactional
	public AdminUserDetail suspend(UUID actorId, UUID userId, String reason) {
		return changeStatus(actorId, userId, Set.of(UserStatus.ACTIVE), UserStatus.SUSPENDED, reason,
				AuditAction.USER_SUSPENDED);
	}

	/**
	 * Ends a suspension. One made by someone who may also reopen closed accounts (a super administrator) can only be
	 * ended by someone who may too, so other administrators cannot undo it.
	 */
	@Transactional
	public AdminUserDetail reactivate(UUID actorId, UUID userId, String reason) {
		UUID suspendedBy = profiles.findByUserIdForUpdate(userId).map(p -> p.getUser().getStatusChangedBy()).orElse(null);
		if (suspendedBy != null && authorityGuard.holds(suspendedBy, PermissionCode.USER_DISABLE)
				&& !authorityGuard.holds(actorId, PermissionCode.USER_DISABLE)) {
			throw new BusinessException(ErrorCode.FORBIDDEN,
					"A senior administrator suspended this account, so only a senior administrator can reactivate it");
		}
		return changeStatus(actorId, userId, Set.of(UserStatus.SUSPENDED), UserStatus.ACTIVE, reason,
				AuditAction.USER_REACTIVATED);
	}

	/** Closes an account because its data is to be deleted. Staff block an account by suspending it, not with this. */
	@Transactional
	public AdminUserDetail disable(UUID actorId, UUID userId, String reason) {
		return changeStatus(actorId, userId, Set.of(UserStatus.ACTIVE, UserStatus.SUSPENDED), UserStatus.DISABLED, reason,
				AuditAction.USER_DISABLED);
	}

	/** Enables a disabled account again; the rent held back meanwhile is credited at the next run. */
	@Transactional
	public AdminUserDetail enable(UUID actorId, UUID userId, String reason) {
		return changeStatus(actorId, userId, Set.of(UserStatus.DISABLED), UserStatus.ACTIVE, reason,
				AuditAction.USER_ENABLED);
	}

	/**
	 * Switches an investor between the online and network schemes (see {@link ReferralSchemeService#change}). Not for
	 * staff accounts, nor one's own.
	 */
	@Transactional
	public AdminUserDetail changeInvestorType(UUID actorId, UUID userId, ReferralScheme to, boolean signupsJoinNetwork,
			UUID branchId, String reason) {
		requireInvestorForUpdate(actorId, userId, "Only investors have an investor type");
		if (branchId != null) {
			branches.requireActive(branchId);
		}
		schemes.change(actorId, userId, to, signupsJoinNetwork, branchId, reason.strip());
		return detail(userId);
	}

	/** Moves an investor to another branch, or puts an online investor at one. Not for one's own account. */
	@Transactional
	public AdminUserDetail changeInvestorBranch(UUID actorId, UUID userId, UUID branchId, String reason) {
		requireInvestorForUpdate(actorId, userId, "Only investors belong to a branch");
		branches.requireActive(branchId);
		investorBranches.put(actorId, userId, branchId, reason.strip());
		return detail(userId);
	}

	private void requireInvestorForUpdate(UUID actorId, UUID userId, String otherwise) {
		requireNotSelf(actorId, userId);
		authorityGuard.requireActorCovers(actorId, userId);
		// The account's lock serialises changes to it.
		profiles.findByUserIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
		if (profiles.count((root, query, cb) -> cb.and(
				cb.equal(root.get("user").get("id"), userId), investor(root.get("user"), query, cb))) == 0) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, otherwise);
		}
	}

	private AdminUserDetail changeStatus(UUID actorId, UUID userId, Set<UserStatus> allowed, UserStatus to,
			String reason, AuditAction action) {
		requireNotSelf(actorId, userId);
		authorityGuard.requireActorCovers(actorId, userId);
		UserProfile profile = profiles.findByUserIdForUpdate(userId)
			.orElseThrow(() -> new ResourceNotFoundException("User", userId));
		User user = profile.getUser();
		UserStatus from = user.getStatus();
		if (!allowed.contains(from)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Account is " + from + "; expected " + allowed.stream().map(Enum::name).sorted()
						.collect(Collectors.joining(" or ")));
		}
		user.changeStatus(to, reason.strip(), actorId, clock.instant());
		audit.record(AuditRecord.of(actorId, action, "USER", userId)
			.withOldValue(Map.of("status", from))
			.withNewValue(Map.of("status", to, "reason", reason.strip())));
		// Listeners (session revocation) run in this transaction.
		events.publishEvent(new UserStatusChangedEvent(userId, from, to));
		return detail(userId);
	}

	private static void requireNotSelf(UUID actorId, UUID userId) {
		if (actorId.equals(userId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot perform this action on your own account");
		}
	}

	private static Specification<UserProfile> matching(UserSearchCriteria criteria) {
		return (root, query, cb) -> {
			// Fetch-join for the page query (no N+1); plain join for the count query.
			boolean countQuery = query != null && Long.class == query.getResultType();
			@SuppressWarnings("unchecked")
			Join<UserProfile, User> user = countQuery ? root.join("user")
					: (Join<UserProfile, User>) root.<UserProfile, User>fetch("user");
			List<Predicate> predicates = new ArrayList<>();
			Optional<Long> number = UserCodes.parse(criteria.q());
			if (number.isPresent()) {
				// A readable ID ("SL03500") finds that one account.
				predicates.add(cb.equal(user.get("userNumber"), number.get()));
			}
			else if (criteria.q() != null && !criteria.q().isBlank()) {
				String like = "%" + escapeLike(criteria.q().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(cb.or(
						cb.like(user.get("email"), like, '\\'),
						cb.like(cb.lower(user.get("firstName")), like, '\\'),
						cb.like(cb.lower(user.get("lastName")), like, '\\')));
			}
			if (criteria.status() != null) {
				predicates.add(cb.equal(user.get("status"), criteria.status()));
			}
			if (criteria.kycStatus() != null) {
				predicates.add(cb.equal(root.get("kycStatus"), criteria.kycStatus()));
			}
			if (criteria.emailVerified() != null) {
				Path<Instant> verifiedAt = user.get("emailVerifiedAt");
				predicates.add(criteria.emailVerified() ? cb.isNotNull(verifiedAt) : cb.isNull(verifiedAt));
			}
			if (criteria.investorsOnly() || criteria.kind() == UserKind.INVESTOR) {
				predicates.add(investor(user, query, cb));
			}
			else if (criteria.kind() == UserKind.EMPLOYEE) {
				predicates.add(cb.not(investor(user, query, cb)));
			}
			if (criteria.branches() != null) {
				predicates.add(BranchAccess.belongsTo(user.get("id"), criteria.branches(), query, cb));
			}
			return cb.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** The user is an investor: one of their roles grants the investor portal. */
	private static Predicate investor(Path<User> user, CriteriaQuery<?> query, CriteriaBuilder cb) {
		Subquery<UUID> investors = query.subquery(UUID.class);
		Root<UserRole> userRole = investors.from(UserRole.class);
		Join<Role, Permission> permission = userRole.join("role").join("permissions");
		investors.select(userRole.get("id").get("userId"))
			.where(cb.equal(permission.get("code"), PermissionCode.INVESTOR_PORTAL.name()));
		return user.get("id").in(investors);
	}

	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

}
