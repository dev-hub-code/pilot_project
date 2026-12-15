package com.sealease.app.ui.investor

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.Tone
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
            Text("Investment agreement", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Hint("${a.agreementNumber} · issued ${formatDateTime(a.generatedAt)}")
        }
        item {
            if (toAccept) Notice(Tone.WARNING, "Read the agreement below. Your term and returns start only once you accept it.")
            else Notice(Tone.SUCCESS, a.acceptedAt?.let { "You accepted this agreement on ${formatDateTime(it)}." } ?: "This agreement needs no acceptance.")
        }
        item {
            SectionCard {
                Text(a.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                agreementBlocks(doc.body).forEach { (heading, text) ->
                    if (heading) Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    else Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item { OutlinedButton(onClick = openPdf, modifier = Modifier.fillMaxWidth()) { Text("Open PDF") } }
        if (toAccept) {
            item {
                SectionCard("Accept the agreement") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = agree, onCheckedChange = { agree = it })
                        Text(
                            "I have read investment agreement ${a.agreementNumber} and accept it. I understand my term and returns start at the next full hour after I accept.",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                        )
                    }
                    Button(
                        onClick = {
                            loader.act(null, { api.acceptAgreement(holdingId) }, onDone = { accepted(it.agreementNumber) }, reload = false)
                        },
                        enabled = agree && !loader.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (loader.busy) "Accepting…" else "Accept and start my term") }
                }
            }
        }
    }
}
