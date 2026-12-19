package com.sealease.backend.document.service;

import com.sealease.backend.common.crypto.FieldEncryptor;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.document.entity.DocumentPurpose;
import com.sealease.backend.document.entity.StoredDocument;
import com.sealease.backend.document.repository.StoredDocumentRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * Encrypted document storage. File type is decided from the file's magic bytes, never from the
 * client-supplied name or Content-Type, and only JPEG and PNG images are accepted for new uploads (PDFs stored
 * earlier still load). Each file is
 * encrypted with a context bound to its owner and purpose, and its SHA-256 is checked on read.
 * The encrypted bytes go to the S3 bucket when one is configured ({@code app.documents.s3.bucket}),
 * otherwise into the database; documents stored either way stay readable.
 */
@Service
@EnableConfigurationProperties(DocumentProperties.class)
public class DocumentService {

	private static final Logger LOG = LoggerFactory.getLogger(DocumentService.class);

	/** What a new upload may be: a JPG or PNG image. */
	private static final java.util.Set<String> IMAGE_TYPES = java.util.Set.of("image/jpeg", "image/png");
	/** Identity and bank documents may also be a PDF, as people often have them (an e-PAN, a bank statement). */
	private static final java.util.Set<String> DOCUMENT_TYPES = java.util.Set.of("application/pdf", "image/jpeg", "image/png");
	/**
	 * The uploads that may be a PDF. Not the signature, which is drawn into the lease agreement and so must be an
	 * image, nor support attachments, which are shown as images.
	 */
	private static final java.util.Set<DocumentPurpose> PDF_ALLOWED = java.util.EnumSet.of(DocumentPurpose.KYC_AADHAAR_CARD,
			DocumentPurpose.KYC_AADHAAR_FRONT, DocumentPurpose.KYC_AADHAAR_BACK, DocumentPurpose.KYC_PAN_CARD,
			DocumentPurpose.BANK_STATEMENT, DocumentPurpose.CANCELLED_CHEQUE, DocumentPurpose.BANK_PASSBOOK);
	private static final byte[] PDF = { '%', 'P', 'D', 'F', '-' };
	private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' };

	private final StoredDocumentRepository documents;
	private final FieldEncryptor encryptor;
	private final DocumentProperties properties;
	private final Clock clock;
	private final S3DocumentStore s3;

	@Autowired
	public DocumentService(StoredDocumentRepository documents, FieldEncryptor encryptor, DocumentProperties properties,
			Clock clock) {
		this(documents, encryptor, properties, clock,
				properties.s3().enabled() ? new S3DocumentStore(properties.s3()) : null);
	}

	DocumentService(StoredDocumentRepository documents, FieldEncryptor encryptor, DocumentProperties properties,
			Clock clock, S3DocumentStore s3) {
		this.documents = documents;
		this.encryptor = encryptor;
		this.properties = properties;
		this.clock = clock;
		this.s3 = s3;
	}

	/** The bucket, or {@code null} when documents are kept in the database. */
	S3DocumentStore s3() {
		return s3;
	}

