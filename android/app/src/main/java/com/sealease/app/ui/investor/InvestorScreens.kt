package com.sealease.app.ui.investor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.CashPoint
import com.sealease.app.data.EarlyExit
import com.sealease.app.data.Holding
import com.sealease.app.data.LeaseAgreement
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Withdrawal
import com.sealease.app.ui.account.FormSection
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.compareTo
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.formatRupees
import com.sealease.app.ui.common.holdingStatusLabel
import com.sealease.app.ui.common.isPositive
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.sum
import com.sealease.app.ui.common.toneFor
import com.sealease.app.ui.common.withdrawalStatusLabel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Asks the investor to accept the agreements of paid investments: their returns start only once accepted. */
@Composable
internal fun AgreementPrompt(holdings: List<Holding>, open: (String) -> Unit) {
    val toAccept = holdings.filter { it.status == "AWAITING_ACCEPTANCE" }
    val first = toAccept.firstOrNull() ?: return
    val one = toAccept.size == 1
    ActionCard(
        Icons.Filled.Description,
        title = if (one) "Accept your agreement" else "${toAccept.size} agreements to accept",
        about = toAccept.mapNotNull { it.productTitle ?: it.productCode }.distinct().joinToString(", "),
        amount = formatRupees(sum(toAccept.map { it.amount })),
        note = "Your payment is confirmed. Returns start once you accept.",
        button = if (one) "Review and accept" else "Review the first one",
    ) { open(first.id) }
}

private data class PortfolioView(
    val portfolio: com.sealease.app.data.Portfolio,
    val earnings: com.sealease.app.data.EarningsSummary,
    val agreements: Map<String, LeaseAgreement>,
    /** Each investment's latest early exit request. */
    val exits: Map<String, EarlyExit>,
)

/** Filters as on the web's portfolio: null is "All". */
private val HOLDING_FILTERS = listOf(null to "All", "ACTIVE" to "Running", "AWAITING_ACCEPTANCE" to "Needs acceptance", "MATURED" to "Completed",
    "EXITED" to "Exited early")

/** The investor's investments, their terms, returns so far and agreements. As the web's /portfolio. */
@Composable
fun PortfolioScreen(
    api: SeaLeaseApi,
    snackbar: SnackbarHostState,
    invest: () -> Unit,
    orders: () -> Unit,
    openAgreement: (String) -> Unit,
    openAgreementPdf: (String) -> Unit,
    openEarlyExit: (String) -> Unit,
) {
    val loader = rememberLoader("portfolio") {
        coroutineScope {
            val portfolio = async { api.portfolio() }
            val earnings = async { api.earnings() }
            val agreements = async { api.agreements() }
            // Optional: the investments show without it.
            val exits = async { runCatching { api.earlyExits() }.getOrDefault(emptyList()) }
            PortfolioView(portfolio.await(), earnings.await(), agreements.await().associateBy { it.holdingId },
                // Latest first, so the first one per investment is the one that counts.
                exits.await().groupBy { it.holdingId }.mapValues { it.value.first() })
        }
    }
    RefreshOnResume(loader)
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    LoadedList(loader, snackbar) { view ->
        val holdings = view.portfolio.holdings
        val leases = view.earnings.leases.associateBy { it.holdingId }
        item {
            PortfolioHeader(view.portfolio, view.earnings.rentPaid, invest, orders)
        }
        if (holdings.any { it.status == "AWAITING_ACCEPTANCE" }) item { AgreementPrompt(holdings, openAgreement) }
        if (holdings.isEmpty()) {
            item { EmptyNote("No investments yet. Your investments appear here once your payment is confirmed.") }
        } else {
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HOLDING_FILTERS.forEach { (status, label) ->
                        val count = if (status == null) holdings.size else holdings.count { it.status == status }
                        if (status == null || count > 0) {
                            FilterChip(selected = filter == status, onClick = { filter = status }, label = { Text("$label $count") })
                        }
                    }
                }
            }
            val shown = if (filter == null) holdings else holdings.filter { it.status == filter }
            if (shown.isEmpty()) item { EmptyNote("No investments here. Choose another filter to see your other investments.") }
            items(shown, key = { it.id }) { h ->
                HoldingCard(h, leases[h.id], view.agreements[h.id], view.exits[h.id], openAgreement = { openAgreement(h.id) },
                    openPdf = { openAgreementPdf(h.id) }, openEarlyExit = { openEarlyExit(h.id) })
            }
        }
        item {
            Hint("Once your payment is confirmed, your investment agreement is issued. When you accept the agreement, the term starts at the next full hour and returns are credited to your wallet from then on.")
        }
    }
}

