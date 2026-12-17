package com.sealease.backend.document.service;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Moves documents stored in the database, from before the S3 bucket was set up, into the bucket. Each is uploaded as
 * it is (already encrypted), read back and compared, and only then taken out of the database, one at a time. A failure
 * leaves that document where it was, and stops the run until the next one; a crash at worst leaves an unused copy in
 * the bucket.
 */
@Component
public class DocumentMover {

	private static final Logger log = LoggerFactory.getLogger(DocumentMover.class);

	private record Held(UUID id, String purpose, byte[] content) {
	}

	private final JdbcTemplate jdbc;
	private final TransactionTemplate transactions;
	private final S3DocumentStore s3;

	@Autowired
	public DocumentMover(JdbcTemplate jdbc, TransactionTemplate transactions, DocumentService documents) {
		this(jdbc, transactions, documents.s3());
	}

	DocumentMover(JdbcTemplate jdbc, TransactionTemplate transactions, S3DocumentStore s3) {
		this.jdbc = jdbc;
		this.transactions = transactions;
		this.s3 = s3;
	}

	/** How many documents are still in the database. */
	public int remaining() {
		return jdbc.queryForObject("SELECT count(*) FROM stored_documents WHERE storage_key IS NULL", Integer.class);
	}

	/** Moves every document it can; returns how many it moved. Does nothing without a bucket. */
	public int moveAll() {
		if (s3 == null) {
			return 0;
		}
		int moved = 0;
		try {
			while (Boolean.TRUE.equals(transactions.execute(tx -> moveOne()))) {
				moved++;
			}
		}
		catch (RuntimeException ex) {
			log.error("Moving documents to S3 stopped after {}; it is tried again at the next run", moved, ex);
		}
		if (moved > 0) {
			log.info("Moved {} documents from the database to S3; {} left", moved, remaining());
		}
		return moved;
	}

	/** Moves the oldest document still in the database; {@code false} when there is none. */
	private boolean moveOne() {
		Optional<Held> next = jdbc.query("""
				SELECT id, purpose, content FROM stored_documents WHERE storage_key IS NULL
				ORDER BY created_at, id LIMIT 1 FOR UPDATE SKIP LOCKED""",
				(rs, i) -> new Held(rs.getObject(1, UUID.class), rs.getString(2), rs.getBytes(3))).stream().findFirst();
		if (next.isEmpty()) {
			return false;
		}
		Held document = next.get();
		String key = document.purpose().toLowerCase(Locale.ROOT) + "/" + UUID.randomUUID();
		s3.put(key, document.content());
		if (!Arrays.equals(s3.get(key), document.content())) {
			throw new IllegalStateException("The copy of document " + document.id() + " in S3 does not match; it stays in the database");
		}
		jdbc.update("UPDATE stored_documents SET storage_key = ?, content = NULL WHERE id = ?", key, document.id());
		return true;
	}

}
