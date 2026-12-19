package com.sealease.app.ui.investor

import com.sealease.app.data.Holding
import com.sealease.app.data.Money
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyIncomeTest {
    private fun holding(id: String, status: String, monthly: String, currency: String = "INR") =
        Holding(id = id, amount = Money("1000.00", currency), monthlyPayout = Money(monthly, currency), status = status)

    @Test
    fun `adds up running investments only`() {
        val holdings = listOf(holding("a", "ACTIVE", "625.00"), holding("b", "ACTIVE", "1333.33"),
            holding("c", "MATURED", "500.00"), holding("d", "AWAITING_ACCEPTANCE", "700.00"))
        assertEquals(listOf(Money("1958.33", "INR")), monthlyIncome(holdings))
    }

    @Test
    fun `nothing running pays nothing`() = assertEquals(emptyList<Money>(), monthlyIncome(listOf(holding("a", "EXITED", "10.00"))))
}
