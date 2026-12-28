package com.sealease.backend.branch;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.referral.service.ReferralService;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.SentMail;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Branches: added by administrators, with branch employees at one or several and investors at one. */
@IntegrationTest
public class BranchIntegrationTest {

	private static final String BRANCHES = "/api/v1/admin/branches";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ReferralService referrals;

	@MockitoBean
	private JavaMailSender mail;

	private TestApi api;
	private Account admin;
	private String suffix;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		admin = api.admin();
		suffix = UUID.randomUUID().toString().substring(0, 8);
	}

	@Test
	void headOfficeStartsAtTheOfficeAddress(@Value("${app.office.address}") String office) {
		assertThat(jdbc.queryForObject("SELECT address FROM branches WHERE head_office", String.class)).isEqualTo(office);
	}

	@Test
	void administratorsAddAndMaintainBranches() throws Exception {
		String id = branch("Satara");
		String name = send(admin, get(BRANCHES), "").andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<Boolean>>read(name, "$[*].headOffice")).startsWith(true).containsOnlyOnce(true);

		send(admin, post(BRANCHES), json("SATARA " + suffix.toUpperCase(), code())).andExpect(status().isConflict());
		String taken = JsonPath.<List<String>>read(name, "$[?(@.id=='" + id + "')].code").getFirst();
		send(admin, post(BRANCHES), json("Other " + suffix, taken)).andExpect(status().isConflict());
		send(admin, post(BRANCHES), json(" ", code())).andExpect(status().isBadRequest());
		send(admin, post(BRANCHES), json("Lower " + suffix, "br-low")).andExpect(status().isBadRequest());

		send(admin, put(BRANCHES + "/{id}", id), json("Satara City " + suffix, taken)).andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Satara City " + suffix)).andExpect(jsonPath("$.city").value("Satara"));
		send(admin, post(BRANCHES + "/{id}/deactivate", id), "").andExpect(jsonPath("$.active").value(false));
		send(admin, post(BRANCHES + "/{id}/activate", id), "").andExpect(jsonPath("$.active").value(true));
		send(admin, post(BRANCHES + "/{id}/deactivate", headOffice()), "").andExpect(status().isUnprocessableContent());
		assertThat(api.auditCount("BRANCH_CREATED", id)).isEqualTo(1);
		assertThat(api.auditCount("BRANCH_UPDATED", id)).isEqualTo(1);

		// Every Head Office employee sees the branches, to invite investors; only some change them.
		Account agent = api.staff("SUPPORT");
		send(agent, get(BRANCHES), "").andExpect(status().isOk()).andExpect(jsonPath("$[*].id", hasItem(id)));
		send(agent, get(BRANCHES + "/mine"), "").andExpect(jsonPath("$.headOffice").value(true));
		send(agent, post(BRANCHES), json("Other " + suffix, code())).andExpect(status().isForbidden());
		send(api.staff("HO_OPERATIONS_MANAGER"), post(BRANCHES), json("Other " + suffix, code())).andExpect(status().isCreated());
		send(api.register(), get(BRANCHES), "").andExpect(status().isForbidden());
	}

	@Test
	void aBranchEmployeeWorksAtOneOrSeveralBranches() throws Exception {
		String satara = branch("Satara");
		String pune = branch("Pune");
		String sangli = branch("Sangli");
		Account employee = api.staff("BRANCH_MANAGER");

		assign(admin, employee, satara).andExpect(status().isNoContent());
		assign(admin, employee, satara, pune).andExpect(status().isNoContent());
		assign(admin, employee, pune, satara).andExpect(status().isNoContent()); // No change.
		assertThat(api.auditCount("STAFF_BRANCHES_CHANGED", employee.id())).isEqualTo(2);
		send(admin, get("/api/v1/admin/staff/{id}", employee.id()), "")
			.andExpect(jsonPath("$.branches[*].name", contains("Pune " + suffix, "Satara " + suffix)));
		send(admin, get(BRANCHES), "").andExpect(jsonPath("$[?(@.id=='" + pune + "')].staff", contains(1)));

		assign(admin, employee).andExpect(status().isBadRequest());
		assign(admin, api.register(), pune).andExpect(status().isUnprocessableContent());
		assign(admin, api.staff("SUPPORT"), pune).andExpect(status().isUnprocessableContent()); // Head Office.
		assign(employee, employee, pune).andExpect(status().isForbidden());

		// An inactive branch is kept by those who have it, but not given to anyone.
		send(admin, post(BRANCHES + "/{id}/deactivate", pune), "").andExpect(status().isOk());
		send(admin, post(BRANCHES + "/{id}/deactivate", sangli), "").andExpect(status().isOk());
		assign(admin, employee, pune).andExpect(status().isNoContent());
		assign(admin, employee, pune, sangli).andExpect(status().isUnprocessableContent());

		// Moving to Head Office ends it: coming back needs a new assignment.
		roles(employee, "SUPPORT").andExpect(status().isOk());
		roles(employee, "BRANCH_MANAGER").andExpect(status().isOk());
		send(admin, get("/api/v1/admin/staff/{id}", employee.id()), "").andExpect(jsonPath("$.branches").isEmpty());
	}

	@Test
	void aNewEmployeeGetsTheirBranchAndManagerWithTheirRole() throws Exception {
		String satara = branch("Satara");
		createEmployee("BRANCH_MANAGER", "", null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("at least one branch")));
		createEmployee("HO_PAYMENT_EXECUTIVE", "\"" + satara + "\"", null).andExpect(status().isUnprocessableContent());
		createEmployee("HO_PAYMENT_EXECUTIVE", "", null).andExpect(status().isCreated());

		String manager = JsonPath.read(createEmployee("BRANCH_MANAGER", "\"" + satara + "\"", null).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.userId");
		String executive = JsonPath.read(createEmployee("BRANCH_FINANCE_EXECUTIVE", "\"" + satara + "\"", manager)
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.userId");
		send(admin, get("/api/v1/admin/staff/{id}", executive), "").andExpect(jsonPath("$.manager.id").value(manager));

		setManager(executive, executive).andExpect(status().isBadRequest());
		setManager(executive, api.register().id().toString()).andExpect(status().isUnprocessableContent());
		setManager(executive, null).andExpect(status().isNoContent());
		send(admin, get("/api/v1/admin/staff/{id}", executive), "").andExpect(jsonPath("$.manager").doesNotExist());
		assertThat(api.auditCount("STAFF_MANAGER_CHANGED", executive)).isEqualTo(2);
	}

	@Test
	void aRetiredRoleIsKeptButNotGivenToAnyoneNew() throws Exception {
		Account keeper = api.staff("KYC_EXECUTIVE");
		jdbc.update("UPDATE roles SET retired = TRUE WHERE name = 'KYC_EXECUTIVE'");
		try {
			roles(keeper, "KYC_EXECUTIVE", "SUPPORT").andExpect(status().isOk());
			roles(api.staff("SUPPORT"), "KYC_EXECUTIVE").andExpect(status().isUnprocessableContent());
			roles(keeper, "HO_COMPLIANCE_EXECUTIVE").andExpect(status().isOk());
			roles(keeper, "KYC_EXECUTIVE").andExpect(status().isUnprocessableContent());
		}
		finally {
			jdbc.update("UPDATE roles SET retired = FALSE WHERE name = 'KYC_EXECUTIVE'");
		}
	}

	@Test
	void aNetworkInvestorBelongsToABranchAndTheirNetworkJoinsIt() throws Exception {
		branchNamed(created(null), "Head Office");
		String satara = branch("Satara");
		String pune = branch("Pune");
		UUID investor = created(satara);
		branchOf(investor, "Satara");
		Account signup = api.register(referrals.codeOf(investor));
		branchOf(signup.id(), "Satara");

		move(admin, investor, pune).andExpect(status().isOk())
			.andExpect(jsonPath("$.summary.branch.name").value("Pune " + suffix));
		move(admin, investor, pune).andExpect(status().isOk()); // No change.
		branchOf(signup.id(), "Satara"); // Moved on their own.
		send(admin, get("/api/v1/admin/users/{id}/branches", investor), "")
			.andExpect(jsonPath("$[*].branch", contains("Pune " + suffix, "Satara " + suffix)))
			.andExpect(jsonPath("$[0].to").doesNotExist()).andExpect(jsonPath("$[0].reason").value("Moved house"))
			.andExpect(jsonPath("$[1].to").exists());
		assertThat(api.auditCount("INVESTOR_BRANCH_CHANGED", investor)).isEqualTo(2);
		move(api.staff("SUPPORT"), investor, satara).andExpect(status().isForbidden());
		move(api.staff("HO_OPERATIONS_MANAGER"), investor, satara).andExpect(status().isOk());
		send(admin, post(BRANCHES + "/{id}/deactivate", pune), "").andExpect(status().isOk());
		move(admin, investor, pune).andExpect(status().isUnprocessableContent());

		send(admin, get("/api/v1/admin/users?branchId={id}", satara), "")
			.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(investor.toString(), signup.id().toString())));
		send(admin, get(BRANCHES), "").andExpect(jsonPath("$[?(@.id=='" + satara + "')].investors", contains(2)));
	}

	@Test
	void anOnlineInvestorHasABranchOnceHeadOfficeGivesThemOne() throws Exception {
		String satara = branch("Satara");
		Account investor = api.register();
		send(admin, get("/api/v1/admin/users/{id}", investor.id()), "").andExpect(jsonPath("$.summary.branch").doesNotExist());
		move(admin, investor.id(), satara).andExpect(status().isOk());

		changeType(investor, "NETWORK", null).andExpect(status().isOk());
		branchOf(investor.id(), "Satara");
		changeType(investor, "ONLINE", null).andExpect(status().isOk());
		branchOf(investor.id(), "Satara");

		Account other = api.register();
		changeType(other, "NETWORK", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.summary.branch.name").value("Head Office"));
		move(admin, api.staff("SUPPORT").id(), satara).andExpect(status().isUnprocessableContent());
	}

	@Test
	void anInvitedInvestorJoinsTheBranchChosenByWhoeverInvitedThem() throws Exception {
		String satara = branch("Satara");
		Account agent = api.staff("HO_OPERATIONS_MANAGER");
		String email = "client-" + UUID.randomUUID() + "@example.com";
		send(agent, post("/api/v1/admin/investor-invitations"), """
				{"email":"%s","firstName":"Ina","lastName":"Vited","signupsJoinNetwork":true,"branchId":"%s"}"""
			.formatted(email, satara)).andExpect(status().isCreated());
		// Closing the branch meanwhile does not break the link.
		send(admin, post(BRANCHES + "/{id}/deactivate", satara), "").andExpect(status().isOk());

		Matcher link = Pattern.compile("/invitation\\?token=([A-Za-z0-9_-]+)").matcher(SentMail.lastTo(mail, email).text());
		assertThat(link.find()).isTrue();
		mvc.perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON).content("""
				{"token":"%s","firstName":"Ina","lastName":"Vited","phone":"%s","password":"%s","acceptTerms":true}"""
			.formatted(link.group(1), TestApi.mobile(), TestApi.PASSWORD))).andExpect(status().isCreated());
		branchOf(api.userIdByEmail(email), "Satara");
	}

	// ----------------------------------------------------------------------------- helpers

	private String branch(String name) throws Exception {
		return JsonPath.read(send(admin, post(BRANCHES), json(name + " " + suffix, code())).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id");
	}

	/** A new branch with a unique name, for other tests. */
	public static String createBranch(MockMvc mvc, Account admin, String name) throws Exception {
		return JsonPath.read(mvc.perform(post(BRANCHES).header(HttpHeaders.AUTHORIZATION, admin.bearer())
				.contentType(MediaType.APPLICATION_JSON).content(json(name + " " + code(), code())))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private static String code() {
		return "BR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
	}

	private static String json(String name, String code) {
		return "{\"name\":\"%s\",\"code\":\"%s\",\"address\":\"1 Main Road\",\"city\":\"Satara\"}".formatted(name, code);
	}

	private String headOffice() {
		return jdbc.queryForObject("SELECT id::text FROM branches WHERE head_office", String.class);
	}

	private ResultActions roles(Account employee, String... roles) throws Exception {
		return send(admin, put("/api/v1/admin/users/{id}/roles", employee.id()), "{\"roles\":[\"" + String.join("\",\"", roles) + "\"]}");
	}

	private ResultActions setManager(String employee, String manager) throws Exception {
		return send(admin, put("/api/v1/admin/staff/{id}/manager", employee),
				manager == null ? "{}" : "{\"managerId\":\"" + manager + "\"}");
	}

	private UUID created(String branchId) throws Exception {
		return UUID.fromString(JsonPath.read(createInvestor(branchId).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.userId"));
	}

	private ResultActions assign(Account actor, Account employee, String... branches) throws Exception {
		return send(actor, put("/api/v1/admin/staff/{id}/branches", employee.id()), "{\"branches\":["
				+ Arrays.stream(branches).map(b -> "\"" + b + "\"").collect(Collectors.joining(",")) + "]}");
	}

	private ResultActions createEmployee(String role, String branches, String manager) throws Exception {
		return send(admin, post("/api/v1/admin/staff"), """
				{"email":"staff-%s@example.com","firstName":"Asha","lastName":"Staff","roles":["%s"],"branches":[%s]%s}"""
			.formatted(UUID.randomUUID(), role, branches, manager == null ? "" : ",\"managerId\":\"" + manager + "\""));
	}

	private ResultActions createInvestor(String branchId) throws Exception {
		return send(admin, post("/api/v1/admin/investors"), """
				{"email":"network-%s@example.com","firstName":"Nia","lastName":"Network","phone":"%s","phoneCountry":"IN",
				 "signupsJoinNetwork":true%s}""".formatted(UUID.randomUUID(), TestApi.mobile(), branchJson(branchId)));
	}

	private ResultActions changeType(Account investor, String type, String branchId) throws Exception {
		return send(admin, put("/api/v1/admin/users/{id}/investor-type", investor.id()), """
				{"investorType":"%s","signupsJoinNetwork":false,"reason":"Client asked"%s}""".formatted(type, branchJson(branchId)));
	}

	private static String branchJson(String branchId) {
		return branchId == null ? "" : ",\"branchId\":\"" + branchId + "\"";
	}

	private ResultActions move(Account actor, UUID investor, String branchId) throws Exception {
		return send(actor, put("/api/v1/admin/users/{id}/branch", investor), "{\"branchId\":\"" + branchId + "\",\"reason\":\"Moved house\"}");
	}

	private void branchOf(UUID investor, String name) throws Exception {
		branchNamed(investor, name + " " + suffix);
	}

	private void branchNamed(UUID investor, String name) throws Exception {
		send(admin, get("/api/v1/admin/users/{id}", investor), "")
			.andExpect(jsonPath("$.summary.branch.name").value(name));
	}

	private ResultActions send(Account actor, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, actor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

}
