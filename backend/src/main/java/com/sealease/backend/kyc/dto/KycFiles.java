package com.sealease.backend.kyc.dto;

import org.springframework.web.multipart.MultipartFile;

/**
 * The uploaded documents, in any combination: the Aadhaar card (its front and back as two images, with its number), the
 * PAN card (with its number) and the signature.
 */
public record KycFiles(MultipartFile aadhaarFront, MultipartFile aadhaarBack, MultipartFile panCard, MultipartFile signature) {
}
