package com.sealease.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class PlanRateTest {

    @Test
    fun `network plans read by the month, online plans by the year`() {
        assertEquals(PlanRate("2.00%", "a month"), planRate(24.0, "NETWORK"))
        assertEquals(PlanRate("1.50%", "a month"), planRate(18.0, "NETWORK"))
        // A twelfth that would round keeps up to 4 decimals.
        assertEquals(PlanRate("2.0833%", "a month"), planRate(25.0, "NETWORK"))
        assertEquals(PlanRate("24.00%", "a year"), planRate(24.0, "ONLINE"))
        assertEquals(PlanRate("24.00%", "a year"), planRate(24.0, null))
    }

    @Test
    fun `exited investments have their own wording`() {
        assertEquals("Exited early", holdingStatusLabel("EXITED"))
        assertEquals("Settlement offered", earlyExitStatusLabel("OFFERED"))
    }
}
