package com.sealease.app.ui.common

import com.sealease.app.data.Money
import com.sealease.app.ui.investor.agreementBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app's plan figures must match what the backend will put on the order, to the paisa. */
class MoneyMathTest {

    private fun inr(amount: String) = Money(amount, "INR")

    @Test
    fun `returns match the backend's ProductTerms`() {
        // ProductTermsTest: 1,00,000 at 3% a month (36% a year) over 3 years pays 3,000 a month, 1,08,000 in all.
        val r = planReturns(36.0, 3, inr("100000.00"))
        assertEquals(inr("3000.00"), r.monthly)
        assertEquals(36, r.months)
        assertEquals(inr("108000.00"), r.overTerm)
    }

    @Test
    fun `monthly returns are rounded half-up to the paisa`() {
        // ProductTermsTest: 33,333.33 at 1.75% a month (21% a year) is 583.33.
        assertEquals(inr("583.33"), planReturns(21.0, 1, inr("33333.33")).monthly)
    }

    @Test
    fun `a rate with decimals is not distorted by binary floats`() {
        // 15.5% a year = 1.29166667% a month (8 places, half-up); on 50,000 that is 645.833335 → 645.8333 → 645.83.
        assertEquals(inr("645.83"), planReturns(15.5, 2, inr("50000.00")).monthly)
    }

    @Test
    fun `money adds, multiplies, subtracts and compares exactly`() {
        assertEquals(inr("0.30"), sum(listOf(inr("0.10"), inr("0.20"))))
        assertEquals(inr("0.00"), sum(emptyList()))
        assertEquals(inr("150000.00"), minimumAmount(inr("15000.00"), 10))
        assertEquals(inr("49999.99"), inr("100000.00") - inr("50000.01"))
        assertTrue(inr("100000.00") > inr("99999.99"))
        assertTrue(inr("5.0") >= inr("5.00"))
        assertFalse(inr("0.00").isPositive)
    }

    @Test
    fun `labels read as on the website`() {
        assertEquals("15.00%", formatPercent(15.0))
        assertEquals("1 year", yearsLabel(1))
        assertEquals("3 years", termLabel(36))
        assertEquals("18 months", termLabel(18))
    }

    @Test
    fun `agreement text splits into headings and paragraphs as the PDF does`() {
        val blocks = agreementBlocks("# Parties\nThe investor and SeaLease.\n\nSecond paragraph\nwith two lines.\r\n\r\n# Term")
        assertEquals(
            listOf(true to "Parties", false to "The investor and SeaLease.", false to "Second paragraph\nwith two lines.", true to "Term"),
            blocks,
        )
    }
}
