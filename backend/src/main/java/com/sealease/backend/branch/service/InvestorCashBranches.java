package com.sealease.backend.branch.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/** Whether an investor's own branch takes and pays their cash itself. Head Office switches this on per branch. */
@Component
public class InvestorCashBranches {

	/** The branch as an investor needs to find it. */
	public record CashBranch(UUID id, String name, String address) {
	}

	private final JdbcTemplate jdbc;

	public InvestorCashBranches(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** The investor's branch, if it takes cash; empty when the office's own procedure applies. */
	@Transactional(readOnly = true)
	public Optional<CashBranch> collecting(UUID investorId) {
		return branch("cash_collections", investorId);
	}

	/** The investor's branch, if it pays cash out; empty when the office's own procedure applies. */
	@Transactional(readOnly = true)
	public Optional<CashBranch> paying(UUID investorId) {
		return branch("cash_payouts", investorId);
	}

	@Transactional(readOnly = true)
	public String name(UUID branchId) {
		return jdbc.queryForObject("SELECT name FROM branches WHERE id = ?", String.class, branchId);
	}

	private Optional<CashBranch> branch(String enabled, UUID investorId) {
		return jdbc.query("SELECT b.id, b.name, b.address FROM investor_branches ib JOIN branches b ON b.id = ib.branch_id "
				+ "WHERE ib.user_id = ? AND ib.to_at IS NULL AND b.active AND b." + enabled, (rs, i) -> new CashBranch(
						rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("address")), investorId)
			.stream().findFirst();
	}

}
