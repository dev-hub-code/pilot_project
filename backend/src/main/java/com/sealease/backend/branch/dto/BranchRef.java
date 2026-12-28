package com.sealease.backend.branch.dto;

import java.util.UUID;

/** The branch someone belongs to, as shown beside their name. */
public record BranchRef(UUID id, String name, boolean active) {
}
