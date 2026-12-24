package com.sealease.backend.branch.dto;

import java.util.UUID;

/** @param managerId the employee they report to; null for nobody */
public record StaffManagerRequest(UUID managerId) {
}
