package com.sealease.app.ui.notifications

import com.sealease.app.data.AppNotification
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertsByDayTest {
    private fun alert(id: String, at: String) = AppNotification(id = id, title = id, createdAt = at)

    @Test
    fun `days turn at midnight where the phone is, not in UTC`() {
        val now = Instant.parse("2026-12-19T13:00:00Z")
        val groups = alertsByDay(listOf(
            alert("today", "2026-12-18T18:30:00Z"), // 00:00 on the 19th in India
            alert("yesterday", "2026-12-18T18:29:59Z"),
            alert("earlier", "2026-12-17T18:29:59Z"),
            alert("unreadable", "soon"),
        ), now, ZoneId.of("Asia/Kolkata"))
        assertEquals(listOf("Today" to listOf("today"), "Yesterday" to listOf("yesterday"), "Earlier" to listOf("earlier", "unreadable")),
            groups.map { (day, alerts) -> day to alerts.map { it.id } })
    }
}
