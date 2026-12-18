package com.sealease.app.ui.investor

import com.sealease.app.data.Money
import com.sealease.app.data.ReferralMonth
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class ReferralChartTest {

    private fun month(month: String, total: String, currency: String = "INR") = ReferralMonth(month, emptyList(), Money(total, currency))

    @Test
    fun `the last six months oldest first, empty months at zero`() {
        val months = commissionMonths(
            listOf(month("2026-12", "300.00"), month("2026-10", "120.50"), month("2026-05", "999.00"), month("2026-11", "5.00", "USD")),
            YearMonth.of(2026, 12),
        )
        assertEquals(
            listOf("2026-07" to "0", "2026-08" to "0", "2026-09" to "0", "2026-10" to "120.50", "2026-11" to "0", "2026-12" to "300.00"),
            months.map { (m, v) -> m.toString() to v.toPlainString() },
        )
    }
}