private data class WithdrawalsView(
    val overview: com.sealease.app.data.WithdrawalOverview,
    val history: com.sealease.app.data.PageResponse<Withdrawal>,
    val kycStatus: String?,
    val mode: com.sealease.app.data.ReferralPayoutMode?,
    val policy: com.sealease.app.data.WithdrawalPolicy?,
)

class WithdrawalsActions(
    val open: (String) -> Unit,
    val request: () -> Unit,
    val verify: () -> Unit,
    val bankAccounts: () -> Unit,
)

/**
 * The investor's wallets, what they can withdraw, their withdrawals, and how they are paid. Online investors request
 * withdrawals here; network investors are paid by withdrawal runs. As the web's /withdrawals.
 */
@Composable
fun WithdrawalsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, go: WithdrawalsActions) {
    val loader = rememberLoader("withdrawals") {
        coroutineScope {
            val overview = async { api.withdrawalOverview() }
            val history = async { api.myWithdrawals() }
            val profile = async { runCatching { api.profile().kycStatus }.getOrNull() }
            val mode = async { runCatching { api.payoutMode() }.getOrNull() }
            val policy = async { runCatching { api.withdrawalPolicy() }.getOrNull() }
            WithdrawalsView(overview.await(), history.await(), profile.await(), mode.await(), policy.await())
        }
    }
    RefreshOnResume(loader)
    LoadedList(loader, snackbar) { view ->
        val o = view.overview
        val kycApproved = view.kycStatus == "APPROVED"
        val requestable = o.wallets.any { it.openWithdrawalId == null && it.available >= o.minimum }
        if (!kycApproved) {
            item {
                Notice(Tone.WARNING) {
                    Text("Verify your identity to be paid.")
                    TextButton(onClick = go.verify) { Text("Start verification") }
                }
            }
        }
        item {
            OverviewHeader(Icons.Filled.AccountBalanceWallet, "Available to withdraw", formatMoney(o.available),
                if (o.canRequest) "Minimum withdrawal ${formatMoney(o.minimum)}" else "Paid out to you when our team makes a withdrawal") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeaderFigure("Pending", formatMoney(o.pending), Modifier.weight(1f))
                    HeaderFigure("Total withdrawn", formatMoney(o.withdrawn), Modifier.weight(1f))
                }
                if (o.canRequest && kycApproved && requestable) {
                    HeaderButton("Withdraw funds", main = true, Modifier.fillMaxWidth(), go.request)
                } else if (o.canRequest && kycApproved) {
                    Text("To withdraw, a wallet needs at least ${formatMoney(o.minimum)} and no withdrawal already in progress.",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                }
            }
        }
        if (o.canRequest && o.bankAccounts.isEmpty() && o.payoutMethod != "OFFICE_CASH") {
            item {
                Notice(Tone.WARNING) {
                    Text("You need a verified bank account to withdraw.")
                    TextButton(onClick = go.bankAccounts) { Text("Add one") }
                }
            }
        }
        val wallets = o.wallets.filter { it.available.isPositive || it.openWithdrawalId != null }.ifEmpty { o.wallets.take(1) }
        if (wallets.isNotEmpty()) {
            item { SectionTitle("Your wallets") }
            item {
                RowsCard(wallets) { w ->
                    ListRow(Icons.Filled.AccountBalanceWallet, walletLabel(w.balance),
                        if (w.openWithdrawalId != null) "${w.openWithdrawalReference} in progress" else if (w.available.isPositive) "In this wallet now" else "Empty for now",
                        onClick = w.openWithdrawalId?.let { open -> { go.open(open) } }) { RowAmount(formatMoney(w.available)) }
                }
            }
        }
        item {
            FormSection(Icons.AutoMirrored.Filled.TrendingUp, "Your investments",
                if (o.activePlans == 1) "1 active plan" else "${o.activePlans} active plans") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Figure("Total invested", formatMoney(o.totalInvestment), Modifier.weight(1f))
                    Figure("Total earned", formatMoney(o.totalEarned), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                }
                Figure("Locked investment", formatMoney(o.locked), Modifier.fillMaxWidth())
            }
        }
        if (o.investments.isNotEmpty()) {
            item { SectionTitle("What you can withdraw, by investment") }
            item { RowsCard(o.investments) { InvestmentEligibility(it) } }
        }
        item { SectionTitle("Withdrawal history") }
        if (view.history.content.isEmpty()) {
            item {
                EmptyCard(Icons.Filled.History, "No withdrawals yet",
                    if (o.canRequest) "Withdrawals you request appear here." else "Your earnings are paid out when our team next makes a withdrawal.")
            }
        } else {
            item { RowsCard(view.history.content) { w -> WithdrawalRow(w) { go.open(w.id) } } }
        }
        view.mode?.let { mode ->
            item { PayoutModeCard(mode, view.policy, o.bankAccounts.any { it.primary }, loader.busy) { chosen ->
                loader.act(
                    if (chosen == "OFFICE_CASH") "Saved. Collect your earnings in cash at our office." else "Saved. Your earnings will be paid into your bank account.",
                    { api.choosePayoutMode(chosen) },
                )
            } }
        }
    }
}

