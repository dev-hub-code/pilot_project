package com.sealease.app.ui.support

import com.sealease.app.data.TicketEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class SupportHelpersTest {

    @Test
    fun `articles are split as on the website, never as markup`() {
        val blocks = articleBlocks("## Withdrawals\n\nHow to withdraw:\n<b>not bold</b>\n\n- Open Withdrawals\n- Tap Withdraw funds\n\n1. One\n2) Two\r\n\r\n### Fees")
        assertEquals(listOf(
            ArticleBlock.Heading("Withdrawals", major = true),
            ArticleBlock.Paragraph(listOf("How to withdraw:", "<b>not bold</b>")),
            ArticleBlock.Bullets(listOf("Open Withdrawals", "Tap Withdraw funds")),
            ArticleBlock.Numbered(listOf("One", "Two")),
            ArticleBlock.Heading("Fees", major = false),
        ), blocks)
    }

    @Test
    fun `customers see internal stages as in progress`() {
        assertEquals("In progress", ticketStatusLabel("WAITING_ON_INTERNAL"))
        assertEquals("In progress", ticketStatusLabel("ESCALATED"))
        assertEquals("Awaiting your reply", ticketStatusLabel("WAITING_ON_CUSTOMER"))
    }

    @Test
    fun `history lines`() {
        fun e(type: String, from: String? = null, to: String? = null, actor: String? = null, staff: Boolean = true) =
            TicketEvent("e", type, from, to, staff, actor, null, "2026-12-15T10:00:00Z")
        assertEquals("Asha replied. Waiting for your reply", describeEvent(e("STATUS_CHANGED", "OPEN", "WAITING_ON_CUSTOMER", "Asha")))
        assertEquals("The request closed automatically, 24 hours after it was resolved", describeEvent(e("STATUS_CHANGED", "RESOLVED", "CLOSED")))
        assertEquals("A support agent is now handling your request", describeEvent(e("ASSIGNED")))
        assertEquals("1 KB", formatBytes(200))
        assertEquals("2.5 MB", formatBytes(2_621_440))
    }
}
