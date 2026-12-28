package com.sealease.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

/** Settings that migrations use as {@code ${...}} inside single quotes, escaped for them. */
@Configuration
class FlywayPlaceholders {

	@Bean
	FlywayConfigurationCustomizer officeAddressPlaceholder(@Value("${app.office.address}") String officeAddress) {
		return flyway -> {
			Map<String, String> placeholders = new HashMap<>(flyway.getPlaceholders());
			placeholders.put("office-address", officeAddress.replace("'", "''"));
			flyway.placeholders(placeholders);
		};
	}

}
