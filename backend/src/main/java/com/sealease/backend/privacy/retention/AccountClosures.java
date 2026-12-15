package com.sealease.backend.privacy.retention;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.mail.BrandedEmail;
import com.sealease.backend.user.dto.UserAccount;
import com.sealease.backend.user.entity.UserStatus;
import com.sealease.backend.user.event.UserStatusChangedEvent;
import com.sealease.backend.user.service.UserAccountService;
import com.sealease.backend.user.service.UserAdministrationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Closes an account whose owner asked for their data to be deleted. It is disabled at once; {@link DataErasure} erases
 * its data once the retention periods are over. Until then, enabling the account again takes the closing back.
 */
@Service
public class AccountClosures {

	private static final Logger log = LoggerFactory.getLogger(AccountClosures.class);
	private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

	private static final String STAFF = """
			EXISTS (SELECT 1 FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id
			        JOIN permissions p ON p.id = rp.permission_id
			        WHERE ur.user_id = u.id AND p.code <> 'INVESTOR_PORTAL')""";

	/** Told to the person by email: their account is closed, so they can no longer read it on the site. */
	record Closed(String email, String firstName, String answer, LocalDate profileErasedOn, LocalDate recordsErasedOn) {
	}

	private final JdbcTemplate jdbc;
	private final RetentionProperties retention;
	private final UserAdministrationService administration;
	private final UserAccountService accounts;
	private final ApplicationEventPublisher events;
	private final Clock clock;
	private final JavaMailSender mail;
	private final String from;
	private final String appUrl;

	public AccountClosures(JdbcTemplate jdbc, RetentionProperties retention, UserAdministrationService administration,
			UserAccountService accounts, ApplicationEventPublisher events, Clock clock, JavaMailSender mail,
			@Value("${app.notifications.email.from}") String from, @Value("${app.notifications.email.app-url}") String appUrl) {
		this.jdbc = jdbc;
		this.retention = retention;
		this.administration = administration;
		this.accounts = accounts;
		this.events = events;
		this.clock = clock;
		this.mail = mail;
		this.from = from;
		this.appUrl = appUrl.replaceAll("/+$", "");
	}

	@Transactional(readOnly = true)
	public AccountDeletion deletion(UUID userId) {
		return jdbc.queryForObject("""
				SELECT r.created_at, r.due_at, c.closed_at, c.profile_erased_at, c.records_erased_at
				FROM users u LEFT JOIN privacy_closures c ON c.user_id = u.id
				LEFT JOIN LATERAL (SELECT created_at, due_at FROM privacy_requests p
				                   WHERE p.user_id = u.id AND p.request_type = 'DELETION' AND p.status = 'OPEN'
				                   ORDER BY created_at LIMIT 1) r ON TRUE
				WHERE u.id = ?""", (rs, i) -> {
			Instant closed = instant(rs.getTimestamp(3));
			LocalDate day = closed == null ? null : LocalDate.ofInstant(closed, ZONE);
			return new AccountDeletion(instant(rs.getTimestamp(1)), instant(rs.getTimestamp(2)), closed,
					day == null || retention.account() == null ? null : day.plus(retention.account()),
					day == null || retention.records() == null ? null : day.plus(retention.records()),
					instant(rs.getTimestamp(4)), instant(rs.getTimestamp(5)));
		}, userId);
	}

	private static Instant instant(Timestamp at) {
		return at == null ? null : at.toInstant();
	}

	/** The account, if its deletion can be asked for: refused for an employee's, and for one already closed for deletion. */
	@Transactional(readOnly = true)
	public UserAccount requireDeletable(UUID userId) {
		UserAccount account = accounts.getAccount(userId);
		if (holds(userId, STAFF)) {
			throw refused("This is an employee's account. Suspend it when they leave");
		}
		if (holds(userId, "EXISTS (SELECT 1 FROM privacy_closures c WHERE c.user_id = u.id)")) {
			throw refused("This account is already closed and its deletion scheduled");
		}
		return account;
	}

	/** @param answer what staff wrote to the person */
	@Transactional(propagation = Propagation.MANDATORY)
	public void close(UUID actorId, UUID userId, String answer) {
		if (!retention.coversAccounts() || !retention.enabled()) {
			throw refused("Automatic deletion is not switched on yet, so the data would never be deleted. Leave the request open, or decline it and say why the data must be kept");
		}
		if (holds(userId, STAFF)) {
			throw refused("This is an employee's account. Remove their staff roles first");
		}
		if (holds(userId, AccountTies.ANY)) {
			throw refused("The account still has a running investment, an unpaid order, a withdrawal or refund in progress, or money in it. Settle those first");
		}
		UserAccount account = accounts.getAccount(userId);
		if (account.status() != UserStatus.DISABLED) {
			administration.disable(actorId, userId, "Closed: the owner asked for their data to be deleted");
		}
		Instant now = clock.instant();
		jdbc.update("INSERT INTO privacy_closures (user_id, closed_at) VALUES (?, ?) ON CONFLICT (user_id) DO NOTHING", userId,
				Timestamp.from(now));
		LocalDate today = LocalDate.ofInstant(now, ZONE);
		events.publishEvent(new Closed(account.email(), account.firstName(), answer, today.plus(retention.account()),
				today.plus(retention.records())));
	}

	/** Enabling a closed account keeps its data; once its profile is erased there is nothing to come back to. */
	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onStatusChanged(UserStatusChangedEvent event) {
		if (event.newStatus() != UserStatus.ACTIVE) {
			return;
		}
		Integer erased = jdbc.queryForObject(
				"SELECT count(*) FROM privacy_closures WHERE user_id = ? AND profile_erased_at IS NOT NULL", Integer.class,
				event.userId());
		if (erased != null && erased > 0) {
			throw refused("This account was closed and its data deleted. It cannot be opened again");
		}
		jdbc.update("DELETE FROM privacy_closures WHERE user_id = ?", event.userId());
	}

	@TransactionalEventListener
	public void tell(Closed closed) {
		BrandedEmail.Builder email = BrandedEmail.builder("Your SeaLease account is closed", appUrl)
			.preheader("We closed your account, as you asked.")
			.greeting(closed.firstName())
			.paragraph("You asked us to delete your personal data. We have closed your account, and you can no longer sign in.");
		closed.answer().lines().filter(line -> !line.isBlank()).forEach(email::paragraph);
		email.paragraph("We will delete your profile after " + DAY.format(closed.profileErasedOn())
				+ ". Records the law has us keep, such as identity documents, payments and invoices, are kept until at least "
				+ DAY.format(closed.recordsErasedOn()) + " and then deleted.")
			.note("If you did not ask for this, contact us as soon as you can.");
		try {
			mail.send(email.build().message(from, closed.email()));
		}
		catch (MailException ex) {
			log.error("Could not email a person that their account was closed", ex);
		}
	}

	private boolean holds(UUID userId, String condition) {
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT " + condition + " FROM users u WHERE u.id = ?", Boolean.class, userId));
	}

	private static BusinessException refused(String message) {
		return new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, message);
	}

}
