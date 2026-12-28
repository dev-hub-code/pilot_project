package com.sealease.backend.investorcare;

import com.sealease.backend.common.api.PageResponse;
import com.sealease.backend.investorcare.InvestorCare.FollowUp;
import com.sealease.backend.investorcare.InvestorCare.FollowUpRequest;
import com.sealease.backend.investorcare.InvestorCare.FollowUpView;
import com.sealease.backend.investorcare.InvestorCare.Maturity;
import com.sealease.backend.investorcare.InvestorCare.Note;
import com.sealease.backend.investorcare.InvestorCare.NoteRequest;
import com.sealease.backend.investorcare.InvestorCare.OutcomeRequest;
import com.sealease.backend.investorcare.InvestorCare.Overview;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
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

@RestController
@Validated
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasAuthority('INVESTOR_CARE')")
public class InvestorCareController {

	private final InvestorCareService care;

	public InvestorCareController(InvestorCareService care) {
		this.care = care;
	}

	@GetMapping("/users/{userId}/overview")
	public Overview overview(AuthenticatedUser viewer, @PathVariable UUID userId) {
		return care.overview(viewer, userId);
	}

	@GetMapping("/users/{userId}/notes")
	public List<Note> notes(AuthenticatedUser viewer, @PathVariable UUID userId) {
		return care.notes(viewer, userId);
	}

	@PostMapping("/users/{userId}/notes")
	@ResponseStatus(HttpStatus.CREATED)
	public void addNote(AuthenticatedUser actor, @PathVariable UUID userId, @Valid @RequestBody NoteRequest request) {
		care.addNote(actor, userId, request.body());
	}

	@GetMapping("/users/{userId}/follow-ups")
	public List<FollowUp> investorFollowUps(AuthenticatedUser viewer, @PathVariable UUID userId) {
		return care.followUps(viewer, userId);
	}

	@PostMapping("/users/{userId}/follow-ups")
	@ResponseStatus(HttpStatus.CREATED)
	public void addFollowUp(AuthenticatedUser actor, @PathVariable UUID userId, @Valid @RequestBody FollowUpRequest request) {
		care.addFollowUp(actor, userId, request);
	}

	@GetMapping("/follow-ups")
	public PageResponse<FollowUp> followUps(AuthenticatedUser viewer, @RequestParam(defaultValue = "DUE") FollowUpView view,
			@RequestParam(defaultValue = "false") boolean mine, @PageableDefault(size = 25) Pageable pageable) {
		return PageResponse.from(care.followUps(viewer, view, mine, pageable));
	}

	@PostMapping("/follow-ups/{followUpId}/complete")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void complete(AuthenticatedUser actor, @PathVariable UUID followUpId, @Valid @RequestBody OutcomeRequest request) {
		care.complete(actor, followUpId, request.outcome());
	}

	@GetMapping("/maturities")
	public PageResponse<Maturity> maturities(AuthenticatedUser viewer,
			@RequestParam(defaultValue = "90") @Min(1) @Max(3650) int days, @PageableDefault(size = 25) Pageable pageable) {
		return PageResponse.from(care.maturities(viewer, days, pageable));
	}

}
