package com.sealease.backend.terms.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.sealease.backend.terms.dto.TermsRequest;
import com.sealease.backend.terms.dto.TermsView;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Numbered versions of a public text (the terms and conditions, the privacy notice), each kept in its own table. The
 * latest is in force. Runs in the caller's transaction.
 */
public final class WordingVersions {

	private final JdbcTemplate jdbc;
	private final String table;
	private final String select;

	/** @param table a table name from the code, never from a request: it goes into the SQL as is */
	public WordingVersions(JdbcTemplate jdbc, String table) {
		this.jdbc = jdbc;
		this.table = table;
		this.select = """
				SELECT t.id, t.version, t.title, t.body, t.created_at,
				       nullif(trim(concat_ws(' ', u.first_name, u.last_name)), '') AS author
				FROM %s t LEFT JOIN users u ON u.id = t.created_by
				ORDER BY t.version DESC LIMIT ?""".formatted(table);
	}

	/** The version in force; empty before the first is saved. */
	public Optional<TermsView.Version> current() {
		return jdbc.query(select, (rs, i) -> version(rs, true), 1).stream().findFirst();
	}

	/** The latest 20 versions, newest first; only the first has its body. */
	public List<TermsView.Version> history() {
		return jdbc.query(select, (rs, i) -> version(rs, i == 0), 20);
	}

	/** Saves the wording as the next version, in force from now on. */
	public TermsView.Version save(UUID actorId, TermsRequest request, Instant now) {
		jdbc.execute("LOCK TABLE " + table + " IN EXCLUSIVE MODE");
		Integer last = jdbc.queryForObject("SELECT max(version) FROM " + table, Integer.class);
		jdbc.update("INSERT INTO " + table + " (id, version, title, body, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?)",
				UUID.randomUUID(), (last == null ? 0 : last) + 1, request.title().strip(), normalise(request.body()), actorId,
				Timestamp.from(now));
		return current().orElseThrow();
	}

	/** Windows line breaks become plain ones, and trailing spaces go, so stored wording is consistent. */
	private static String normalise(String body) {
		return body.replace("\r\n", "\n").lines().map(String::stripTrailing).collect(Collectors.joining("\n")).strip();
	}

	private static TermsView.Version version(ResultSet rs, boolean withBody) throws SQLException {
		return new TermsView.Version(rs.getObject("id", UUID.class), rs.getInt("version"), rs.getString("title"),
				withBody ? rs.getString("body") : null, rs.getTimestamp("created_at").toInstant(), rs.getString("author"));
	}

}
