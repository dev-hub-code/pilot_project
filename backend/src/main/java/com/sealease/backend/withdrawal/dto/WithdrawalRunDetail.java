package com.sealease.backend.withdrawal.dto;

import java.util.List;

/** A payout run and every withdrawal in it, with who each one pays. */
public record WithdrawalRunDetail(WithdrawalRunResponse run, List<WithdrawalResponse> withdrawals) {
}
