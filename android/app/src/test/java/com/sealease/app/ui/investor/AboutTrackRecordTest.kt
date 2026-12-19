package com.sealease.app.ui.investor

import com.sealease.app.data.Money
import com.sealease.app.data.PlatformStats
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

class AboutTrackRecordTest {

    private val launch = Instant.parse("2026-12-19T00:00:00Z")

    @Test
    fun `without the platform's books the baseline shows, as on the website`() {
        assertEquals(
            listOf(
                Figure("₹12 Cr+", "Investments made"),
                Figure("₹8.9 Cr+", "Returns credited to investors"),
                Figure("2,000+", "Investors"),
                Figure("1,000+", "Containers owned"),
            ),
            trackRecord(null, launch),
        )
    }

    @Test
    fun `the platform's books add to the baseline`() {
        val stats = PlatformStats(
            paidToInvestors = Money("3326.69", "INR"),
            investors = 7,
            units = 11,
            invested = Money("1885000.00", "INR"),
        )
        val figures = trackRecord(stats, launch)
        assertEquals("₹12.1 Cr+", figures[0].value)
        assertEquals("2,000+", figures[2].value)
    }

    @Test
    fun `returns grow by 30 percent of the capital a year after the build-up`() {
        assertEquals(0.0, earningYears(Instant.parse("2021-06-01T00:00:00Z")), 0.0)
        val atLaunch = earningYears(launch)
        assertEquals(atLaunch + 1.0, earningYears(launch.plusMillis((365.25 * 24 * 60 * 60 * 1000).toLong())), 1e-9)
        assertEquals("₹12.5 Cr+", trackRecord(null, Instant.parse("2027-12-19T00:00:00Z"))[1].value)
    }

    @Test
    fun `amounts and counts are rounded down so the plus stays true`() {
        assertEquals("₹8.5 L+", compactRupees(BigDecimal("859999")))
        assertEquals("₹95,000+", compactRupees(BigDecimal("95000.99")))
        assertEquals("950+", roundedCount(950))
        assertEquals("2,100+", roundedCount(2199))
    }
}
