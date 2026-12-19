package com.sealease.app.ui.investor

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.EarlyExit
import com.sealease.app.data.Holding
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.earlyExitStatusLabel
import com.sealease.app.ui.common.earlyExitTone
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.rememberLoader
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class EarlyExitView(val holding: Holding?, val exit: EarlyExit?)

class EarlyExitActions(
    val ticket: (String) -> Unit,
    val withdrawal: (String) -> Unit,
)

/**
 * Asking to exit one investment early, and deciding on the settlement finance offers. As the web's
 * /portfolio/[id]/early-exit. While a request is open, the investment's returns (and the uplines' commission on them)
 * are on hold; declined or turned down, they are credited in full.
 */
@Composable
fun EarlyExitScreen(api: SeaLeaseApi, holdingId: String, snackbar: SnackbarHostState, go: EarlyExitActions) {
    val loader = rememberLoader("early-exit-$holdingId") {
        coroutineScope {
            val portfolio = async { api.portfolio() }
            val exits = async { api.earlyExits() }
            // Latest first: the one that decides what this screen shows.
            EarlyExitView(portfolio.await().holdings.firstOrNull { it.id == holdingId }, exits.await().firstOrNull { it.holdingId == holdingId })
        }
    }
    RefreshOnResume(loader)
    LoadedList(loader, snackbar) { view ->
        val h = view.holding
        if (h == null) {
            item { Notice(Tone.WARNING, "This investment could not be found.") }
            return@LoadedList
        }
        val exit = view.exit
        item {
            Text("Early exit", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Hint("${h.productTitle ?: h.productCode ?: "Plan"} · invested ${formatMoney(h.amount)}")
        }
        if (exit != null) item { RequestCard(exit, go) }
        if (exit?.status == "OFFERED" && exit.offer != null) {
            item { OfferCard(exit, loader.busy) { password, onError -> loader.act("Accepted. The settlement is being paid as a withdrawal.", { api.acceptEarlyExit(exit.id, password) }, onError = onError) } }
        }
        if (exit?.open == true) {
            item {
                DeclineCard(offered = exit.status == "OFFERED", busy = loader.busy) { note ->
                    loader.act("Done. Your investment carries on, and the returns held back are credited at the next run.",
                        { api.declineEarlyExit(exit.id, note) })
                }
            }
        }
        if (exit?.open != true && h.status == "ACTIVE") {
            item {
                RequestForm(h.productTitle ?: "this investment", again = exit != null, busy = loader.busy) { reason, onError ->
                    loader.act("Request sent. Our team will be in touch on your support ticket.", { api.requestEarlyExit(holdingId, reason) }, onError = onError)
                }
            }
        }
        if (exit == null && h.status != "ACTIVE") item { Notice(Tone.NEUTRAL, "Only a running investment can be exited early.") }
    }
}

@Composable
private fun RequestCard(exit: EarlyExit, go: EarlyExitActions) = SectionCard("Your request") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StatusChip(earlyExitStatusLabel(exit.status), earlyExitTone(exit.status))
        Hint("Asked ${formatDateTime(exit.requestedAt)}", Modifier.padding(start = 8.dp).weight(1f))
    }
    Field("Reason", exit.reason)
    when (exit.status) {
        "REQUESTED" -> Notice(Tone.NEUTRAL, "Our team is reviewing your request, and finance will offer a settlement amount on your ticket. " +
            "Until it is decided, this investment's returns are on hold. If it does not go ahead, they are credited in full.")
        "REJECTED" -> Notice(Tone.WARNING, "We could not take this request" + (exit.decisionNote?.let { ": $it" } ?: ".") + " Your investment carries on.")
        "DECLINED" -> Hint("You kept this investment. Its returns carry on as before.")
        "ACCEPTED" -> {
            Notice(Tone.SUCCESS, "You accepted ${formatMoney(exit.offer)} and this investment has ended. The settlement is being paid as a withdrawal.")
            exit.withdrawalId?.let { id -> TextButton(onClick = { go.withdrawal(id) }) { Text("Track the withdrawal") } }
        }
    }
    TextButton(onClick = { go.ticket(exit.ticketId) }) { Text("Open the support ticket") }
}

