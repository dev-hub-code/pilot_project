package com.sealease.backend.common.time;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The time zone dates and times are shown to people in (statements, reports): the business's own, India Standard Time
 * by default. Data is still kept in UTC.
 *
 * @param timeZone an IANA zone id, e.g. "Asia/Kolkata"
 */
@ConfigurationProperties(prefix = "app.display")
public record DisplayTimeZone(@DefaultValue("Asia/Kolkata") String timeZone) {

	public DisplayTimeZone {
		ZoneId.of(timeZone);
	}

	public ZoneId zone() {
		return ZoneId.of(timeZone);
	}

	/** {@code at} itself if it is on the hour here, otherwise the next full hour. India's hours are at half past in UTC. */
	public Instant fullHourFrom(Instant at) {
		Instant hour = at.atZone(zone()).truncatedTo(ChronoUnit.HOURS).toInstant();
		return hour.equals(at) ? at : hour.plus(1, ChronoUnit.HOURS);
	}

	/** "India Standard Time". */
	public String longName() {
		return TimeZone.getTimeZone(zone()).getDisplayName(false, TimeZone.LONG, Locale.ENGLISH);
	}

}
