package com.sealease.backend.document.service;

import com.sealease.backend.common.crypto.CryptoProperties;
import com.sealease.backend.common.crypto.FieldEncryptor;
import com.sealease.backend.document.entity.DocumentPurpose;
import com.sealease.backend.document.entity.StoredDocument;
import com.sealease.backend.document.repository.StoredDocumentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.unit.DataSize;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** With a bucket configured, documents' encrypted bytes go to S3 and the row keeps only the object key. */
class S3DocumentStorageTest {

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3 };

	private boolean bucketRefusesDeletes;
	/** The bucket, in memory. */
	private final Map<String, byte[]> bucket = new HashMap<>();
	private final S3DocumentStore store = new S3DocumentStore(null, "documents") {
		@Override
		void put(String key, byte[] encrypted) {
			bucket.put(key, encrypted);
		}

		@Override
		byte[] get(String key) {
			return bucket.get(key);
		}

		@Override
		void delete(String key) {
			if (bucketRefusesDeletes) {
				throw new IllegalStateException("AccessDenied");
			}
			bucket.remove(key);
		}
	};

	private final StoredDocumentRepository rows = mock(StoredDocumentRepository.class);
	private final FieldEncryptor encryptor = new FieldEncryptor(new CryptoProperties("a:" + key(), "a", key()));
	private final DocumentService documents = new DocumentService(rows, encryptor,
			new DocumentProperties(DataSize.ofMegabytes(5), new DocumentProperties.S3("documents", "ap-southeast-2")),
			Clock.systemUTC(), store);

	@Test
	void storesTheEncryptedBytesInTheBucketAndReadsThemBack() {
		Map<UUID, StoredDocument> saved = new HashMap<>();
		when(rows.saveAndFlush(any())).thenAnswer(call -> {
			StoredDocument row = call.getArgument(0);
			ReflectionTestUtils.setField(row, "id", UUID.randomUUID());
			saved.put(row.getId(), row);
			return row;
		});
		when(rows.findById(any())).thenAnswer(call -> Optional.ofNullable(saved.get(call.<UUID>getArgument(0))));
		UUID owner = UUID.randomUUID();

		UUID id = documents.store(owner, DocumentPurpose.KYC_SELFIE, PNG);

		StoredDocument row = saved.get(id);
		assertThat(row.getContent()).as("no bytes in the database").isNull();
		assertThat(row.getStorageKey()).startsWith("kyc_selfie/");
		assertThat(bucket).containsOnlyKeys(row.getStorageKey());
		assertThat(bucket.get(row.getStorageKey())).as("encrypted before upload").isNotEqualTo(PNG);
		DocumentContent loaded = documents.load(id);
		assertThat(loaded.bytes()).isEqualTo(PNG);
		assertThat(loaded.contentType()).isEqualTo("image/png");
		assertThat(loaded.ownerUserId()).isEqualTo(owner);
	}

	@Test
	void deletesTheFileOnlyOnceTheTransactionCommits() {
		UUID id = UUID.randomUUID();
		StoredDocument row = pngRow();
		bucket.put("kyc_pan_card/1", PNG);
		when(rows.findById(id)).thenReturn(Optional.of(row));

		List<TransactionSynchronization> pending = inTransaction(() -> documents.delete(id));
		verify(rows).delete(row);
		assertThat(bucket).as("kept until the commit").containsOnlyKeys("kyc_pan_card/1");

		pending.forEach(TransactionSynchronization::afterCommit);
		assertThat(bucket).isEmpty();
	}

	@Test
	void keepsTheFileWhenTheTransactionRollsBack() {
		UUID id = UUID.randomUUID();
		bucket.put("kyc_pan_card/1", PNG);
		when(rows.findById(id)).thenReturn(Optional.of(pngRow()));

		List<TransactionSynchronization> pending = inTransaction(() -> documents.delete(id));
		pending.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

		assertThat(bucket).as("the restored row still finds its file").containsOnlyKeys("kyc_pan_card/1");
	}

	@Test
	void aFileThatCannotBeDeletedAfterTheCommitIsOnlyLogged() {
		UUID id = UUID.randomUUID();
		bucket.put("kyc_pan_card/1", PNG);
		when(rows.findById(id)).thenReturn(Optional.of(pngRow()));
		bucketRefusesDeletes = true;

		List<TransactionSynchronization> pending = inTransaction(() -> documents.delete(id));

		assertThatCode(() -> pending.forEach(TransactionSynchronization::afterCommit)).doesNotThrowAnyException();
		assertThat(bucket).containsOnlyKeys("kyc_pan_card/1");
	}

	private static StoredDocument pngRow() {
		return new StoredDocument(UUID.randomUUID(), DocumentPurpose.KYC_PAN_CARD, "image/png", 3, "x", null, "kyc_pan_card/1",
				Clock.systemUTC().instant());
	}

	/** Runs {@code work} as inside a transaction and returns what it registered to run on commit or rollback. */
	private static List<TransactionSynchronization> inTransaction(Runnable work) {
		TransactionSynchronizationManager.initSynchronization();
		try {
			work.run();
			return List.copyOf(TransactionSynchronizationManager.getSynchronizations());
		}
		finally {
			TransactionSynchronizationManager.clearSynchronization();
		}
	}

	private static String key() {
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		return Base64.getEncoder().encodeToString(key);
	}

}