@Composable
private fun OfferCard(exit: EarlyExit, busy: Boolean, accept: (String, (com.sealease.app.data.ApiException) -> Unit) -> Unit) =
    SectionCard("Settlement offered") {
        val amount = formatMoney(exit.offer)
        BigFigure("Offered${exit.offeredAt?.let { " " + formatDateTime(it) } ?: ""}", amount)
        exit.offerNote?.let { Hint(it) }
        Text("If you accept, this investment ends now and the amount is paid to you as a withdrawal, with no fee or tax taken " +
            "from it. Returns already credited to your wallet stay yours.", style = MaterialTheme.typography.bodyMedium)
        Notice(Tone.WARNING, "Returns on hold since you asked to exit are not paid if you accept.")
        val password = rememberTextFieldState()
        var error by remember { mutableStateOf<String?>(null) }
        var confirming by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(password.text) { error = null }
        OutlinedSecureTextField(
            state = password,
            label = { Text("Confirm with your password") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { if (password.text.isEmpty()) error = "Enter your password to confirm" else confirming = true },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Accepting…" else "Accept $amount") }
        if (confirming) {
            ConfirmDialog("Accept the settlement?", "Accept $amount and end this investment? Returns on hold are not paid. This cannot be undone.", "Accept",
                onDismiss = { confirming = false }) {
                confirming = false
                accept(password.text.toString()) { e -> error = e.fieldErrors["password"] ?: e.message }
            }
        }
    }

@Composable
private fun DeclineCard(offered: Boolean, busy: Boolean, decline: (String) -> Unit) =
    SectionCard(if (offered) "Keep the investment" else "Changed your mind?") {
        var note by rememberSaveable { mutableStateOf("") }
        var confirming by rememberSaveable { mutableStateOf(false) }
        OutlinedTextField(value = note, onValueChange = { note = it.take(1000) }, label = { Text("Note (optional)") },
            minLines = 2, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { confirming = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (offered) "Decline and keep the investment" else "Withdraw my request")
        }
        if (confirming) {
            ConfirmDialog(
                if (offered) "Decline the offer?" else "Withdraw your request?",
                if (offered) "Decline the offer and keep this investment?" else "Withdraw your early exit request and keep this investment?",
                if (offered) "Decline" else "Withdraw",
                onDismiss = { confirming = false },
            ) {
                confirming = false
                decline(note)
            }
        }
    }

@Composable
private fun RequestForm(title: String, again: Boolean, busy: Boolean, submit: (String, (com.sealease.app.data.ApiException) -> Unit) -> Unit) =
    SectionCard(if (again) "Ask again" else "Ask to exit early") {
        Hint("Your request opens a support ticket. Finance looks at your investment and offers a settlement amount, which you can accept or decline.")
        Notice(Tone.WARNING, "While your request is open, this investment's returns (and your referrers' commission on them) are on hold. " +
            "If you accept a settlement, the returns on hold are not paid. If you decline the offer or the request does not go ahead, " +
            "the investment carries on and the held-back returns are credited.")
        var reason by rememberSaveable { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var confirming by rememberSaveable { mutableStateOf(false) }
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it.take(1000); error = null },
            label = { Text("Why do you want to exit early?") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { if (reason.trim().length < 3) error = "Tell us why you want to exit" else confirming = true },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Sending…" else "Request early exit") }
        if (confirming) {
            ConfirmDialog("Request early exit?", "Ask to exit $title early? Its returns are put on hold until the request is decided.", "Request",
                onDismiss = { confirming = false }) {
                confirming = false
                submit(reason) { e -> error = e.fieldErrors["reason"] ?: e.message }
            }
        }
    }
