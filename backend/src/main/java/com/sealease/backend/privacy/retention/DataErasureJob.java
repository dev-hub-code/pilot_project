package com.sealease.backend.privacy.retention;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once a day, deletes personal data past its retention period (app.privacy.retention), when that is switched on. */
@Component
class DataErasureJob {

	private static final Logger log = LoggerFactory.getLogger(DataErasureJob.class);

	private final DataErasure erasure;

	DataErasureJob(DataErasure erasure) {
		this.erasure = erasure;
	}

	@Scheduled(cron = "${app.privacy.retention.cron:0 0 4 * * *}", zone = "${app.display.time-zone:Asia/Kolkata}")
	void run() {
		RetentionStatus.Due deleted = erasure.run();
		if (deleted.total() > 0) {
			log.info("Deleted personal data past its retention period: {}", deleted);
		}
	}

}
