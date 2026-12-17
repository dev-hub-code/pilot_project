package com.sealease.backend.privacy.breach;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Emails breach notices that were sent off, and tries again those that failed. */
@Component
class BreachNoticeJob {

	private static final Logger log = LoggerFactory.getLogger(BreachNoticeJob.class);

	private final BreachNoticeService notices;

	BreachNoticeJob(BreachNoticeService notices) {
		this.notices = notices;
	}

	@Scheduled(fixedDelayString = "${app.privacy.breach.poll-interval:10s}")
	void run() {
		int sent = notices.sendDue();
		if (sent > 0) {
			log.info("Emailed a breach notice to {} people", sent);
		}
	}

}
