package com.sealease.backend.earlyexit.controller;

import com.sealease.backend.earlyexit.dto.AcceptSettlementRequest;
import com.sealease.backend.earlyexit.dto.DeclineRequest;
import com.sealease.backend.earlyexit.dto.EarlyExitRequest;
import com.sealease.backend.earlyexit.dto.EarlyExitResponse;
import com.sealease.backend.earlyexit.service.EarlyExitService;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** An investor's early exits from their investments: asking, and accepting or declining the settlement offered. */
@RestController
@PreAuthorize("hasAuthority('INVESTOR_PORTAL')")
public class EarlyExitController {

	private final EarlyExitService exits;

	public EarlyExitController(EarlyExitService exits) {
		this.exits = exits;
	}

	@GetMapping("/api/v1/early-exits")
	public List<EarlyExitResponse> mine(AuthenticatedUser investor) {
		return exits.mine(investor.userId());
	}

	/** Asks to exit the investment early: opens a ticket and holds its returns back until it is decided. */
	@PostMapping("/api/v1/holdings/{holdingId}/early-exit")
	@ResponseStatus(HttpStatus.CREATED)
	public EarlyExitResponse request(AuthenticatedUser investor, @PathVariable UUID holdingId,
			@Valid @RequestBody EarlyExitRequest request) {
		return exits.request(investor.userId(), holdingId, request.reason());
	}

	/** Accepts the settlement, with the password: the investment ends and a withdrawal of the amount is made. */
	@PostMapping("/api/v1/early-exits/{exitId}/accept")
	public EarlyExitResponse accept(AuthenticatedUser investor, @PathVariable UUID exitId,
			@Valid @RequestBody AcceptSettlementRequest request) {
		return exits.accept(investor.userId(), exitId, request.password());
	}

	/** Declines the settlement, or withdraws the request: the investment carries on. */
	@PostMapping("/api/v1/early-exits/{exitId}/decline")
	public EarlyExitResponse decline(AuthenticatedUser investor, @PathVariable UUID exitId,
			@Valid @RequestBody DeclineRequest request) {
		return exits.decline(investor.userId(), exitId, request.note());
	}

}
