package com.sealease.app.ui.investor

import com.sealease.app.data.LeaseRent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class EarningsHelpersTest {

    private val lease = LeaseRent(
        holdingId = "h-1",
        startsAt = "2026-01-01T00:00:00Z",
        endsAt = "2027-01-01T00:00:00Z",
        creditedUntil = "2026-07-02T12:00:00Z",
    )

    @Test
    fun `term progress is by time credited, as on the website`() {
        assertEquals(50.0, leasePercent(lease), 0.01)
        assertEquals(0.0, leasePercent(lease.copy(creditedUntil = lease.startsAt)), 0.0)
        assertEquals(100.0, leasePercent(lease.copy(creditedUntil = "2027-06-01T00:00:00Z")), 0.0)
    }

    @Test
    fun `a lease note says where its returns stand`() {
        val now = Instant.parse("2026-08-01T00:00:00Z")
        assertTrue(leaseNote(lease.copy(status = "COMPLETED"), now).startsWith("Ended "))
        assertTrue(leaseNote(lease.copy(startsAt = "2026-09-01T00:00:00Z"), now).startsWith("Starts "))
        assertTrue(leaseNote(lease.copy(creditedUntil = lease.startsAt), now).endsWith("waiting for the first credit"))
        val exited = lease.copy(status = "COMPLETED", completedAt = "2026-07-02T12:03:00Z")
        assertTrue(exitedEarly(exited))
        assertTrue(leaseNote(exited, now).startsWith("Ended 2 Jul"))
        assertFalse(exitedEarly(exited.copy(creditedUntil = lease.endsAt)))
        assertTrue(leaseNote(lease, now).startsWith("Credited to "))
    }

    @Test
    fun `the next credit note`() {
        val now = Instant.parse("2026-08-01T00:00:00Z")
        assertEquals("Credited every hour once your term starts", nextCreditNote(null, "every hour", now))
        assertEquals("Next credit any minute now", nextCreditNote("2026-07-31T23:00:00Z", "every hour", now))
        assertTrue(nextCreditNote("2026-08-01T01:00:00Z", "every hour", now).endsWith("(credited every hour)"))
    }

    @Test
    fun `statement periods match the website's buttons`() {
        val p = periodPresets(LocalDate.of(2026, 3, 15))
        assertEquals(Period("This month", "2026-03-01", "2026-03-15"), p[0])
        assertEquals(Period("Last month", "2026-02-01", "2026-02-28"), p[1])
        assertEquals(Period("Year to date", "2026-01-01", "2026-03-15"), p[2])
        assertEquals(Period("Last year", "2025-01-01", "2025-12-31"), p[3])
        // January: last month is December of the year before.
        assertEquals(Period("Last month", "2025-12-01", "2025-12-31"), periodPresets(LocalDate.of(2026, 1, 10))[1])
    }

    @Test
    fun `months and file names`() {
        assertEquals("December 2026", formatMonth("2026-12"))
        assertEquals("SeaLease-statement-2026-12-01-to-2026-12-15.pdf", statementFileName("2026-12-01", "2026-12-15", "pdf"))
    }
}
