package com.sealease.backend.earlyexit.dto;

import jakarta.validation.constraints.Size;

/** The investor declines the offer or withdraws the request; the note is optional. */
public record DeclineRequest(@Size(max = 1000) String note) {
}
