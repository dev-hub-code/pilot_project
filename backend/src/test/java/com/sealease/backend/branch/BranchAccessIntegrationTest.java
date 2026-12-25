package com.sealease.backend.branch;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.InvestorFixtures;
import com.sealease.backend.support.OfferingFixtures;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Branch employees reach their own branches' people and records, and nobody else's, whichever way they ask. */
@IntegrationTest
class BranchAccessIntegrationTest {

	private static final String USERS = "/api/v1/admin/users";
	private static final String ORDERS = "/api/v1/admin/orders";
	private static final String WITHDRAWALS = "/api/v1/admin/withdrawals";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping mappings;

	private TestApi api;
	private InvestorFixtures investors;
	private Account admin;
	private String satara;
	private String pune;
	private Account manager;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
		admin = api.admin();
		satara = branch("Satara");
		pune = branch("Pune");
		manager = branchStaff("BRANCH_MANAGER", satara);
	}

	@Test
	void theirOwnInvestorIsVisibleEverywhereAndAnotherBranchsNowhere() throws Exception {
		Records own = records(satara);
		Records other = records(pune);

		for (String url : own.urls()) {
			as(manager, get(url)).andExpect(status().isOk());
		}
		for (String url : other.urls()) {
			as(manager, get(url)).andExpect(status().isNotFound());
			as(admin, get(url)).andExpect(status().isOk());
		}
		as(manager, post(WITHDRAWALS + "/{id}/notes", other.withdrawal), "{\"reason\":\"Hello\"}").andExpect(status().isNotFound());

		// Lists and searches, including ones naming the other branch's investor or records exactly.
		as(manager, get(USERS)).andExpect(jsonPath("$.content[*].id", contains(own.investor.toString())));
		as(manager, get(USERS + "?branchId=" + pune)).andExpect(jsonPath("$.content", hasSize(0)));
		as(manager, get(USERS + "?q=" + other.email)).andExpect(jsonPath("$.content", hasSize(0)));
		as(manager, get(ORDERS)).andExpect(jsonPath("$.content[*].id", contains(own.order)));
		as(manager, get(ORDERS + "?q=" + other.email)).andExpect(jsonPath("$.content", hasSize(0)));
		as(manager, get(ORDERS + "?userId=" + other.investor)).andExpect(jsonPath("$.content", hasSize(0)));
		as(manager, get(WITHDRAWALS)).andExpect(jsonPath("$.content[*].id", contains(own.withdrawal)));
		as(manager, get(WITHDRAWALS + "?q=" + other.email)).andExpect(jsonPath("$.content", hasSize(0)));
		as(manager, get(WITHDRAWALS + "?userId=" + other.investor)).andExpect(jsonPath("$.content", hasSize(0)));

		// Counts.
		as(manager, get(WITHDRAWALS + "/dashboard")).andExpect(jsonPath("$.submitted.count").value(1));
		as(manager, get("/api/v1/admin/dashboard"))
			.andExpect(jsonPath("$[*].metrics[?(@.label=='Investors')].value", contains(1)))
			.andExpect(jsonPath("$[*].metrics[?(@.label=='Employees')].value", contains(1)))
			.andExpect(jsonPath("$[*].metrics[?(@.label=='Confirmed orders')].value", contains(1)))
			.andExpect(jsonPath("$[*].metrics[?(@.label=='Withdrawals to decide')].value", contains(1)));

		// What covers every branch at once is for Head Office.
		for (String url : List.of("/api/v1/admin/withdrawal-batches", "/api/v1/admin/withdrawal-runs",
				USERS + "/" + own.investor + "/referrals", USERS + "/" + own.investor + "/downline")) {
			as(manager, get(url)).andExpect(status().isForbidden());
		}
	}

	@Test
	void accessFollowsTheInvestorAndTheEmployeeAtOnce() throws Exception {
		Records records = records(satara);
		String url = USERS + "/" + records.investor;
		as(manager, get(url)).andExpect(status().isOk());

		move(records.investor, pune);
		as(manager, get(url)).andExpect(status().isNotFound());
		as(manager, get(ORDERS + "/" + records.order)).andExpect(status().isNotFound());

		// The same sign-in, now at both branches.
		assign(manager, satara, pune);
		as(manager, get(url)).andExpect(status().isOk());
		as(manager, get(USERS + "?branchId=" + pune)).andExpect(jsonPath("$.content[*].id", contains(records.investor.toString())));
		as(manager, get("/api/v1/admin/branches/mine")).andExpect(jsonPath("$.headOffice").value(false))
			.andExpect(jsonPath("$.branches[*].id", containsInAnyOrder(satara, pune)));
		as(manager, get("/api/v1/admin/branches")).andExpect(jsonPath("$[*].id", containsInAnyOrder(satara, pune)));
	}

	@Test
	void withoutABranchTheySeeNobody() throws Exception {
		Records records = records(satara);
		Account unassigned = api.staff("BRANCH_RELATIONSHIP_MANAGER");
		for (String url : records.urls()) {
			as(unassigned, get(url)).andExpect(status().isNotFound());
		}
		for (String list : List.of(USERS, ORDERS, WITHDRAWALS)) {
			as(unassigned, get(list)).andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
		}
		as(unassigned, get("/api/v1/admin/branches")).andExpect(jsonPath("$", hasSize(0)));
		invite(unassigned, null).andExpect(status().isBadRequest());
	}

	@Test
	void aBranchManagerSeesOnlyTheirOwnColleagues() throws Exception {
		Account colleague = branchStaff("BRANCH_FINANCE_EXECUTIVE", satara, pune);
		Account elsewhere = branchStaff("BRANCH_MANAGER", pune);
		as(manager, get("/api/v1/admin/staff"))
			.andExpect(jsonPath("$[*].id", containsInAnyOrder(manager.id().toString(), colleague.id().toString())));
		as(manager, get("/api/v1/admin/staff/search"))
			.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(manager.id().toString(), colleague.id().toString())));
		as(manager, get("/api/v1/admin/staff/{id}", colleague.id())).andExpect(status().isOk());
		as(manager, get(USERS + "/{id}/mfa", colleague.id())).andExpect(status().isOk());
		for (Account hidden : List.of(elsewhere, admin)) {
			as(manager, get("/api/v1/admin/staff/{id}", hidden.id())).andExpect(status().isNotFound());
			as(manager, get(USERS + "/{id}/mfa", hidden.id())).andExpect(status().isNotFound());
			as(manager, get(USERS + "/{id}", hidden.id())).andExpect(status().isNotFound());
		}
	}

	@Test
	void theyInviteInvestorsToTheirOwnBranchOnly() throws Exception {
		invite(manager, pune).andExpect(status().isBadRequest());
		String id = JsonPath.read(invite(manager, null).andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(), "$.id");
		assertThat(jdbc.queryForObject("SELECT branch_id::text FROM investor_invitations WHERE id = ?::uuid", String.class, id))
			.isEqualTo(satara);
	}

	@Test
	void branchRolesNeverHoldAnythingElse() throws Exception {
		List<String> held = jdbc.queryForList("""
				SELECT DISTINCT p.code FROM roles r JOIN role_permissions rp ON rp.role_id = r.id
				JOIN permissions p ON p.id = rp.permission_id WHERE r.branch_role""", String.class);
		assertThat(held).isNotEmpty().allMatch(PermissionCode::isAllowedAtBranch);

		// Not by changing the role ...
		String role = as(admin, get("/api/v1/admin/roles?size=200")).andReturn().getResponse().getContentAsString();
		String id = JsonPath.<List<String>>read(role, "$.content[?(@.name=='BRANCH_FINANCE_EXECUTIVE')].id").getFirst();
		int version = JsonPath.<List<Integer>>read(role, "$.content[?(@.name=='BRANCH_FINANCE_EXECUTIVE')].version").getFirst();
		as(admin, put("/api/v1/admin/roles/{id}", id), """
				{"description":"x","permissions":["USER_VIEW","WITHDRAWAL_APPROVE"],"version":%d}""".formatted(version))
			.andExpect(status().isUnprocessableContent());
		// ... nor by adding a Head Office role, or losing the branch role's limits with one.
		as(admin, put(USERS + "/{id}/roles", manager.id()), "{\"roles\":[\"BRANCH_MANAGER\",\"HO_FINANCE_MANAGER\"]}")
			.andExpect(status().isBadRequest());
	}

	/**
	 * Every admin endpoint a branch role can call. If this fails, a permission or endpoint was added: make the endpoint
	 * use BranchAccess (or show nothing about people), test it above, then add it here.
	 */
	@Test
	void everyEndpointTheyCanReachIsKnown() {
		Set<String> reachable = new TreeSet<>();
		Set<String> unguarded = new TreeSet<>();
		mappings.getHandlerMethods().forEach((info, handler) -> {
			for (String path : info.getPatternValues()) {
				if (!path.contains("/admin")) {
					continue;
				}
				String endpoint = info.getMethodsCondition().getMethods() + " " + path.replace("/api/v1/admin", "");
				PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(handler.getMethod(), PreAuthorize.class);
				if (rule == null) {
					rule = AnnotatedElementUtils.findMergedAnnotation(handler.getBeanType(), PreAuthorize.class);
				}
				if (rule == null) {
					unguarded.add(endpoint);
				}
				else if (Boolean.TRUE.equals(new SpelExpressionParser().parseExpression(rule.value())
					.getValue(new BranchEmployee(), Boolean.class))) {
					reachable.add(endpoint);
				}
			}
		});
		assertThat(unguarded).isEmpty();
		assertThat(reachable).containsExactlyInAnyOrder(
				"[GET] /agreements", "[GET] /agreements/{holdingId}/pdf",
				"[GET] /branches", "[GET] /branches/mine",
				"[GET] /analytics/catalog", "[GET] /analytics/reports/{key}", "[GET] /branch-cash/days",
				"[GET] /branch-cash", "[GET] /branch-cash/{branchId}/book", "[GET] /branch-cash/bank-accounts",
				"[GET] /branch-cash/destinations", "[GET] /branch-cash/closings",
				"[POST] /branch-cash/{branchId}/closings", "[GET] /branch-cash/{branchId}/desk",
				"[GET] /branch-cash/{branchId}/desk/records", "[GET] /branch-cash/desk-records/{recordId}/receipt",
				"[POST] /branch-cash/{branchId}/desk/payments/{paymentId}/take",
				"[POST] /branch-cash/{branchId}/desk/payments/{paymentId}/hand-back",
				"[POST] /branch-cash/{branchId}/desk/withdrawals/{withdrawalId}/pay",
				"[GET] /branch-cash/movements", "[POST] /branch-cash/movements",
				"[POST] /branch-cash/movements/{movementId}/cancel", "[POST] /branch-cash/movements/{movementId}/count",
				"[POST] /branch-cash/movements/{movementId}/send",
				"[GET] /dashboard", "[GET] /dashboard/tasks",
				"[GET] /investment-products", "[GET] /investment-products/{productId}",
				"[POST] /investor-invitations",
				"[GET] /follow-ups", "[POST] /follow-ups/{followUpId}/complete", "[GET] /maturities",
				"[GET] /leads", "[POST] /leads", "[GET] /leads/pipeline", "[GET] /leads/{leadId}", "[PUT] /leads/{leadId}",
				"[POST] /leads/{leadId}/activities", "[POST] /leads/{leadId}/claim", "[POST] /leads/{leadId}/stage",
				"[GET] /orders", "[GET] /orders/{orderId}", "[GET] /orders/{orderId}/holdings",
				"[GET] /orders/{orderId}/invoice", "[GET] /orders/{orderId}/payments",
				"[GET] /reports/invoices/{orderId}",
				"[GET] /settings/withdrawals",
				"[GET] /staff", "[GET] /staff/search", "[GET] /staff/{userId}",
				"[GET] /users", "[GET] /users/{userId}", "[GET] /users/{userId}/branches", "[GET] /users/{userId}/deletion",
				"[GET] /users/{userId}/downline", "[GET] /users/{userId}/mfa", "[GET] /users/{userId}/referral-mode",
				"[GET] /users/{userId}/referrals",
				"[GET] /users/{userId}/overview", "[GET] /users/{userId}/notes", "[POST] /users/{userId}/notes",
				"[GET] /users/{userId}/follow-ups", "[POST] /users/{userId}/follow-ups",
				"[GET] /withdrawal-batches", "[GET] /withdrawal-batches/{batchId}", "[GET] /withdrawal-batches/{batchId}/files",
				"[GET] /withdrawal-runs", "[GET] /withdrawal-runs/{runId}",
				"[GET] /withdrawals", "[GET] /withdrawals/dashboard", "[GET] /withdrawals/{withdrawalId}",
				"[GET] /withdrawals/{withdrawalId}/receipt", "[POST] /withdrawals/{withdrawalId}/notes");
	}

	/** Answers the endpoints' rules for someone holding everything a branch role may. */
	public static final class BranchEmployee {

		public boolean isAuthenticated() {
			return true;
		}

		public boolean hasAuthority(String code) {
			return PermissionCode.isAllowedAtBranch(code);
		}

		public boolean hasAnyAuthority(String... codes) {
			return Arrays.stream(codes).anyMatch(PermissionCode::isAllowedAtBranch);
		}

	}

	// ----------------------------------------------------------------------------- helpers

	/** An investor of a branch with a confirmed order, a holding and a submitted withdrawal. */
	private record Records(UUID investor, String email, String order, String holding, String withdrawal) {

		List<String> urls() {
			return List.of(USERS + "/" + investor, USERS + "/" + investor + "/branches", USERS + "/" + investor + "/deletion",
					USERS + "/" + investor + "/overview", USERS + "/" + investor + "/notes", USERS + "/" + investor + "/follow-ups",
					ORDERS + "/" + order, ORDERS + "/" + order + "/holdings", ORDERS + "/" + order + "/invoice",
					ORDERS + "/" + order + "/payments", "/api/v1/admin/agreements?orderId=" + order,
					"/api/v1/admin/agreements/" + holding + "/pdf", "/api/v1/admin/reports/invoices/" + order,
					WITHDRAWALS + "/" + withdrawal);
		}

	}

	private Records records(String branchId) throws Exception {
		Account investor = investors.approvedInvestor();
		move(investor.id(), branchId);
		String order = investors.paidOrder(investor, new OfferingFixtures(mvc, admin).plan(), 1);
		investors.acceptAgreements(investor, order);
		String holding = jdbc.queryForObject("SELECT id::text FROM holdings WHERE user_id = ? LIMIT 1", String.class, investor.id());
		investors.ensureVerifiedBankAccount(investor);
		mvc.perform(post("/api/v1/admin/ledger/adjustments").header(HttpHeaders.AUTHORIZATION, admin.bearer())
				.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content("""
						{"userId":"%s","currency":"INR","direction":"CREDIT","amount":"1000","reason":"Test funding","balance":"RENT_BANK"}"""
					.formatted(investor.id())))
			.andExpect(status().isCreated());
		String withdrawal = JsonPath.read(mvc.perform(post("/api/v1/withdrawals")
				.header(HttpHeaders.AUTHORIZATION, investor.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"balance\":\"RENT_BANK\",\"amount\":\"100\",\"password\":\"" + TestApi.PASSWORD + "\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		return new Records(investor.id(), investor.email(), order, holding, withdrawal);
	}

	private String branch(String name) throws Exception {
		return BranchIntegrationTest.createBranch(mvc, admin, name);
	}

	private Account branchStaff(String role, String... branches) throws Exception {
		Account staff = api.staff(role);
		assign(staff, branches);
		return staff;
	}

	private void assign(Account staff, String... branches) throws Exception {
		as(admin, put("/api/v1/admin/staff/{id}/branches", staff.id()),
				"{\"branches\":[\"" + String.join("\",\"", branches) + "\"]}").andExpect(status().isNoContent());
	}

	private void move(UUID investor, String branchId) throws Exception {
		as(admin, put(USERS + "/{id}/branch", investor), "{\"branchId\":\"" + branchId + "\",\"reason\":\"Lives nearby\"}")
			.andExpect(status().isOk());
	}

	private ResultActions invite(Account actor, String branchId) throws Exception {
		return as(actor, post("/api/v1/admin/investor-invitations"), """
				{"email":"client-%s@example.com","firstName":"Ina","lastName":"Vited","signupsJoinNetwork":false%s}"""
			.formatted(UUID.randomUUID(), branchId == null ? "" : ",\"branchId\":\"" + branchId + "\""));
	}

	private ResultActions as(Account actor, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, actor.bearer()));
	}

	private ResultActions as(Account actor, MockHttpServletRequestBuilder request, String body) throws Exception {
		return as(actor, request.contentType(MediaType.APPLICATION_JSON).content(body));
	}

}