	@PreDestroy
	void close() {
		if (s3 != null) {
			s3.close();
		}
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public UUID store(UUID ownerUserId, DocumentPurpose purpose, MultipartFile file) {
		byte[] bytes = read(file);
		return store(ownerUserId, purpose, bytes);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public UUID store(UUID ownerUserId, DocumentPurpose purpose, byte[] bytes) {
		if (bytes.length == 0) {
			throw invalid(purpose, "is empty");
		}
		if (bytes.length > properties.maxFileSize().toBytes()) {
			throw invalid(purpose, "exceeds the maximum size of " + properties.maxFileSize().toMegabytes() + " MB");
		}
		String contentType = detectContentType(bytes);
		// Set.of rejects null lookups, so an unrecognised file is checked first.
		boolean pdfAllowed = PDF_ALLOWED.contains(purpose);
		if (contentType == null || !(pdfAllowed ? DOCUMENT_TYPES : IMAGE_TYPES).contains(contentType)) {
			throw invalid(purpose, pdfAllowed ? "must be a PDF, JPG or PNG file" : "must be a JPG or PNG image");
		}
		byte[] encrypted = encryptor.encryptBytes(bytes, context(ownerUserId, purpose));
		String key = null;
		if (s3 != null) {
			// Uploaded before the row is saved: if saving fails, an unreferenced (encrypted) object is all that is left.
			key = purpose.name().toLowerCase(Locale.ROOT) + "/" + UUID.randomUUID();
			s3.put(key, encrypted);
		}
		// Flushed so rows referencing it by id (e.g. kyc_documents) can be inserted safely.
		StoredDocument saved = documents.saveAndFlush(new StoredDocument(ownerUserId, purpose, contentType, bytes.length,
				sha256(bytes), key == null ? encrypted : null, key, clock.instant()));
		return saved.getId();
	}

	@Transactional(readOnly = true)
	public DocumentContent load(UUID documentId) {
		StoredDocument document = documents.findById(documentId)
			.orElseThrow(() -> new ResourceNotFoundException("Document", documentId));
		byte[] bytes = encryptor.decryptBytes(encryptedBytes(document),
				context(document.getOwnerUserId(), document.getPurpose()));
		if (!sha256(bytes).equals(document.getSha256())) {
			throw new IllegalStateException("Integrity check failed for document " + documentId);
		}
		return new DocumentContent(document.getId(), document.getOwnerUserId(), document.getPurpose(),
				document.getContentType(), bytes);
	}

	/**
	 * Deletes a document for good; rows that refer to it must go first. The stored file is deleted only once the
	 * caller's transaction has committed: deleted earlier, a later failure would roll the row back to point at a file
	 * that is gone. If deleting the file then fails, the key is logged, to delete by hand (the bucket itself keeps a
	 * deleted file's old version for 30 days in any case).
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void delete(UUID documentId) {
		StoredDocument document = documents.findById(documentId).orElse(null);
		if (document == null) {
			return;
		}
		String key = document.getStorageKey();
		if (key != null && s3 == null) {
			throw new IllegalStateException("Document " + documentId + " is in S3, but no bucket is configured");
		}
		documents.delete(document);
		documents.flush();
		if (key != null) {
			S3DocumentStore store = s3;
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					try {
						store.delete(key);
					}
					catch (RuntimeException e) {
						LOG.error("Document {} was deleted, but not its file in S3: delete key {} by hand", documentId,
								key, e);
					}
				}
			});
		}
	}

	private byte[] encryptedBytes(StoredDocument document) {
		if (document.getStorageKey() == null) {
			return document.getContent();
		}
		if (s3 == null) {
			throw new IllegalStateException("Document " + document.getId() + " is in S3, but no bucket is configured");
		}
		return s3.get(document.getStorageKey());
	}

	public static String detectContentType(byte[] bytes) {
		if (startsWith(bytes, PDF)) {
			return "application/pdf";
		}
		if (startsWith(bytes, JPEG)) {
			return "image/jpeg";
		}
		if (startsWith(bytes, PNG)) {
			return "image/png";
		}
		return null;
	}

	private static boolean startsWith(byte[] bytes, byte[] prefix) {
		return bytes.length >= prefix.length && Arrays.equals(bytes, 0, prefix.length, prefix, 0, prefix.length);
	}

	private static String context(UUID ownerUserId, DocumentPurpose purpose) {
		return "stored_document|" + ownerUserId + "|" + purpose;
	}

	private byte[] read(MultipartFile file) {
		if (file.getSize() > properties.maxFileSize().toBytes()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED,
					"File exceeds the maximum size of " + properties.maxFileSize().toMegabytes() + " MB");
		}
		try {
			return file.getBytes();
		}
		catch (IOException ex) {
			throw new BusinessException(ErrorCode.MALFORMED_REQUEST, "Uploaded file could not be read", ex);
		}
	}

	private static BusinessException invalid(DocumentPurpose purpose, String problem) {
		return new BusinessException(ErrorCode.VALIDATION_FAILED, "Document " + purpose + " " + problem);
	}

	private static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
