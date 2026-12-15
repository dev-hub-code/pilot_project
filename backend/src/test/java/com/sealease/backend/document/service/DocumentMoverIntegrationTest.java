package com.sealease.backend.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.sealease.backend.common.crypto.FieldEncryptor;
import com.sealease.backend.document.entity.DocumentPurpose;
import com.sealease.backend.document.repository.StoredDocumentRepository;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.TestApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** Documents kept in the database from before the bucket existed are moved into it, intact. */
@IntegrationTest
class DocumentMoverIntegrationTest {

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 7, 7, 7 };

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private TransactionTemplate transactions;
	@Autowired
	private DocumentService documents;
	@Autowired
	private StoredDocumentRepository rows;
	@Autowired
	private FieldEncryptor encryptor;
	@Autowired
	private DocumentProperties properties;
	@Autowired
	private Clock clock;

	/** The bucket, in memory. */
	private final Map<String, byte[]> bucket = new HashMap<>();
	private boolean bucketCorrupts;
	private boolean bucketDown;
	private final S3DocumentStore store = new S3DocumentStore(null, "documents") {
		@Override
		void put(String key, byte[] encrypted) {
			if (bucketDown) {
				throw new IllegalStateException("AccessDenied");
			}
			bucket.put(key, bucketCorrupts ? new byte[] { 1 } : encrypted.clone());
		}

		@Override
		byte[] get(String key) {
			return bucket.get(key);
		}
	};

	private UUID id;

	@BeforeEach
	void setUp() throws Exception {
		UUID owner = new TestApi(mvc, jdbc).register().id();
		id = transactions.execute(tx -> documents.store(owner, DocumentPurpose.KYC_SELFIE, PNG));
	}

	/** The database is shared, and the rest of the suite has no bucket: put back what was moved. */
	@AfterEach
	void putBack() {
		bucket.forEach((key, bytes) -> jdbc.update("UPDATE stored_documents SET content = ?, storage_key = NULL WHERE storage_key = ?", bytes, key));
	}

	@Test
	void movesEachDocumentIntactAndItStillOpens() {
		int before = mover().remaining();
		assertThat(before).isPositive();

		assertThat(mover().moveAll()).isEqualTo(before);

		assertThat(mover().remaining()).isZero();
		Map<String, Object> row = jdbc.queryForMap("SELECT content, storage_key FROM stored_documents WHERE id = ?", id);
		assertThat(row.get("content")).isNull();
		assertThat(bucket).containsKey((String) row.get("storage_key"));
		assertThat((String) row.get("storage_key")).startsWith("kyc_selfie/");
		DocumentService withBucket = new DocumentService(rows, encryptor, properties, clock, store);
		assertThat(transactions.execute(tx -> withBucket.load(id)).bytes()).isEqualTo(PNG);
		assertThat(mover().moveAll()).as("nothing left to move").isZero();
	}

	@Test
	void aBadCopyOrAnUnreachableBucketLeavesTheDocumentsWhereTheyWere() {
		int before = mover().remaining();
		bucketCorrupts = true;
		assertThat(mover().moveAll()).isZero();
		bucketCorrupts = false;
		bucketDown = true;
		assertThat(mover().moveAll()).isZero();
		assertThat(mover().remaining()).isEqualTo(before);
		assertThat(transactions.execute(tx -> documents.load(id)).bytes()).isEqualTo(PNG);
		bucket.clear();
	}

	@Test
	void withoutABucketItDoesNothing() {
		assertThat(new DocumentMover(jdbc, transactions, documents).moveAll()).isZero();
		assertThat(jdbc.queryForObject("SELECT storage_key FROM stored_documents WHERE id = ?", String.class, id)).isNull();
	}

	private DocumentMover mover() {
		return new DocumentMover(jdbc, transactions, store);
	}


}
