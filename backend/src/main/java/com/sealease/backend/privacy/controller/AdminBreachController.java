package com.sealease.backend.privacy.controller;

import java.util.List;
import java.util.UUID;

import com.sealease.backend.privacy.breach.BreachNotice;
import com.sealease.backend.privacy.breach.BreachNoticeService;
import com.sealease.backend.privacy.breach.BreachView;
import com.sealease.backend.privacy.breach.SendBreachNotice;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Staff write breach notices and send them to the people affected. */
@RestController
@RequestMapping("/api/v1/admin/breach-notices")
@PreAuthorize("hasAuthority('BREACH_NOTICE_SEND')")
public class AdminBreachController {

	private final BreachNoticeService notices;

	public AdminBreachController(BreachNoticeService notices) {
		this.notices = notices;
	}

	@GetMapping
	public List<BreachView> list() {
		return notices.list();
	}

	@GetMapping("/{id}")
	public BreachView get(@PathVariable UUID id) {
		return notices.get(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public BreachView create(AuthenticatedUser actor, @Valid @RequestBody BreachNotice notice) {
		return notices.create(actor.userId(), notice);
	}

	@PutMapping("/{id}")
	public BreachView update(@PathVariable UUID id, @Valid @RequestBody BreachNotice notice) {
		return notices.update(id, notice);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		notices.delete(id);
	}

	@PostMapping("/{id}/test")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void test(AuthenticatedUser actor, @PathVariable UUID id) {
		notices.test(actor.userId(), id);
	}

	@PostMapping("/{id}/send")
	public BreachView send(AuthenticatedUser actor, @PathVariable UUID id, @RequestBody SendBreachNotice request) {
		return notices.send(actor.userId(), id, request.recipients());
	}

	@PostMapping("/{id}/retry")
	public BreachView retry(@PathVariable UUID id) {
		return notices.retryFailed(id);
	}

}
