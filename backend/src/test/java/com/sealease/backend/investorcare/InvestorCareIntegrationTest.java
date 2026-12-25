package com.sealease.backend.investorcare;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.common.time.DisplayTimeZone;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.InvestorFixtures;
import com.sealease.backend.support.OfferingFixtures;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Relationship managers look after their own branches' investors and leads. */
@IntegrationTest
class InvestorCareIntegrationTest {

	private static final String USERS = "/api/v1/admin/users/";
	private static final String LEADS = "/api/v1/admin/leads";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private DisplayTimeZone display;

	private TestApi api;
	private InvestorFixtures investors;
	private Account admin;
	private String satara;
	private String pune;
	/** Of Satara and of Pune. */
	private Account rm;
	private Account otherRm;
	private LocalDate today;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
		admin = api.admin();
		satara = branch();
		pune = branch();
		rm = staffAt(satara);
		otherRm = staffAt(pune);
		today = LocalDate.now(display.zone());
	}

	@Test
	void theySeeTheirOwnInvestorsWholePhoneNumber() throws Exception {
		UUID investor = investorAt(satara).id();
		String phone = jdbc.queryForObject("SELECT phone FROM user_profiles WHERE user_id = ?", String.class, investor);
		assertThat(phone).isNotBlank();
		as(rm, get(USERS + investor)).andExpect(jsonPath("$.profile.phone").value(phone));
		as(otherRm, get(USERS + investor)).andExpect(status().isNotFound());
	}

	@Test
	void notesAreInternalAndStayWithinTheBranch() throws Exception {
		UUID investor = investorAt(satara).id();
		as(rm, post(USERS + investor + "/notes"), "{\"body\":\" Prefers calls after six \"}").andExpect(status().isCreated());
		as(rm, get(USERS + investor + "/notes")).andExpect(jsonPath("$[*].body", contains("Prefers calls after six")));
		as(admin, get(USERS + investor + "/notes")).andExpect(jsonPath("$", hasSize(1)));
		assertThat(api.auditCount("INVESTOR_NOTE_ADDED", investor.toString())).isEqualTo(1);

		as(otherRm, get(USERS + investor + "/notes")).andExpect(status().isNotFound());
		as(otherRm, post(USERS + investor + "/notes"), "{\"body\":\"x\"}").andExpect(status().isNotFound());
		as(rm, post(USERS + investor + "/notes"), "{\"body\":\"  \"}").andExpect(status().isBadRequest());
		// Employees have no overview, and other jobs do not have this work.
		as(admin, get(USERS + rm.id() + "/overview")).andExpect(status().isNotFound());
		as(api.staff("BRANCH_FINANCE_EXECUTIVE"), get("/api/v1/admin/follow-ups")).andExpect(status().isForbidden());
	}

	@Test
	void followUpsAreDueThenDoneOnceAndGoWithTheInvestor() throws Exception {
		UUID investor = investorAt(satara).id();
		followUp(rm, investor, today.minusDays(1)).andExpect(status().isBadRequest());
		followUp(rm, investor, today).andExpect(status().isCreated());
		followUp(rm, investor, today.plusDays(3)).andExpect(status().isCreated());
		followUp(otherRm, investor, today).andExpect(status().isNotFound());

		list(rm, "DUE").andExpect(jsonPath("$.content", hasSize(1))).andExpect(jsonPath("$.content[0].overdue").value(false));
		list(rm, "UPCOMING").andExpect(jsonPath("$.content", hasSize(1)));
		list(otherRm, "DUE").andExpect(jsonPath("$.content", hasSize(0)));
		as(rm, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[?(@.key=='follow-ups')].count", contains(1)));

		String id = JsonPath.read(body(list(rm, "DUE")), "$.content[0].id");
		String complete = "/api/v1/admin/follow-ups/" + id + "/complete";
		as(otherRm, post(complete), "{\"outcome\":\"Hello\"}").andExpect(status().isNotFound());
		as(rm, post(complete), "{\"outcome\":\"Will invest again\"}").andExpect(status().isNoContent());
		as(rm, post(complete), "{\"outcome\":\"Twice\"}").andExpect(status().isConflict());
		list(rm, "DONE").andExpect(jsonPath("$.content[0].outcome").value("Will invest again"));

		// The remaining one is seen by whoever looks after the investor now.
		move(investor, pune);
		list(rm, "UPCOMING").andExpect(jsonPath("$.content", hasSize(0)));
		list(otherRm, "UPCOMING").andExpect(jsonPath("$.content", hasSize(1)));
		as(otherRm, get("/api/v1/admin/follow-ups?view=UPCOMING&mine=true")).andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void theOverviewAndMaturitiesShowInvestmentsButNoBankDetails() throws Exception {
		Account investor = investorAt(satara);
		String order = investors.paidOrder(investor, new OfferingFixtures(mvc, admin).plan(), 1);
		investors.acceptAgreements(investor, order);
		investors.ensureVerifiedBankAccount(investor);
		String last4 = jdbc.queryForObject("SELECT account_number_last4 FROM bank_accounts WHERE user_id = ?", String.class, investor.id());

		as(rm, get(USERS + investor.id() + "/overview")).andExpect(status().isOk())
			.andExpect(jsonPath("$.investments", hasSize(1))).andExpect(jsonPath("$.investments[0].status").value("ACTIVE"))
			.andExpect(jsonPath("$.payments[0].status").value("SUCCEEDED"))
			.andExpect(jsonPath("$.returns").isArray()).andExpect(jsonPath("$.tickets").isEmpty())
			.andExpect(content().string(not(containsString("\"" + last4 + "\"")))).andExpect(content().string(not(containsString("bank"))));

		String url = "/api/v1/admin/maturities?days=30";
		as(rm, get(url)).andExpect(jsonPath("$.content", hasSize(0)));
		jdbc.update("UPDATE holdings SET lease_starts_on = ?, lease_ends_on = ? WHERE user_id = ?", today.minusYears(3),
				today.plusDays(20), investor.id());
		as(rm, get(url)).andExpect(jsonPath("$.content[*].investorId", contains(investor.id().toString())))
			.andExpect(jsonPath("$.totalElements").value(1));
		as(otherRm, get(url)).andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void leadsBelongToABranch() throws Exception {
		String own = lead(rm, null);
		as(rm, get(LEADS + "/" + own)).andExpect(jsonPath("$.lead.branchId").value(satara))
			.andExpect(jsonPath("$.lead.ownerId").value(rm.id().toString()));
		as(rm, post(LEADS), leadBody(pune)).andExpect(status().isBadRequest());

		// Head Office's, and another branch's, unassigned leads are not theirs to see or take.
		for (String hidden : new String[] { lead(admin, null), lead(admin, pune) }) {
			as(rm, get(LEADS + "/" + hidden)).andExpect(status().isNotFound());
			as(rm, post(LEADS + "/" + hidden + "/claim")).andExpect(status().isNotFound());
			as(rm, post(LEADS + "/" + hidden + "/stage"), "{\"stage\":\"CONTACTED\"}").andExpect(status().isNotFound());
		}
		String unassigned = lead(admin, satara);
		as(rm, get(LEADS)).andExpect(jsonPath("$.totalElements").value(2));
		as(rm, get(LEADS + "/pipeline")).andExpect(jsonPath("$[0].leads").value(2));
		as(rm, get("/api/v1/admin/dashboard"))
			.andExpect(jsonPath("$[*].metrics[?(@.label=='New leads in 7 days')].value", contains(2)));
		as(rm, post(LEADS + "/" + unassigned + "/claim")).andExpect(status().isOk());

		// Given to someone at a branch, a lead goes to that branch; their edits never move it.
		String given = lead(admin, null);
		as(admin, post(LEADS + "/" + given + "/assign"), "{\"ownerId\":\"" + rm.id() + "\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.lead.branchId").value(satara));
		as(rm, put(LEADS + "/" + given), leadBody(pune)).andExpect(status().isOk())
			.andExpect(jsonPath("$.lead.branchId").value(satara));
		as(admin, put(LEADS + "/" + given), leadBody(pune)).andExpect(status().isUnprocessableContent());

		// Someone at no branch sees none.
		as(api.staff("BRANCH_RELATIONSHIP_MANAGER"), get(LEADS)).andExpect(jsonPath("$.content", hasSize(0)));
	}

	// ----------------------------------------------------------------------------- helpers

	private String lead(Account by, String branchId) throws Exception {
		return JsonPath.read(body(as(by, post(LEADS), leadBody(branchId)).andExpect(status().isCreated())), "$.lead.id");
	}

	private static String leadBody(String branchId) {
		return """
				{"firstName":"Lee","email":"lead-%s@example.com","interest":"UNSURE"%s}""".formatted(UUID.randomUUID(),
				branchId == null ? "" : ",\"branchId\":\"" + branchId + "\"");
	}

	private ResultActions followUp(Account by, UUID investor, LocalDate dueOn) throws Exception {
		return as(by, post(USERS + investor + "/follow-ups"), "{\"subject\":\"Call about renewal\",\"dueOn\":\"" + dueOn + "\"}");
	}

	private ResultActions list(Account by, String view) throws Exception {
		return as(by, get("/api/v1/admin/follow-ups?view=" + view)).andExpect(status().isOk());
	}

	private Account investorAt(String branchId) throws Exception {
		Account investor = investors.approvedInvestor();
		move(investor.id(), branchId);
		return investor;
	}

	private void move(UUID investor, String branchId) throws Exception {
		as(admin, put(USERS + investor + "/branch"), "{\"branchId\":\"" + branchId + "\",\"reason\":\"Lives nearby\"}")
			.andExpect(status().isOk());
	}

	private Account staffAt(String branchId) throws Exception {
		Account staff = api.staff("BRANCH_RELATIONSHIP_MANAGER");
		as(admin, put("/api/v1/admin/staff/{id}/branches", staff.id()), "{\"branches\":[\"" + branchId + "\"]}")
			.andExpect(status().isNoContent());
		return staff;
	}

	private String branch() throws Exception {
		String code = "C" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
		return JsonPath.read(body(as(admin, post("/api/v1/admin/branches"),
				"{\"code\":\"" + code + "\",\"name\":\"Branch " + code + "\",\"address\":\"1 Main Road\"}")
			.andExpect(status().isCreated())), "$.id");
	}

	private static String body(ResultActions result) throws Exception {
		return result.andReturn().getResponse().getContentAsString();
	}

	private ResultActions as(Account actor, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, actor.bearer()));
	}

	private ResultActions as(Account actor, MockHttpServletRequestBuilder request, String body) throws Exception {
		return as(actor, request.contentType(MediaType.APPLICATION_JSON).content(body));
	}

}
