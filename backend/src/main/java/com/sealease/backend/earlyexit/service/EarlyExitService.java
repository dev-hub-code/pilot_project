package com.sealease.backend.earlyexit.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyProperties;
import com.sealease.backend.earlyexit.dto.EarlyExitResponse;
import com.sealease.backend.earlyexit.entity.EarlyExit;
import com.sealease.backend.earlyexit.entity.EarlyExitStatus;
import com.sealease.backend.earlyexit.repository.EarlyExitRepository;
import com.sealease.backend.earning.service.PayoutService;
import com.sealease.backend.helpdesk.dto.OpenTicketRequest;
import com.sealease.backend.helpdesk.entity.RelatedType;
import com.sealease.backend.helpdesk.entity.SupportTeam;
import com.sealease.backend.helpdesk.entity.TicketCategory;
import com.sealease.backend.helpdesk.service.SupportService;
import com.sealease.backend.investment.dto.HoldingLabel;
import com.sealease.backend.investment.entity.Holding;
import com.sealease.backend.investment.entity.HoldingStatus;
import com.sealease.backend.investment.repository.HoldingRepository;
import com.sealease.backend.investment.service.HoldingService;
import com.sealease.backend.user.service.UserAccountService;
import com.sealease.backend.withdrawal.entity.Withdrawal;
import com.sealease.backend.withdrawal.service.WithdrawalRequestService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Early exit from an investment before its term ends.
 * <ol>
 * <li>The investor asks, from the investment: a ticket is opened about it, and from that moment the investment's
 * returns (and the uplines' commission on them, which is paid only on returns credited) are held back.</li>
 * <li>Support hands the ticket to finance (as any ticket is handed over), or turns the request down.</li>
 * <li>Finance offers a settlement amount on the ticket; it may revise it until the investor decides.</li>
 * <li>The investor accepts it, with their password: the investment ends where its returns stopped, and the amount is
 * paid by a withdrawal that goes through the usual review and approvals, with no fee or tax.</li>
 * </ol>
 * If the investor declines (or withdraws the request) or staff turn it down, the investment carries on, and the
 * returns held back meanwhile are credited at the next run, with the commission on them.
 */
@Service
public class EarlyExitService {

	private static final String ENTITY = "EARLY_EXIT";

	private final EarlyExitRepository exits;
	private final HoldingRepository holdingRows;
	private final HoldingService holdings;
	private final PayoutService payouts;
	private final SupportService support;
	private final WithdrawalRequestService withdrawals;
	private final UserAccountService accounts;
	private final AuditService audit;
	private final MoneyProperties money;
	private final TransactionTemplate transactions;
	private final Clock clock;

	public EarlyExitService(EarlyExitRepository exits, HoldingRepository holdingRows, HoldingService holdings,
			PayoutService payouts, SupportService support, WithdrawalRequestService withdrawals,
			UserAccountService accounts, AuditService audit, MoneyProperties money, TransactionTemplate transactions,
			Clock clock) {
		this.exits = exits;
		this.holdingRows = holdingRows;
		this.holdings = holdings;
		this.payouts = payouts;
		this.support = support;
		this.withdrawals = withdrawals;
		this.accounts = accounts;
		this.audit = audit;
		this.money = money;
		this.transactions = transactions;
		this.clock = clock;
	}

	// --------------------------------------------------------------------------- investor

	/** The investor's early exit requests, latest first. */
	@Transactional(readOnly = true)
	public List<EarlyExitResponse> mine(UUID userId) {
		return views(exits.findByUserIdOrderByRequestedAtDesc(userId));
	}

	/** The investor asks to leave a running investment: opens its ticket and holds its returns back. */
	@Transactional
	public EarlyExitResponse request(UUID userId, UUID holdingId, String reason) {
		// The holding's lock serialises two requests for it, and a request with the payout sweep ending its term.
		Holding holding = holdingRows.findByIdForUpdate(holdingId)
			.filter(h -> h.getUserId().equals(userId))
			.orElseThrow(() -> new ResourceNotFoundException("Investment", holdingId));
		if (holding.getStatus() != HoldingStatus.ACTIVE) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, holding.getStatus() == HoldingStatus.AWAITING_ACCEPTANCE
					? "This investment has not started yet: its term starts when you accept the agreement"
					: "This investment has ended");
		}
		if (exits.existsByHoldingIdAndStatusIn(holdingId, EarlyExitStatus.OPEN)) {
			throw new BusinessException(ErrorCode.CONFLICT, "You have already asked to exit this investment early");
		}
		HoldingLabel label = label(holdingId);
		String why = reason.strip();
		UUID ticketId = support.open(userId, new OpenTicketRequest("Early exit: " + label.productTitle(),
				TicketCategory.INVESTMENT, null, RelatedType.HOLDING, holdingId,
				"I would like to exit my investment in " + label.productTitle() + " (" + label.amount().display() + ") early.\n\n"
						+ "Reason: " + why), List.of()).ticket().id();
		EarlyExit exit = exits.saveAndFlush(new EarlyExit(holdingId, userId, ticketId, why, clock.instant()));
		audit.record(AuditRecord.of(userId, AuditAction.EARLY_EXIT_REQUESTED, ENTITY, exit.getId())
			.withNewValue(Map.of("holdingId", holdingId.toString(), "ticketId", ticketId.toString(), "reason", why)));
		return view(exit);
	}

	/**
	 * The investor accepts the settlement. The password is checked first in a transaction of its own (a wrong one counts
	 * towards the sign-in lockout); the rest is one transaction: the withdrawal is made, the investment ends, the ticket
	 * is resolved.
	 */
	public EarlyExitResponse accept(UUID userId, UUID exitId, String password) {
		mineOrNotFound(userId, exitId);
		accounts.confirmPassword(userId, password);
		return transactions.execute(status -> {
			EarlyExit exit = lockMine(userId, exitId);
			if (exit.getStatus() != EarlyExitStatus.OFFERED) {
				throw new BusinessException(ErrorCode.CONFLICT, exit.getStatus() == EarlyExitStatus.REQUESTED
						? "Finance has not offered a settlement yet" : "This early exit is already decided");
			}
			Money amount = exit.offer();
			Instant now = clock.instant();
			Withdrawal withdrawal = withdrawals.submitSettlement(userId, exitId, amount);
			payouts.endEarly(exit.getHoldingId(), now);
			holdings.exitEarly(userId, exit.getHoldingId(), exitId, now);
			exit.accept(withdrawal.getId(), now);
			exits.flush();
			support.resolveByCustomer(userId, exit.getTicketId(), "I accept the settlement of " + amount.display()
					+ ". It is being paid as withdrawal " + withdrawal.getReference() + ".");
			audit.record(AuditRecord.of(userId, AuditAction.EARLY_EXIT_ACCEPTED, ENTITY, exitId)
				.withNewValue(Map.of("amount", amount.toString(), "withdrawalId", withdrawal.getId().toString(),
						"reference", withdrawal.getReference(), "holdingId", exit.getHoldingId().toString())));
			return view(exit);
		});
	}

	/** The investor declines the offer, or withdraws the request: the investment carries on. */
	@Transactional
	public EarlyExitResponse decline(UUID userId, UUID exitId, String note) {
		EarlyExit exit = lockMine(userId, exitId);
		boolean offered = exit.getStatus() == EarlyExitStatus.OFFERED;
		String said = note == null || note.isBlank() ? null : note.strip();
		exit.decline(said, clock.instant());
		exits.flush();
		support.resolveByCustomer(userId, exit.getTicketId(),
				(offered ? "I decline the settlement offer and keep my investment." : "I withdraw my early exit request.")
						+ (said == null ? "" : "\n\n" + said));
		audit.record(AuditRecord.of(userId, AuditAction.EARLY_EXIT_DECLINED, ENTITY, exitId)
			.withNewValue(said == null ? Map.of("offered", offered) : Map.of("offered", offered, "note", said)));
		return view(exit);
	}

	// ----------------------------------------------------------------------------- staff

	/** The early exit a ticket is about, if any. Finance only sees tickets handed to it. */
	@Transactional(readOnly = true)
	public Optional<EarlyExitResponse> forTicket(UUID ticketId, boolean financeOnly) {
		if (financeOnly && support.teamOf(ticketId) != SupportTeam.FINANCE) {
			return Optional.empty();
		}
		return exits.findByTicketId(ticketId).map(this::view);
	}

	/** Finance sets (or revises) the settlement amount, once the ticket has been handed to it; the investor is told. */
	@Transactional
	public EarlyExitResponse offer(UUID actorId, boolean financeOnly, UUID exitId, java.math.BigDecimal amount, String note) {
		EarlyExit exit = lock(exitId);
		if (support.teamOf(exit.getTicketId()) != SupportTeam.FINANCE) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Support hands this ticket to finance before a settlement is offered");
		}
		if (actorId.equals(exit.getUserId())) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot settle your own early exit");
		}
		if (amount.stripTrailingZeros().scale() > 0) {
			// It may be paid in cash, and nobody hands over paise.
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Offer a whole number of rupees");
		}
		Money settlement = Money.of(amount, money.defaultCurrency());
		String said = note == null || note.isBlank() ? null : note.strip();
		boolean revised = exit.getStatus() == EarlyExitStatus.OFFERED;
		exit.offer(actorId, settlement, said, clock.instant());
		exits.flush();
		// A public reply: the ticket waits on the investor, who is notified. Finance must be working on the ticket.
		support.staffReply(actorId, financeOnly, exit.getTicketId(),
				(revised ? "We have revised the settlement for your early exit to " : "We can settle your early exit at ")
						+ settlement.display() + "." + (said == null ? "" : "\n\n" + said)
						+ "\n\nAccept or decline it under Portfolio. Until you decide, this investment's returns stay on hold;"
						+ " if you accept, they are not paid; if you decline, it carries on and the returns held back are credited.",
				false, List.of());
		audit.record(AuditRecord.of(actorId, AuditAction.EARLY_EXIT_OFFERED, ENTITY, exitId)
			.withNewValue(said == null ? Map.of("amount", settlement.toString(), "revised", revised)
					: Map.of("amount", settlement.toString(), "revised", revised, "note", said)));
		return view(exit);
	}

	/** Staff turn the request down: the investment carries on and the returns held back are credited. */
	@Transactional
	public EarlyExitResponse reject(UUID actorId, boolean financeOnly, UUID exitId, String reason) {
		EarlyExit exit = lock(exitId);
		if (financeOnly && support.teamOf(exit.getTicketId()) != SupportTeam.FINANCE) {
			throw new ResourceNotFoundException("Early exit", exitId);
		}
		if (actorId.equals(exit.getUserId())) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot decide your own early exit");
		}
		String why = reason.strip();
		exit.reject(actorId, why, clock.instant());
		exits.flush();
		support.resolveWithNote(actorId, exit.getTicketId(), "We cannot take your early exit request: " + why
				+ "\n\nYour investment carries on, and the returns held back while we looked at it are credited at the next run.");
		audit.record(AuditRecord.of(actorId, AuditAction.EARLY_EXIT_REJECTED, ENTITY, exitId)
			.withNewValue(Map.of("reason", why)));
		return view(exit);
	}

	// ----------------------------------------------------------------------------- internal

	private EarlyExit lock(UUID exitId) {
		return exits.findByIdForUpdate(exitId).orElseThrow(() -> new ResourceNotFoundException("Early exit", exitId));
	}

	private EarlyExit lockMine(UUID userId, UUID exitId) {
		EarlyExit exit = lock(exitId);
		if (!exit.getUserId().equals(userId)) {
			throw new ResourceNotFoundException("Early exit", exitId);
		}
		return exit;
	}

	private void mineOrNotFound(UUID userId, UUID exitId) {
		if (exits.findById(exitId).filter(e -> e.getUserId().equals(userId)).isEmpty()) {
			throw new ResourceNotFoundException("Early exit", exitId);
		}
	}

	private HoldingLabel label(UUID holdingId) {
		return holdings.labels(List.of(holdingId)).get(holdingId);
	}

	private EarlyExitResponse view(EarlyExit exit) {
		return views(List.of(exit)).getFirst();
	}

	private List<EarlyExitResponse> views(List<EarlyExit> list) {
		Set<UUID> ids = list.stream().map(EarlyExit::getHoldingId).collect(Collectors.toSet());
		Map<UUID, HoldingLabel> labels = ids.isEmpty() ? Map.of() : holdings.labels(ids);
		return list.stream()
			.map(e -> EarlyExitResponse.from(e, Optional.ofNullable(labels.get(e.getHoldingId()))
				.map(HoldingLabel::productTitle).orElse(null)))
			.toList();
	}

}
