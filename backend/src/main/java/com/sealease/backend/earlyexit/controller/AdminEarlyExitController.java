package com.sealease.backend.earlyexit.controller;

import com.sealease.backend.common.api.ReasonRequest;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.earlyexit.dto.EarlyExitResponse;
import com.sealease.backend.earlyexit.dto.SettlementOfferRequest;
import com.sealease.backend.earlyexit.service.EarlyExitService;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Staff's side of early exits, worked on from the request's ticket: finance offers the settlement. */
@RestController
public class AdminEarlyExitController {

	private final EarlyExitService exits;

	public AdminEarlyExitController(EarlyExitService exits) {
		this.exits = exits;
	}

	/** The early exit a ticket is about; 404 when it is about none. */
	@GetMapping("/api/v1/admin/support/tickets/{ticketId}/early-exit")
	@PreAuthorize("hasAnyAuthority('SUPPORT_TICKET_VIEW', 'FINANCE_TICKET_HANDLE')")
	public EarlyExitResponse forTicket(AuthenticatedUser viewer, @PathVariable UUID ticketId) {
		return exits.forTicket(ticketId, financeOnly(viewer, PermissionCode.SUPPORT_TICKET_VIEW))
			.orElseThrow(() -> new ResourceNotFoundException("Early exit for ticket", ticketId));
	}

	/** Sets or revises the settlement amount, once support has handed the ticket to finance. */
	@PostMapping("/api/v1/admin/early-exits/{exitId}/offer")
	@PreAuthorize("hasAuthority('FINANCE_TICKET_HANDLE')")
	public EarlyExitResponse offer(AuthenticatedUser actor, @PathVariable UUID exitId,
			@Valid @RequestBody SettlementOfferRequest request) {
		return exits.offer(actor.userId(), financeOnly(actor, PermissionCode.SUPPORT_TICKET_MANAGE), exitId, request.amount(), request.note());
	}

	/** Turns the request down: the investment carries on and its held-back returns are credited. */
	@PostMapping("/api/v1/admin/early-exits/{exitId}/reject")
	@PreAuthorize("hasAnyAuthority('SUPPORT_TICKET_MANAGE', 'FINANCE_TICKET_HANDLE')")
	public EarlyExitResponse reject(AuthenticatedUser actor, @PathVariable UUID exitId,
			@Valid @RequestBody ReasonRequest request) {
		return exits.reject(actor.userId(), financeOnly(actor, PermissionCode.SUPPORT_TICKET_MANAGE), exitId, request.reason());
	}

	/** Finance-only staff handle just the tickets handed to finance, as on the support pages. */
	private static boolean financeOnly(AuthenticatedUser user, PermissionCode supportPermission) {
		return !user.hasPermission(supportPermission.name());
	}

}
