package com.sealease.app.ui.investor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.account.FormSection
import com.sealease.app.ui.account.OnboardingButton
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.rememberLoader

/** Agreement wording in blocks: a blank line separates paragraphs and "# " starts a heading (as AgreementRenderer). */
internal fun agreementBlocks(body: String): List<Pair<Boolean, String>> = buildList {
    for (block in body.replace("\r\n", "\n").split(Regex("\n\\s*\n"))) {
        var text = block.trim()
        if (text.isEmpty()) continue
        if (text.startsWith("# ")) {
            val end = text.indexOf('\n')
            add(true to (if (end < 0) text else text.substring(0, end)).removePrefix("# ").trim())
            text = if (end < 0) "" else text.substring(end + 1).trim()
            if (text.isEmpty()) continue
        }
        add(false to text)
    }
}

/** How a paragraph of the agreement is laid out. Only the layout differs: every word is shown as written. */
internal sealed interface AgreementPart {
    data class Paragraph(val text: String) : AgreementPart
    /** "1.1 The Investor…" or "a. They have…": the number stands beside its text. */
    data class Clause(val number: String, val text: String) : AgreementPart
    data class Bullet(val text: String) : AgreementPart
    data class TableRow(val cells: List<String>, val header: Boolean) : AgreementPart
    data object Rule : AgreementPart
}

private val CLAUSE = Regex("^(\\d+\\.\\d+|[a-z]\\.)\\s+(.+)$")
private val RULE = Regex("^-{3,}$")

internal fun agreementParts(text: String): List<AgreementPart> {
    val parts = mutableListOf<AgreementPart>()
    val plain = mutableListOf<String>()
    fun flush() {
        if (plain.isNotEmpty()) parts += AgreementPart.Paragraph(plain.joinToString("\n"))
        plain.clear()
    }
    var inTable = false
    for (raw in text.lines()) {
        val line = raw.trim()
        val clause = CLAUSE.matchEntire(line)
        when {
            line.startsWith("|") && line.endsWith("|") && line.length > 1 -> {
                flush()
                val cells = line.trim('|').split("|").map { it.trim() }
                // The line under a table's header only draws the table.
                if (!cells.all { it.isNotEmpty() && it.all { c -> c == '-' || c == ':' } }) parts += AgreementPart.TableRow(cells, header = !inTable)
                inTable = true
                continue
            }
            RULE.matches(line) -> {
                flush()
                if (inTable) continue
                parts += AgreementPart.Rule
            }
            line.startsWith("- ") -> { flush(); parts += AgreementPart.Bullet(line.removePrefix("- ").trim()) }
            clause != null -> { flush(); parts += AgreementPart.Clause(clause.groupValues[1], clause.groupValues[2]) }
            else -> plain += line
        }
        inTable = false
    }
    flush()
    return parts
}

/**
 * An investment agreement to read and accept: the term and its returns start only once it is accepted. As the web's
 * /portfolio/[id]/agreement. An accepted agreement opens as its PDF instead.
 */
@Composable
fun AgreementScreen(api: SeaLeaseApi, holdingId: String, snackbar: SnackbarHostState, openPdf: () -> Unit, accepted: (String) -> Unit) {
    val loader = rememberLoader("agreement-$holdingId") { api.agreement(holdingId) }
    var agree by rememberSaveable { mutableStateOf(false) }
    LoadedList(loader, snackbar) { doc ->
        val a = doc.agreement
        val toAccept = a.acceptanceRequired && a.acceptedAt == null
        item {
            OverviewHeader(Icons.Filled.Description, a.agreementNumber, a.title, "Issued ${formatDateTime(a.generatedAt)}",
                MaterialTheme.typography.headlineSmall) {
                Text(
                    if (toAccept) "Read the agreement, then accept it at the end. Your term and returns start only once you accept."
                    else a.acceptedAt?.let { "You accepted this agreement on ${formatDateTime(it)}." } ?: "This agreement needs no acceptance.",
                    style = MaterialTheme.typography.bodyMedium, color = Color.White,
                )
                HeaderButton("Open PDF", main = false, Modifier.fillMaxWidth(), openPdf)
            }
        }
        item {
            PlainCard {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    agreementBlocks(doc.body).forEachIndexed { i, (heading, text) ->
                        if (heading) {
                            Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = if (i == 0) 0.dp else 8.dp).semantics { heading() })
                        } else agreementParts(text).forEach { AgreementPartView(it) }
                    }
                }
            }
        }
        if (toAccept) {
            item {
                FormSection(Icons.Filled.VerifiedUser, "Accept the agreement", a.agreementNumber) {
                    Row(
                        Modifier.fillMaxWidth().toggleable(value = agree, role = Role.Checkbox, onValueChange = { agree = it }).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = agree, onCheckedChange = null)
                        Text(
                            "I have read investment agreement ${a.agreementNumber} and accept it. I understand my term and returns start at the next full hour after I accept.",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 12.dp),
                        )
                    }
                    OnboardingButton(if (loader.busy) "Accepting…" else "Accept and start my term", enabled = agree && !loader.busy) {
                        loader.act(null, { api.acceptAgreement(holdingId) }, onDone = { accepted(it.agreementNumber) }, reload = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgreementPartView(part: AgreementPart) {
    val body = MaterialTheme.typography.bodyMedium
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (part) {
        is AgreementPart.Paragraph -> Text(part.text, style = body)
        is AgreementPart.Clause -> Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(part.number, style = body, fontWeight = FontWeight.Medium, color = muted, modifier = Modifier.widthIn(min = 36.dp))
            Text(part.text, style = body, modifier = Modifier.weight(1f))
        }
        is AgreementPart.Bullet -> Row(Modifier.fillMaxWidth().padding(start = 36.dp).semantics(mergeDescendants = true) {}) {
            Text("•", style = body, color = muted, modifier = Modifier.widthIn(min = 16.dp))
            Text(part.text, style = body, modifier = Modifier.weight(1f))
        }
        is AgreementPart.TableRow -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                part.cells.forEachIndexed { i, cell ->
                    Text(cell, style = if (part.header) MaterialTheme.typography.labelMedium else body,
                        color = if (part.header || i == 0) muted else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (i > 0 && !part.header) FontWeight.SemiBold else null,
                        textAlign = if (i > 0) TextAlign.End else TextAlign.Start, modifier = Modifier.weight(1f))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        AgreementPart.Rule -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
