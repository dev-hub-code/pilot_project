package com.sealease.app.ui.investor

import com.sealease.app.data.Holding
import com.sealease.app.data.Money
import com.sealease.app.data.PayoutMonth
import com.sealease.app.ui.common.formatRupees
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

class HomeHelpersTest {

    private fun inr(amount: String) = Money(amount, "INR")
    private fun month(month: String, paid: String, scheduled: String = "0.00", capital: String = "0.00") =
        PayoutMonth(month, inr(paid), inr("0.00"), inr(scheduled), inr(capital))
    private fun holding(id: String, amount: String, percent: Double, status: String = "ACTIVE") =
        Holding(id, amount = inr(amount), monthlyRentPercent = percent, status = status)

    private val now = YearMonth.of(2026, 12)
    private val months = listOf(month("2026-08", "100.00"), month("2026-10", "200.00"), month("2026-12", "50.00", "150.00"), month("2027-01", "0.00", "200.00"))
    private fun totals(range: ChartRange, received: String = "350.00") =
        performance(months, inr(received), range, now).map { it.label to it.total.toPlainString() }

    @Test
    fun `the chart ends at what has been received and starts at the total before the range`() {
        assertEquals(listOf("Nov" to "300.00", "Dec" to "350.00"), totals(ChartRange.M1))
        // A month without returns keeps the line level.
        assertEquals(listOf("Sep" to "100.00", "Oct" to "300.00", "Nov" to "300.00", "Dec" to "350.00"), totals(ChartRange.M3))
        assertEquals(13, totals(ChartRange.Y1).size)
    }

    @Test
    fun `all time starts with the first returns`() {
        assertEquals("Jul" to "0.00", totals(ChartRange.ALL).first())
        assertEquals("Dec" to "350.00", totals(ChartRange.ALL).last())
        // Returns from before the months loaded are in the starting total.
        assertEquals("Jul" to "650.00", totals(ChartRange.ALL, "1000.00").first())
    }

    @Test
    fun `the next payout is the nearest month with something still to come`() {
        assertEquals(now to inr("150.00"), nextPayout(months, now))
        assertEquals(now.plusMonths(1) to inr("230.00"), nextPayout(listOf(month("2026-12", "50.00"), month("2027-01", "0.00", "200.00", "30.00")), now))
        assertNull(nextPayout(listOf(month("2026-12", "50.00")), now))
    }

    @Test
    fun `the annual return is weighted by amount over running investments`() {
        val holdings = listOf(holding("a", "300000.00", 1.0), holding("b", "100000.00", 2.0), holding("c", "900000.00", 3.0, "MATURED"))
        assertEquals(15.0, annualReturnPercent(holdings)!!, 1e-9)
        assertNull(annualReturnPercent(listOf(holding("c", "900000.00", 3.0, "AWAITING_ACCEPTANCE"))))
    }

    @Test
    fun `the note says when the total counts more than running investments`() {
        assertEquals("Across 5 active investments", investmentsNote(5, 5))
        assertEquals("Across 1 active investment", investmentsNote(1, 1))
        assertEquals("Across 4 investments, 3 active", investmentsNote(3, 4))
        assertEquals("No investments yet", investmentsNote(0, 0))
        // Completed and early-exited investments have paid their capital back: not counted as held.
        assertEquals("No running investments", investmentsNote(0, 0, ended = 2))
        assertEquals("Across 1 active investment", investmentsNote(1, 1, ended = 3))
    }

    @Test
    fun `large figures drop empty paise only`() {
        // Small amounts: only Android, not the JVM these tests run on, groups digits as 25,00,000.
        assertEquals("₹950", formatRupees(inr("950.00")).replace("\u00a0", ""))
        assertEquals("₹344.65", formatRupees(inr("344.65")).replace("\u00a0", ""))
    }
}
