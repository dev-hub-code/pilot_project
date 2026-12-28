package com.sealease.app.ui.orders

import com.sealease.app.data.Payment
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** Who records the cash of a payment, from what the API sends. */
class CashStageTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun payment(branch: String?, receipt: String? = null, takenAt: String? = null): Payment {
        fun text(value: String?) = value?.let { "\"$it\"" } ?: "null"
        return json.decodeFromString(
            """{"id":"p","orderId":"o","method":"OFFICE_CASH","amount":{"amount":"50000.00","currency":"INR"},"status":"PENDING",
               "createdAt":"2026-12-25T05:00:00Z","receiptNumber":${text(receipt)},"receiptSubmittedAt":null,"cashBranch":${text(takenAt)},
               "officeCash":{"reference":"PAY-1","amount":{"amount":"50000.00","currency":"INR"},"address":"1 Main Road","hours":"10 to 6",
               "payBy":"2026-12-27T05:00:00Z","branch":${text(branch)}}}""",
        )
    }

    @Test
    fun `the office's receipt number is entered by the investor`() {
        assertEquals(CashStage.OFFICE, cashStage(payment(branch = null)))
        assertEquals(CashStage.OFFICE, cashStage(payment(branch = null, receipt = "R-1")))
    }

    @Test
    fun `a branch that takes cash asks for no receipt number`() {
        assertEquals(CashStage.BRING_TO_BRANCH, cashStage(payment(branch = "Satara")))
    }

    @Test
    fun `cash the branch took is shown as received, also after its desk was switched off`() {
        assertEquals(CashStage.RECEIVED_AT_BRANCH, cashStage(payment(branch = "Satara", receipt = "CR-1", takenAt = "Satara")))
        assertEquals(CashStage.RECEIVED_AT_BRANCH, cashStage(payment(branch = null, receipt = "CR-1", takenAt = "Satara")))
    }

    @Test
    fun `someone who already paid the office is not asked for the cash again`() {
        assertEquals(CashStage.OFFICE, cashStage(payment(branch = "Satara", receipt = "R-1")))
    }
}
