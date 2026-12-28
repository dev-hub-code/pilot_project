package com.sealease.backend.withdrawal;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.InvestorFixtures;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Finance fills in a batch's bank sheet with the bank's results and uploads it: the whole batch is recorded at once. */
@IntegrationTest
class BatchResultsIntegrationTest {

	private static final int ID = 1;
	private static final int ACCOUNT = 4;
	private static final int AMOUNT = 6;
	private static final int STATUS = 7;
	private static final int UTR = 8;
	private static final int REMARKS = 9;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private InvestorFixtures investors;
	private Account finance;
	private Account approver;
	private Account reviewer;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
		finance = api.staff("HO_FINANCE_EXECUTIVE");
		approver = api.staff("HO_FINANCE_MANAGER");
		reviewer = api.staff("HO_WITHDRAWAL_EXECUTIVE");
	}

	@Test
	void oneSheetPaysAndFailsAWholeBatchAndUploadingItAgainChangesNothing() throws Exception {
		List<String> ids = List.of(approved("300"), approved("400"), approved("500"));
		String batch = initiate(ids);
		List<List<String>> sheet = download(batch);
		assertThat(sheet).hasSize(4);
		String utr = utr();
		set(sheet, ids.get(0), "Paid", utr, "");
		set(sheet, ids.get(1), "FAILED", "", "Account closed");

		preview(finance, batch, sheet).andExpect(status().isOk())
			.andExpect(jsonPath("$.paid").value(1)).andExpect(jsonPath("$.paidTotal.amount").value("300.00"))
			.andExpect(jsonPath("$.failed").value(1)).andExpect(jsonPath("$.failedTotal.amount").value("400.00"))
			.andExpect(jsonPath("$.unchanged").value(1)).andExpect(jsonPath("$.rows.length()").value(2))
			.andExpect(jsonPath("$.problems").isEmpty());
		assertThat(ids).allSatisfy(id -> assertThat(state(id)).isEqualTo("PROCESSING"));

		record(finance, batch, sheet).andExpect(status().isOk()).andExpect(jsonPath("$.paid").value(1));
		assertThat(ids.stream().map(this::state)).containsExactly("PAID", "FAILED", "PROCESSING");
		assertThat(jdbc.queryForObject("SELECT payout_reference FROM withdrawals WHERE id = ?::uuid", String.class, ids.get(0)))
			.isEqualTo(utr);
		assertThat(jdbc.queryForObject("SELECT ticket_id FROM withdrawals WHERE id = ?::uuid", UUID.class, ids.get(1))).isNotNull();
		assertThat(payouts(ids.get(0))).isEqualTo(1);
		assertThat(batchState(batch)).isEqualTo("SENT");

		// The same sheet again: nothing is paid twice, and no second copy is kept.
		record(finance, batch, sheet).andExpect(status().isOk())
			.andExpect(jsonPath("$.paid").value(0)).andExpect(jsonPath("$.unchanged").value(3));
		assertThat(payouts(ids.get(0))).isEqualTo(1);
		assertThat(uploads(batch)).isEqualTo(1);

		// The last one, and the batch closes. The upload is audited.
		set(sheet, ids.get(2), "SUCCESS", utr(), "");
		record(finance, batch, sheet).andExpect(status().isOk());
		assertThat(batchState(batch)).isEqualTo("CLOSED");
		assertThat(api.auditCount("WITHDRAWAL_BATCH_RECONCILED", UUID.fromString(batch))).isEqualTo(2);
		record(finance, batch, sheet).andExpect(status().isOk()).andExpect(jsonPath("$.unchanged").value(3));
	}

	@Test
	void oneWrongRowRefusesTheWholeSheet() throws Exception {
		List<String> ids = List.of(approved("300"), approved("400"));
		String batch = initiate(ids);
		List<List<String>> good = download(batch);
		set(good, ids.get(0), "PAID", utr(), "");

		List<List<String>> amount = copy(good);
		row(amount, ids.get(1)).set(AMOUNT, "4000");
		set(amount, ids.get(1), "PAID", utr(), "");
		problem(batch, amount, "amount is not");

		List<List<String>> account = copy(good);
		row(account, ids.get(1)).set(ACCOUNT, "999999999999");
		set(account, ids.get(1), "PAID", utr(), "");
		problem(batch, account, "account number is not");

		List<List<String>> noUtr = copy(good);
		set(noUtr, ids.get(1), "PAID", "", "");
		problem(batch, noUtr, "Enter the bank's reference");

		List<List<String>> sameUtr = copy(good);
		set(sameUtr, ids.get(1), "PAID", row(good, ids.get(0)).get(UTR).toLowerCase(), "");
		problem(batch, sameUtr, "also given for");

		List<List<String>> noReason = copy(good);
		set(noReason, ids.get(1), "FAILED", "", "");
		problem(batch, noReason, "Remarks why");

		List<List<String>> word = copy(good);
		set(word, ids.get(1), "Maybe", "", "");
		problem(batch, word, "PAID, FAILED or blank");

		List<List<String>> twice = copy(good);
		twice.add(new ArrayList<>(row(good, ids.get(0))));
		problem(batch, twice, "more than once");

		List<List<String>> foreign = copy(good);
		row(foreign, ids.get(1)).set(ID, "WD-999999");
		problem(batch, foreign, "not in WB-");

		assertThat(ids).allSatisfy(id -> assertThat(state(id)).isEqualTo("PROCESSING"));
		assertThat(uploads(batch)).isZero();
	}

	@Test
	void aBankReferenceUsedInAnotherBatchIsRefused() throws Exception {
		String first = approved("300");
		String firstBatch = initiate(List.of(first));
		String utr = utr();
		List<List<String>> sheet = download(firstBatch);
		set(sheet, first, "PAID", utr, "");
		record(finance, firstBatch, sheet).andExpect(status().isOk());

		String second = approved("300");
		String secondBatch = initiate(List.of(second));
		List<List<String>> again = download(secondBatch);
		set(again, second, "PAID", utr, "");
		problem(secondBatch, again, "already recorded for WD-");

		// Correcting a paid one is not done by sheet either.
		set(sheet, first, "PAID", utr(), "");
		problem(firstBatch, sheet, "Already recorded as PAID with another UTR");
	}

	@Test
	void onlyWhoMayPayRecordsResultsAndNeverForWhatTheyApprovedOrAnotherIsPaying() throws Exception {
		Account admin = api.staff("SUPER_ADMIN");
		String id = submitted("300");
		review(id);
		act(admin, id, "approve").andExpect(status().isOk());
		String batch = initiate(List.of(id));
		List<List<String>> sheet = download(batch);
		set(sheet, id, "PAID", utr(), "");

		for (Account other : List.of(approver, reviewer)) {
			preview(other, batch, sheet).andExpect(status().isForbidden());
			record(other, batch, sheet).andExpect(status().isForbidden());
		}
		record(admin, batch, sheet).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("someone else must pay it")));

		api.takeFinanceTask(id, api.staff("HO_FINANCE_EXECUTIVE"));
		problem(batch, sheet, "Another finance member");
		assertThat(state(id)).isEqualTo("PROCESSING");
	}

	@Test
	void whatIsNotTheBatchsSheetIsRefused() throws Exception {
		String batch = initiate(List.of(approved("300")));
		upload(finance, batch, "results", "not excel".getBytes()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString(".xlsx")));
		List<List<String>> old = download(batch);
		old.getFirst().set(UTR, "Something else");
		record(finance, batch, old).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("no \"UTR\" column")));
	}

	// ----------------------------------------------------------------------------------------- helpers

	/** Refused in the preview, naming the problem, and refused when recorded, changing nothing. */
	private void problem(String batch, List<List<String>> sheet, String message) throws Exception {
		preview(finance, batch, sheet).andExpect(status().isOk())
			.andExpect(jsonPath("$.problems[0].message").value(containsString(message)));
		record(finance, batch, sheet).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString(message)));
	}

	private String submitted(String amount) throws Exception {
		Account investor = investors.approvedInvestor();
		investors.ensureVerifiedBankAccount(investor);
		mvc.perform(post("/api/v1/admin/ledger/adjustments").header(HttpHeaders.AUTHORIZATION, api.admin().bearer())
				.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content("""
						{"userId":"%s","currency":"INR","direction":"CREDIT","amount":"1000","reason":"Test funding","balance":"RENT_BANK"}
						""".formatted(investor.id())))
			.andExpect(status().isCreated());
		return JsonPath.read(mvc.perform(post("/api/v1/withdrawals").header(HttpHeaders.AUTHORIZATION, investor.bearer())
				.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"balance\":\"RENT_BANK\",\"amount\":\"%s\",\"password\":\"%s\"}".formatted(amount, TestApi.PASSWORD)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private String approved(String amount) throws Exception {
		String id = submitted(amount);
		review(id);
		act(approver, id, "approve").andExpect(jsonPath("$.status").value("APPROVED"));
		return id;
	}

	private void review(String id) throws Exception {
		act(reviewer, id, "review").andExpect(status().isOk());
		mvc.perform(post("/api/v1/admin/withdrawals/{id}/review/forward", id).header(HttpHeaders.AUTHORIZATION, reviewer.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
	}

	private ResultActions act(Account staff, String id, String action) throws Exception {
		return mvc.perform(post("/api/v1/admin/withdrawals/{id}/" + action, id).header(HttpHeaders.AUTHORIZATION, staff.bearer()));
	}

	/** Pays the withdrawals together: the batch's id. */
	private String initiate(List<String> ids) throws Exception {
		mvc.perform(post("/api/v1/admin/withdrawals/initiate-payment").header(HttpHeaders.AUTHORIZATION, finance.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"withdrawalIds\":[%s]}".formatted(
						ids.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(",")))))
			.andExpect(status().isOk());
		return jdbc.queryForObject("SELECT batch_id::text FROM withdrawals WHERE id = ?::uuid", String.class, ids.getFirst());
	}

	private List<List<String>> download(String batch) throws Exception {
		byte[] file = mvc.perform(get("/api/v1/admin/withdrawal-batches/{id}/file", batch)
			.header(HttpHeaders.AUTHORIZATION, finance.bearer())).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsByteArray();
		List<List<String>> rows = new ArrayList<>();
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(file))) {
			for (Row row : workbook.getFirstSheet().read()) {
				List<String> cells = new ArrayList<>();
				for (int c = 0; c <= REMARKS; c++) {
					String text = c < row.getCellCount() && row.getCell(c) != null ? row.getCellText(c) : "";
					cells.add(text == null ? "" : text);
				}
				rows.add(cells);
			}
		}
		return rows;
	}

	private List<String> row(List<List<String>> sheet, String id) {
		String reference = jdbc.queryForObject("SELECT reference FROM withdrawals WHERE id = ?::uuid", String.class, id);
		return sheet.stream().filter(r -> r.get(ID).equals(reference)).findFirst().orElseThrow();
	}

	private void set(List<List<String>> sheet, String id, String status, String utr, String remarks) {
		List<String> row = row(sheet, id);
		row.set(STATUS, status);
		row.set(UTR, utr);
		row.set(REMARKS, remarks);
	}

	private static List<List<String>> copy(List<List<String>> sheet) {
		return sheet.stream().map(ArrayList::new).collect(Collectors.toCollection(ArrayList::new));
	}

	private ResultActions preview(Account staff, String batch, List<List<String>> sheet) throws Exception {
		return upload(staff, batch, "results/preview", xlsx(sheet));
	}

	private ResultActions record(Account staff, String batch, List<List<String>> sheet) throws Exception {
		return upload(staff, batch, "results", xlsx(sheet));
	}

	private ResultActions upload(Account staff, String batch, String path, byte[] content) throws Exception {
		return mvc.perform(multipart("/api/v1/admin/withdrawal-batches/{id}/" + path, batch)
			.file(new MockMultipartFile("file", "results.xlsx", "application/octet-stream", content))
			.header(HttpHeaders.AUTHORIZATION, staff.bearer()));
	}

	private static byte[] xlsx(List<List<String>> rows) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (Workbook workbook = new Workbook(out, "test", "1.0")) {
			Worksheet sheet = workbook.newWorksheet("Withdrawals");
			for (int r = 0; r < rows.size(); r++) {
				for (int c = 0; c < rows.get(r).size(); c++) {
					sheet.value(r, c, rows.get(r).get(c));
				}
			}
		}
		return out.toByteArray();
	}

	private static String utr() {
		return "HDFCN" + UUID.randomUUID().toString().replace("-", "").substring(0, 17)
			.toUpperCase();
	}

	private String state(String id) {
		return jdbc.queryForObject("SELECT status FROM withdrawals WHERE id = ?::uuid", String.class, id);
	}

	private String batchState(String batch) {
		return jdbc.queryForObject("SELECT status FROM withdrawal_batches WHERE id = ?::uuid", String.class, batch);
	}

	private int uploads(String batch) {
		return jdbc.queryForObject("SELECT count(*) FROM withdrawal_batch_files WHERE batch_id = ?::uuid AND kind = 'RECONCILIATION'",
				Integer.class, batch);
	}

	private int payouts(String id) {
		return jdbc.queryForObject("SELECT count(*) FROM ledger_transactions WHERE transaction_type = 'WITHDRAWAL_PAYOUT' AND reference = ?",
				Integer.class, id);
	}

}
