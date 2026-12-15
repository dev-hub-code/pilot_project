package com.sealease.backend.privacy.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import com.sealease.backend.common.mail.BrandedEmail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Emails a person that staff recorded a deletion request for them, so they can object if it was not them. Sent whatever
 * their notification settings: they may be suspended and unable to see it in the app.
 */
@Component
class RecordedRequestMail {

	private static final Logger log = LoggerFactory.getLogger(RecordedRequestMail.class);
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

	record Recorded(String email, String firstName, LocalDate receivedOn, LocalDate answerBy) {
	}

	private final JavaMailSender mail;
	private final String from;
	private final String appUrl;

	RecordedRequestMail(JavaMailSender mail, @Value("${app.notifications.email.from}") String from,
			@Value("${app.notifications.email.app-url}") String appUrl) {
		this.mail = mail;
		this.from = from;
		this.appUrl = appUrl.replaceAll("/+$", "");
	}

	@TransactionalEventListener
	void tell(Recorded recorded) {
		BrandedEmail email = BrandedEmail.builder("Your request to delete your data", appUrl)
			.preheader("We recorded your request to close your SeaLease account.")
			.greeting(recorded.firstName())
			.paragraph("You asked us on " + DAY.format(recorded.receivedOn())
					+ " to close your SeaLease account and delete your personal data. We have recorded your request.")
			.paragraph("Nothing has been deleted yet. We will answer by " + DAY.format(recorded.answerBy()) + ".")
			.note("If you did not ask for this, or have changed your mind, contact us as soon as you can.")
			.build();
		try {
			mail.send(email.message(from, recorded.email()));
		}
		catch (MailException ex) {
			log.error("Could not email a person that a deletion request was recorded for them", ex);
		}
	}

}
