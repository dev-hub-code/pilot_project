package com.sealease.backend.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.InvestorFixtures;
import com.sealease.backend.support.OfferingFixtures;
import com.sealease.backend.support.TestApi;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class PublicStatsIntegrationTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private CacheManager caches;

	@Test
	void theTrackRecordCountsWhatInvestorsHavePutIn() throws Exception {
		TestApi api = new TestApi(mvc, jdbc);
		InvestorFixtures investors = new InvestorFixtures(mvc, jdbc, api);
		BigDecimal before = invested();

		investors.invest(investors.approvedInvestor(), new OfferingFixtures(mvc, api.admin()).plan(), 1);

		// The figures are cached for the public site: read them afresh.
		assertThat(invested().subtract(before)).isEqualByComparingTo(
				jdbc.queryForObject("SELECT amount FROM holdings ORDER BY created_at DESC LIMIT 1", BigDecimal.class));
	}

	private BigDecimal invested() throws Exception {
		caches.getCache("platform-stats").clear();
		String json = mvc.perform(get("/api/v1/public/stats"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.invested.currency").value("INR"))
			.andReturn().getResponse().getContentAsString();
		return new BigDecimal(JsonPath.<String>read(json, "$.invested.amount"));
	}

}
