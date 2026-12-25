package com.sealease.backend.branchcash;

import com.sealease.backend.branchcash.BranchCash.Closing;
import com.sealease.backend.branchcash.BranchCash.ClosingRequest;
import com.sealease.backend.branchcash.BranchCash.NoteRequest;
import com.sealease.backend.common.api.PageResponse;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Branches' daily closings: the cash counted against the book, and Head Office's decision on it. */
@RestController
@RequestMapping("/api/v1/admin/branch-cash")
@PreAuthorize("hasAuthority('BRANCH_CASH_VIEW')")
public class DayClosingController {

	private final DayClosingService closings;

	public DayClosingController(DayClosingService closings) {
		this.closings = closings;
	}

	/** {@code waiting}: only those Head Office has yet to decide, oldest first; otherwise all, latest first. */
	@GetMapping("/closings")
	public PageResponse<Closing> list(AuthenticatedUser viewer, @RequestParam(defaultValue = "false") boolean waiting,
			@RequestParam(required = false) UUID branchId, @PageableDefault(size = 20) Pageable pageable) {
		return PageResponse.from(closings.list(viewer, waiting, branchId, pageable));
	}

	/** Closes the branch's day. Asking again returns the same closing. */
	@PostMapping("/{branchId}/closings")
	@PreAuthorize("hasAuthority('BRANCH_CASH_MANAGE')")
	public Closing close(AuthenticatedUser actor, @PathVariable UUID branchId, @Valid @RequestBody ClosingRequest request) {
		return closings.close(actor, branchId, request);
	}

	/** The cash agreed. */
	@PostMapping("/closings/{closingId}/accept")
	@PreAuthorize("hasAnyAuthority('BRANCH_DAY_REVIEW', 'BRANCH_CASH_APPROVE')")
	public Closing accept(AuthenticatedUser actor, @PathVariable UUID closingId, @Valid @RequestBody NoteRequest request) {
		return closings.accept(actor, closingId, request.note());
	}

	/** Corrects the book by the difference, with what was found. */
	@PostMapping("/closings/{closingId}/settle")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	public Closing settle(AuthenticatedUser actor, @PathVariable UUID closingId, @Valid @RequestBody NoteRequest request) {
		return closings.settle(actor, closingId, request.note());
	}

	/** Opens the day again, while no cash has moved since. */
	@PostMapping("/closings/{closingId}/reopen")
	@PreAuthorize("hasAuthority('BRANCH_CASH_APPROVE')")
	public Closing reopen(AuthenticatedUser actor, @PathVariable UUID closingId, @Valid @RequestBody NoteRequest request) {
		return closings.reopen(actor, closingId, request.note());
	}

}
