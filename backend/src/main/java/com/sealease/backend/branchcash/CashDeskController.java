package com.sealease.backend.branchcash;

import com.sealease.backend.branchcash.BranchCash.DeskItem;
import com.sealease.backend.branchcash.BranchCash.DeskRecord;
import com.sealease.backend.branchcash.BranchCash.HandOverRequest;
import com.sealease.backend.branchcash.BranchCash.Kind;
import com.sealease.backend.branchcash.BranchCash.MoveRequest;
import com.sealease.backend.branchcash.BranchCash.TakeCashRequest;
import com.sealease.backend.common.api.PageResponse;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** A branch's cash desk: investors' cash taken, paid out and handed back. */
@RestController
@RequestMapping("/api/v1/admin/branch-cash")
@PreAuthorize("hasAuthority('BRANCH_CASH_VIEW')")
public class CashDeskController {

	private final CashDeskService desk;

	public CashDeskController(CashDeskService desk) {
		this.desk = desk;
	}

	/** What the branch can do for its investors now, longest waiting first; {@code q}: a reference or an investor. */
	@GetMapping("/{branchId}/desk")
	public List<DeskItem> waiting(AuthenticatedUser viewer, @PathVariable UUID branchId, @RequestParam(required = false) String q) {
		return desk.waiting(viewer, branchId, q);
	}

	/** Investors' cash that changed hands at the branch, latest first. */
	@GetMapping("/{branchId}/desk/records")
	public PageResponse<DeskRecord> records(AuthenticatedUser viewer, @PathVariable UUID branchId,
			@PageableDefault(size = 25) Pageable pageable) {
		return PageResponse.from(desk.records(viewer, branchId, pageable));
	}

	/** The receipt to print for the investor (PDF). */
	@GetMapping("/desk-records/{recordId}/receipt")
	public ResponseEntity<byte[]> receipt(AuthenticatedUser viewer, @PathVariable UUID recordId) {
		CashDeskService.Receipt receipt = desk.receipt(viewer, recordId);
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(receipt.filename()).build().toString())
			.body(receipt.content());
	}

	/** Takes an investor's cash for a payment. Asking again returns the same record. */
	@PostMapping("/{branchId}/desk/payments/{paymentId}/take")
	@PreAuthorize("hasAuthority('BRANCH_CASH_DESK')")
	public DeskRecord take(AuthenticatedUser actor, @PathVariable UUID branchId, @PathVariable UUID paymentId,
			@Valid @RequestBody TakeCashRequest request) {
		return desk.take(actor, branchId, paymentId, request);
	}

	/** Hands an investor back the cash of a payment, once Head Office approved the refund. */
	@PostMapping("/{branchId}/desk/payments/{paymentId}/hand-back")
	@PreAuthorize("hasAuthority('BRANCH_CASH_DESK')")
	public DeskRecord handBack(AuthenticatedUser actor, @PathVariable UUID branchId, @PathVariable UUID paymentId,
			@Valid @RequestBody HandOverRequest request) {
		return desk.handBack(actor, branchId, paymentId, request);
	}

	/** Pays an approved withdrawal in cash: its exact amount, to its own investor. */
	@PostMapping("/{branchId}/desk/withdrawals/{withdrawalId}/pay")
	@PreAuthorize("hasAuthority('BRANCH_CASH_DESK')")
	public DeskRecord pay(AuthenticatedUser actor, @PathVariable UUID branchId, @PathVariable UUID withdrawalId,
			@Valid @RequestBody HandOverRequest request) {
		return desk.pay(actor, branchId, withdrawalId, request);
	}

	/** Head Office has another branch take the cash of a payment. */
	@PostMapping("/{branchId}/desk/payments/{paymentId}/move")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void movePayment(AuthenticatedUser actor, @PathVariable UUID branchId, @PathVariable UUID paymentId,
			@Valid @RequestBody MoveRequest request) {
		desk.move(actor, branchId, Kind.INVESTOR_IN, paymentId, request);
	}

	/** Head Office has another branch pay a cash withdrawal. */
	@PostMapping("/{branchId}/desk/withdrawals/{withdrawalId}/move")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void moveWithdrawal(AuthenticatedUser actor, @PathVariable UUID branchId, @PathVariable UUID withdrawalId,
			@Valid @RequestBody MoveRequest request) {
		desk.move(actor, branchId, Kind.INVESTOR_OUT, withdrawalId, request);
	}

}
