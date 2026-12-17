package com.sealease.app.alerts

import com.sealease.app.data.AppNotification
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneAlertsTest {

    private fun alert(id: String, read: Boolean = false) = AppNotification(id, title = "Alert $id", read = read, createdAt = "2026-12-17T10:00:00Z")

    @Test
    fun `rings once for each new unread alert`() {
        val latest = listOf(alert("3"), alert("2", read = true), alert("1"))
        assertEquals(listOf("3"), newAlerts(latest, setOf("1")).map { it.id })
        assertEquals(emptyList<AppNotification>(), newAlerts(latest, setOf("1", "2", "3")))
        assertEquals(listOf("3", "1"), newAlerts(latest, emptySet()).map { it.id })
    }

    @Test
    fun `alerts from before signing in on this phone stay quiet`() {
        assertEquals(emptyList<AppNotification>(), newAlerts(listOf(alert("1")), null))
    }
}
