package com.sealease.backend.branchcash;

import com.sealease.backend.branchcash.BranchCash.BankAccount;
import com.sealease.backend.branchcash.BranchCash.Book;
import com.sealease.backend.branchcash.BranchCash.CountRequest;
import com.sealease.backend.branchcash.BranchCash.Destination;
import com.sealease.backend.branchcash.BranchCash.SettingsRequest;
import com.sealease.backend.branchcash.BranchCash.Movement;
import com.sealease.backend.branchcash.BranchCash.MovementRequest;
import com.sealease.backend.branchcash.BranchCash.NoteRequest;
import com.sealease.backend.branchcash.BranchCash.Position;
import com.sealease.backend.branchcash.BranchCash.ResolveRequest;
import com.sealease.backend.branchcash.BranchCash.SendRequest;
import com.sealease.backend.common.api.PageResponse;
import com.sealease.backend.common.web.IdempotencyKey;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Branch cash books, and the cash that moves between branches, Head Office and the bank. */
@RestController
@RequestMapping("/api/v1/admin/branch-cash")
@PreAuthorize("hasAuthority('BRANCH_CASH_VIEW')")
public class BranchCashController {

	private final BranchCashService cash;
	private final BranchDayService days;

	public BranchCashController(BranchCashService cash, BranchDayService days) {
		this.days = days;
		this.cash = cash;
	}

	/** Every branch the viewer sees, with its cash now. */
	@GetMapping
	public List<Position> positions(AuthenticatedUser viewer) {
		return cash.positions(viewer);
	}

	/** One day of every branch the viewer sees, side by side; today unless another day is given. */
	@GetMapping("/days")
	public BranchDayService.Days days(AuthenticatedUser viewer,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
		return days.days(viewer, day);
	}

	/** One day of a branch's book; today unless another day is given. */
	@GetMapping("/{branchId}/book")
	public Book book(AuthenticatedUser viewer, @PathVariable UUID branchId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
		return cash.book(viewer, branchId, day);
	}

	/** Its limits, and whether it takes and pays investors' cash. */
	@PutMapping("/{branchId}/settings")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void saveSettings(AuthenticatedUser actor, @PathVariable UUID branchId, @Valid @RequestBody SettingsRequest request) {
		cash.saveSettings(actor, branchId, request);
	}

	/** The company accounts cash can be paid into or taken out of. */
	@GetMapping("/bank-accounts")
	@PreAuthorize("hasAuthority('BRANCH_CASH_MANAGE')")
	public List<BankAccount> bankAccounts() {
		return cash.bankAccounts();
	}

	/** The active branches, by name, to choose where a transfer goes. */
	@GetMapping("/destinations")
	@PreAuthorize("hasAuthority('BRANCH_CASH_MANAGE')")
	public List<Destination> destinations() {
		return cash.destinations();
	}

	/** Open movements, longest waiting first; or the finished ones, latest first. */
	@GetMapping("/movements")
	public PageResponse<Movement> movements(AuthenticatedUser viewer, @RequestParam(defaultValue = "true") boolean open,
			@RequestParam(required = false) UUID branchId, @PageableDefault(size = 25) Pageable pageable) {
		return PageResponse.from(cash.movements(viewer, open, branchId, pageable));
	}

	/** Asks for cash, a transfer, an expense or a correction, or records a bank deposit already made. */
	@PostMapping("/movements")
	@PreAuthorize("hasAuthority('BRANCH_CASH_MANAGE')")
	@ResponseStatus(HttpStatus.CREATED)
	public Movement request(AuthenticatedUser actor, @RequestHeader(value = IdempotencyKey.HEADER, required = false) String key,
			@Valid @RequestBody MovementRequest request) {
		return cash.request(actor, IdempotencyKey.require(key), request);
	}

	@PostMapping("/movements/{movementId}/approve")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	public Movement approve(AuthenticatedUser actor, @PathVariable UUID movementId, @Valid @RequestBody NoteRequest request) {
		return cash.approve(actor, movementId, request.note());
	}

	/** Refuses it, or takes an approval back while the cash is still there. */
	@PostMapping("/movements/{movementId}/reject")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	public Movement reject(AuthenticatedUser actor, @PathVariable UUID movementId, @Valid @RequestBody NoteRequest request) {
		return cash.reject(actor, movementId, request.note());
	}

	@PostMapping("/movements/{movementId}/cancel")
	@PreAuthorize("hasAuthority('BRANCH_CASH_MANAGE')")
	public Movement cancel(AuthenticatedUser actor, @PathVariable UUID movementId) {
		return cash.cancel(actor, movementId);
	}

	/** The cash leaves: sent on its way, or an expense paid. */
	@PostMapping("/movements/{movementId}/send")
	@PreAuthorize("hasAuthority('BRANCH_CASH_MANAGE')")
	public Movement send(AuthenticatedUser actor, @PathVariable UUID movementId, @Valid @RequestBody SendRequest request) {
		return cash.send(actor, movementId, request);
	}

	/** The receiver counted it, or accounts found the deposit in the bank. */
	@PostMapping("/movements/{movementId}/count")
	@PreAuthorize("hasAnyAuthority('BRANCH_CASH_MANAGE', 'BRANCH_DEPOSIT_CONFIRM')")
	public Movement count(AuthenticatedUser actor, @PathVariable UUID movementId, @Valid @RequestBody CountRequest request) {
		return cash.count(actor, movementId, request.amount(), request.note());
	}

	/** Head Office settles a count that did not match. */
	@PostMapping("/movements/{movementId}/resolve")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	public Movement resolve(AuthenticatedUser actor, @PathVariable UUID movementId, @Valid @RequestBody ResolveRequest request) {
		return cash.resolve(actor, movementId, request);
	}

}
