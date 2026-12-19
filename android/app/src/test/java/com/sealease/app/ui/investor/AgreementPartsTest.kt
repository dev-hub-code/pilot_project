package com.sealease.app.ui.investor

import com.sealease.app.ui.investor.AgreementPart.Bullet
import com.sealease.app.ui.investor.AgreementPart.Clause
import com.sealease.app.ui.investor.AgreementPart.Paragraph
import com.sealease.app.ui.investor.AgreementPart.Rule
import com.sealease.app.ui.investor.AgreementPart.TableRow
import org.junit.Assert.assertEquals
import org.junit.Test

class AgreementPartsTest {
    @Test
    fun `clauses and lettered points keep their number`() {
        assertEquals(listOf(Clause("1.1", "The Investor has agreed.")), agreementParts("1.1 The Investor has agreed."))
        assertEquals(listOf(Clause("a.", "They have read it.")), agreementParts("a. They have read it."))
    }

    @Test
    fun `bullets and plain lines are told apart`() = assertEquals(
        listOf(Paragraph("Including:\nfor example"), Bullet("Leasing."), Bullet("Insurance.")),
        agreementParts("Including:\nfor example\n- Leasing.\n- Insurance."))

    @Test
    fun `a table loses only its drawing`() = assertEquals(
        listOf(TableRow(listOf("Particulars", "Details"), true), TableRow(listOf("Tenure", "36 months"), false)),
        agreementParts("| Particulars | Details |\n  ---------------------\n| Tenure | 36 months |"))

    @Test
    fun `a line of dashes is a rule and an ordinary sentence is left alone`() {
        assertEquals(listOf(Rule), agreementParts("-----------------------------"))
        assertEquals(listOf(Paragraph("Investor ID: SL03538")), agreementParts("Investor ID: SL03538"))
    }
}
