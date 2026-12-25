package com.sealease.app.ui.investor

import com.sealease.app.data.Withdrawal
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a cash withdrawal is collected and whether to go yet, from what the API sends. */
class CashCollectionTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun withdrawal(point: String): Withdrawal = json.decodeFromString(
        """{"id":"w","reference":"WD-1","amount":{"amount":"700.00","currency":"INR"},"status":"APPROVED","payoutMethod":"OFFICE_CASH",
           "createdAt":"2026-12-25T05:00:00Z","cashPoint":$point}""",
    )

    private fun point(ready: Boolean, awaitingCash: Boolean) =
        withdrawal("""{"name":"Satara Branch","address":"12 Powai Naka","hours":"10 to 5","ready":$ready,"awaitingCash":$awaitingCash}""")

    @Test
    fun `the branch that pays is named, else our office`() {
        assertEquals("Cash at Satara Branch", cashPlace(point(ready = true, awaitingCash = false)))
        assertEquals("Cash at our office", cashPlace(withdrawal("""{"name":"Our office","address":null,"hours":"","ready":false,"awaitingCash":false}""")))
        assertEquals("Cash at our office", cashPlace(withdrawal("null")))
    }

    @Test
    fun `only cash that is ready may be collected`() {
        fun note(ready: Boolean, awaitingCash: Boolean) = collectionNote(point(ready, awaitingCash).cashPoint!!)
        assertTrue(note(ready = true, awaitingCash = false).startsWith("Approved for collection"))
        assertTrue("do not visit" in note(ready = false, awaitingCash = true))
        assertTrue(note(ready = false, awaitingCash = false).startsWith("Not ready to collect yet"))
    }
}
