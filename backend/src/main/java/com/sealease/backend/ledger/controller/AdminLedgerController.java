package com.sealease.backend.ledger.controller;

import com.sealease.backend.approval.entity.ApprovalType;
import com.sealease.backend.approval.service.ApprovalService;
import com.sealease.backend.common.api.PageResponse;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.web.IdempotencyKey;
import com.sealease.backend.ledger.dto.AdjustmentRequest;
import com.sealease.backend.ledger.dto.LedgerAccountResponse;
import com.sealease.backend.ledger.dto.LedgerEntryResponse;
import com.sealease.backend.ledger.dto.TrialBalanceLine;
import com.sealease.backend.ledger.service.AccountType;
import com.sealease.backend.ledger.service.LedgerService;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.role.service.UserRoleService;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.user.service.UserAccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/ledger")
public class AdminLedgerController {

	private final LedgerService ledger;
	private final ApprovalService approvals;
	private final UserAccountService accounts;
	private final UserRoleService roles;

	public AdminLedgerController(ApprovalService approvals, LedgerService ledger, UserAccountService accounts,
			UserRoleService roles) {
		this.accounts = accounts;
		this.roles = roles;
		this.ledger = ledger;
		this.approvals = approvals;
	}

	@GetMapping("/accounts")
	@PreAuthorize("hasAnyAuthority('FINANCE_VIEW', 'LEDGER_VIEW')")
	public PageResponse<LedgerAccountResponse> accounts(@RequestParam(required = false) AccountType type,
			@RequestParam(required = false) UUID userId, @PageableDefault(size = 50) Pageable pageable) {
		return PageResponse.from(ledger.accounts(type, userId, pageable));
	}

	@GetMapping("/accounts/{accountId}")
	@PreAuthorize("hasAnyAuthority('FINANCE_VIEW', 'LEDGER_VIEW')")
	public LedgerAccountResponse account(@PathVariable UUID accountId) {
		return ledger.account(accountId);
	}

	@GetMapping("/accounts/{accountId}/entries")
	@PreAuthorize("hasAnyAuthority('FINANCE_VIEW', 'LEDGER_VIEW')")
	public PageResponse<LedgerEntryResponse> entries(@PathVariable UUID accountId,
			@PageableDefault(size = 50) Pageable pageable) {
		return PageResponse.from(ledger.entries(accountId, pageable));
	}

	@GetMapping("/trial-balance")
	@PreAuthorize("hasAnyAuthority('FINANCE_VIEW', 'LEDGER_VIEW')")
	public List<TrialBalanceLine> trialBalance() {
		return ledger.trialBalance();
	}

	/** The investor an adjustment is for, by the ID people use ("SL03500") or their email. */
	@GetMapping("/investors")
	@PreAuthorize("hasAuthority('FINANCE_ADJUST')")
	public LedgerInvestor investor(@RequestParam @Size(max = 254) String q) {
		return accounts.findIdExactly(q)
			.filter(id -> roles.authoritiesOf(id).permissions().contains(PermissionCode.INVESTOR_PORTAL.name()))
			.map(accounts::getAccount)
			.map(a -> new LedgerInvestor(a.id(), a.userCode(), (a.firstName() + " " + a.lastName()).strip()))
			.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "No investor has this ID or email"));
	}

	public record LedgerInvestor(UUID id, String userCode, String name) {
	}

	@PostMapping("/adjustments")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('FINANCE_ADJUST')")
	public LedgerAccountResponse adjust(AuthenticatedUser actor,
			@RequestHeader(IdempotencyKey.HEADER) String idempotencyKey,
			@Valid @RequestBody AdjustmentRequest request) {
		approvals.requireDirectAllowed(ApprovalType.LEDGER_ADJUSTMENT);
		return ledger.adjust(actor.userId(), request, idempotencyKey);
	}

}
