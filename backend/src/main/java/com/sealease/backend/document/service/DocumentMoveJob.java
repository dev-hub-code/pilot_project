package com.sealease.backend.document.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Moves documents still in the database into S3 shortly after start, then hourly, which costs one query once done. */
@Component
class DocumentMoveJob {

	private final DocumentMover mover;

	DocumentMoveJob(DocumentMover mover) {
		this.mover = mover;
	}

	@Scheduled(initialDelayString = "${app.documents.move-initial-delay:2m}", fixedDelayString = "${app.documents.move-interval:1h}")
	void run() {
		mover.moveAll();
	}

}
