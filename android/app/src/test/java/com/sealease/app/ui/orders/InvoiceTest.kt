package com.sealease.app.ui.orders

import com.sealease.app.data.Invoice
import com.sealease.app.data.InvoiceParty
import com.sealease.app.data.Money
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceTest {

    private fun invoice(number: String) = Invoice("i-1", number, "o-1", "ORD-1", "2026-12-28T10:00:00Z",
        InvoiceParty("SeaLease"), InvoiceParty("Asha"), total = Money("100.00", "INR"))

    @Test
    fun `only a demo account's invoice is a demonstration`() {
        assertTrue(invoice("INV-D900001").demonstration)
        assertFalse(invoice("INV-2026-000042").demonstration)
    }
}