/** How returns and referral earnings are paid: network investors choose bank or cash at the office. */
@Composable
private fun PayoutModeCard(
    mode: com.sealease.app.data.ReferralPayoutMode,
    policy: com.sealease.app.data.WithdrawalPolicy?,
    bankAvailable: Boolean,
    busy: Boolean,
    choose: (String) -> Unit,
) {
    FormSection(Icons.Filled.AccountBalance, "How you are paid") {
        if (!mode.changeable) {
            Hint("Your returns and referral earnings are always paid by bank transfer.")
            return@FormSection
        }
        var chosen by rememberSaveable(mode.mode) { mutableStateOf(if (bankAvailable) mode.mode else "OFFICE_CASH") }
        Hint("One choice covers your returns and referral earnings. You can change it at any time; it applies to withdrawals made from then on.")
        mode.chosenAt?.takeIf { mode.chosen }?.let { Hint("Last changed on ${formatDate(it)}.") }
        listOf("BANK_TRANSFER" to "Into my bank account" + if (bankAvailable) "" else " (add and verify a bank account first)",
            "OFFICE_CASH" to "In cash at the office").forEach { (value, label) ->
            val enabled = value != "BANK_TRANSFER" || bankAvailable
            Row(
                Modifier.fillMaxWidth().selectable(selected = chosen == value, enabled = enabled, onClick = { chosen = value }, role = Role.RadioButton),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = chosen == value, onClick = null, enabled = enabled)
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(onClick = { choose(chosen) }, enabled = chosen != mode.mode && !busy, modifier = Modifier.fillMaxWidth()) { Text("Save my choice") }
        policy?.takeIf { it.officeAddress.isNotBlank() }?.let {
            Hint("Cash is collected at ${it.officeAddress} (${it.officeHours}). Bring photo ID; you sign a receipt for the cash. " +
                "Each withdrawal shows its own place: open it before you visit.")
        }
    }
}

@Composable
private fun WithdrawalRow(w: Withdrawal, onClick: () -> Unit) =
    ListRow(Icons.Filled.AccountBalance, w.reference,
        listOfNotNull(formatDate(w.createdAt), if (w.payoutMethod == "OFFICE_CASH") cashPlace(w) else null).joinToString(" · "), onClick) {
        RowAmount(formatMoney(w.amount))
        StatusChip(withdrawalStatusLabel(w.status, w.infoRequested), toneFor(w.status))
    }

/** What one investment has earned for withdrawal, and what of it stays locked and until when. */
@Composable
private fun InvestmentEligibility(i: com.sealease.app.data.WithdrawalInvestment) = Column(
    Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(i.productTitle ?: i.productCode ?: "Plan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(end = 8.dp))
        StatusChip(holdingStatusLabel(i.status), toneFor(i.status))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Figure("Earned (withdrawable)", formatMoney(i.earned), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
        Figure("Locked", formatMoney(i.lockedPrincipal), Modifier.weight(1f))
    }
    val note = listOfNotNull(i.lockReason?.let { it.trimEnd('.') + "." }, i.nextUnlock?.let { "Next on ${formatDate(it)}." }, i.leaseEndsOn?.let { "Term ends ${formatDate(it)}." })
    if (note.isNotEmpty()) Hint(note.joinToString(" "))
}

/** The name the server gives Head Office's own cash procedure. */
private const val OFFICE = "Our office"

/** Where a cash withdrawal is paid, in a few words. */
internal fun cashPlace(w: Withdrawal): String =
    "Cash at " + (w.cashPoint?.name?.takeIf { it != OFFICE } ?: "our office")

/** Whether to go and collect the cash yet. The website's withdrawal page says the same. */
internal fun collectionNote(point: CashPoint): String = when {
    point.ready -> "Approved for collection. Bring photo ID; you sign a receipt for the cash."
    point.awaitingCash -> "Approved, but the branch is still arranging the cash. Please do not visit until this page says it is approved for collection."
    else -> "Not ready to collect yet. Please wait until this page says it is approved for collection."
}

private data class WithdrawalView(val withdrawal: Withdrawal, val timeline: List<com.sealease.app.data.WithdrawalEvent>)

@Composable
fun WithdrawalDetailScreen(api: SeaLeaseApi, id: String, snackbar: SnackbarHostState, openReceipt: () -> Unit) {
    val loader = rememberLoader("withdrawal-$id") {
        coroutineScope {
            val w = async { api.myWithdrawal(id) }
            val t = async { api.myWithdrawalTimeline(id) }
            WithdrawalView(w.await(), t.await())
        }
    }
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    LoadedList(loader, snackbar) { view ->
        val w = view.withdrawal
        item {
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    BigFigure("Amount", formatMoney(w.amount))
                    StatusChip(withdrawalStatusLabel(w.status, w.infoRequested), toneFor(w.status))
                }
                Field("Reference", w.reference)
                Field("From", w.balance?.let(::walletLabel))
                Field("Charges", w.fee?.let(::formatMoney))
                Field("Tax", w.tax?.let(::formatMoney))
                Field("You receive", w.net?.let(::formatMoney))
                Field("Paid to", listOfNotNull(w.bankName, w.bankAccountMasked).joinToString(" ").ifBlank {
                    if (w.payoutMethod == "OFFICE_CASH") cashPlace(w) else null
                })
                Field("Payment reference", w.payoutReference)
                Field("Requested", formatDateTime(w.createdAt))
            }
        }
        w.cashPoint?.let { point ->
            point.address?.let { address ->
                item {
                    SectionCard("Where to collect it") {
                        Text(if (point.name == OFFICE) "Our office" else point.name, fontWeight = FontWeight.SemiBold)
                        Text(address, style = MaterialTheme.typography.bodyMedium)
                        Field("Hours", point.hours.ifBlank { null })
                        Notice(if (point.ready) Tone.SUCCESS else Tone.WARNING, collectionNote(point))
                    }
                }
            }
        }
        listOfNotNull(w.holdReason, w.rejectionReason, w.failureReason).firstOrNull()?.let { reason ->
            item { SectionCard("Note from SeaLease") { Text(reason) } }
        }
        if (w.status == "ON_HOLD" && w.infoRequested) {
            item {
                SectionCard("SeaLease needs more information") {
                    var answer by rememberSaveable { mutableStateOf("") }
                    var error by remember { mutableStateOf<String?>(null) }
                    OutlinedTextField(
                        value = answer, onValueChange = { answer = it.take(1000); error = null },
                        label = { Text("Your answer") }, minLines = 3, isError = error != null,
                        supportingText = error?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (answer.isBlank()) error = "Write your answer"
                            else loader.act("Thanks. Your answer is with our finance team.", { api.respondWithdrawal(id, answer) },
                                onDone = { answer = "" }, onError = { e -> error = e.fieldErrors["message"] ?: e.message })
                        },
                        enabled = !loader.busy, modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (loader.busy) "Sending…" else "Send answer") }
                }
            }
        }
        if (w.status == "PAID") {
            item { OutlinedButton(onClick = openReceipt, modifier = Modifier.fillMaxWidth()) { Text("Receipt (PDF)") } }
        }
        if (view.timeline.isNotEmpty()) {
            item {
                SectionCard("Progress") {
                    view.timeline.forEach { e ->
                        Field(withdrawalStatusLabel(e.to), formatDateTime(e.at))
                    }
                }
            }
        }
        if (w.earlyExitId != null) {
            item { Hint("This withdrawal pays your early exit settlement. Your investment has ended, so it cannot be cancelled.") }
        }
        if (w.cancellable) {
            item {
                OutlinedButton(onClick = { confirmCancel = true }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel this withdrawal")
                }
            }
        }
    }
    if (confirmCancel) {
        ConfirmDialog(
            title = "Cancel the withdrawal?",
            text = "The amount goes back to your wallet. You can ask for a new withdrawal later.",
            confirm = "Cancel withdrawal",
            onDismiss = { confirmCancel = false },
            onConfirm = {
                confirmCancel = false
                loader.act("Withdrawal cancelled.", { api.cancelWithdrawal(id) })
            },
        )
    }
}
