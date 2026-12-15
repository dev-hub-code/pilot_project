package com.sealease.app.ui.investor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.dp
import com.sealease.app.data.CurrentUser
import com.sealease.app.data.Holding
import com.sealease.app.data.LeaseAgreement
import com.sealease.app.data.LeaseRent
import com.sealease.app.data.Order
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.compareTo
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.formatPercent
import com.sealease.app.ui.common.holdingStatusLabel
import com.sealease.app.ui.common.isPositive
import com.sealease.app.ui.common.termLabel
import kotlin.math.roundToInt
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Withdrawal
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.humanize
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.toneFor
import com.sealease.app.ui.common.withdrawalStatusLabel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class Home(
    val earnings: com.sealease.app.data.EarningsSummary,
    val portfolio: com.sealease.app.data.Portfolio,
    /** Orders still to pay; null when they could not be loaded (the rest of Home still shows). */
    val unpaid: List<Order>?,
    /** Identity verification status; null when it could not be loaded. */
    val kycStatus: String?,
)

/** Shortcuts from Home to the investor's money and to investing. */
class HomeActions(
    val withdrawals: () -> Unit,
    val invest: () -> Unit,
    val orders: () -> Unit,
    val order: (String) -> Unit,
    val agreement: (String) -> Unit,
    val account: () -> Unit,
    val earnings: () -> Unit,
    val referrals: () -> Unit,
)

@Composable
fun InvestorHomeScreen(api: SeaLeaseApi, user: CurrentUser, snackbar: SnackbarHostState, open: HomeActions) {
    val loader = rememberLoader("home") {
        coroutineScope {
            val earnings = async { api.earnings() }
            val portfolio = async { api.portfolio() }
            val orders = async { runCatching { api.orders().content.filter { it.payable } }.getOrNull() }
            val kyc = async { runCatching { api.profile().kycStatus }.getOrNull() }
            Home(earnings.await(), portfolio.await(), orders.await(), kyc.await())
        }
    }
    RefreshOnResume(loader)
    LoadedList(loader, snackbar) { home ->
        item {
            Text("Hello, ${user.firstName ?: user.displayName}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        if (!user.emailVerified || (home.kycStatus != null && home.kycStatus != "APPROVED")) {
            item {
                Notice(Tone.WARNING) {
                    Text(when {
                        !user.emailVerified -> "Confirm your email address to keep using SeaLease."
                        home.kycStatus == "PENDING" -> "Your identity verification is being reviewed. You can invest and withdraw once it is approved."
                        home.kycStatus == "REJECTED" -> "Your identity verification was not approved. Please upload your documents again."
                        else -> "Finish setting up your account to invest and withdraw."
                    })
                    if (home.kycStatus != "PENDING" || !user.emailVerified) TextButton(onClick = open.account) { Text("Continue account setup") }
                }
            }
        }
        item { AgreementPrompt(home.portfolio.holdings, open.agreement) }
        home.unpaid?.takeIf { it.isNotEmpty() }?.let { unpaid ->
            item {
                Notice(Tone.WARNING) {
                    Text(if (unpaid.size == 1) "1 order is waiting for payment." else "${unpaid.size} orders are waiting for payment.",
                        fontWeight = FontWeight.SemiBold)
                    val first = unpaid.first()
                    Text("${first.orderNumber} · ${formatMoney(first.total)} · pay by ${formatDateTime(first.expiresAt)}",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { if (unpaid.size == 1) open.order(first.id) else open.orders() }) {
                        Text(if (unpaid.size == 1) "Pay now" else "See your orders")
                    }
                }
            }
        }
        item {
            SectionCard("Wallet") {
                BigFigure("Available to withdraw", formatMoney(home.earnings.balances))
                Field("Withdrawal in progress", formatMoney(home.earnings.withdrawalInProgress))
                Field("Withdrawn so far", formatMoney(home.earnings.totalWithdrawn))
                OutlinedButton(onClick = open.withdrawals, modifier = Modifier.fillMaxWidth()) { Text("Your withdrawals") }
            }
        }
        item {
            SectionCard("Returns") {
                Field("Returns paid", formatMoney(home.earnings.rentPaid))
                if (home.earnings.capitalReturned.isNotEmpty()) Field("Capital returned", formatMoney(home.earnings.capitalReturned))
                if (home.earnings.referralEarned.isNotEmpty()) Field("Referral income", formatMoney(home.earnings.referralEarned))
                home.earnings.nextCreditAt?.let { Field("Next credit", formatDateTime(it)) }
                OutlinedButton(onClick = open.earnings, modifier = Modifier.fillMaxWidth()) { Text("Your earnings") }
            }
        }
        item {
            SectionCard("Investments") {
                BigFigure("Invested", formatMoney(home.portfolio.totalsByCurrency))
                Field("Active plans", home.portfolio.activeHoldings.toString())
                Button(onClick = open.invest, modifier = Modifier.fillMaxWidth()) { Text("Invest") }
                OutlinedButton(onClick = open.orders, modifier = Modifier.fillMaxWidth()) { Text("Your orders") }
            }
        }
        item {
            SectionCard("Invite investors", onClick = open.referrals) {
                Text("Share your referral link and earn a commission on what the people you invite invest.",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = open.referrals) { Text("Your referral link") }
            }
        }
    }
}

/** Asks the investor to accept the agreements of paid investments: their returns start only once accepted. */
@Composable
private fun AgreementPrompt(holdings: List<Holding>, open: (String) -> Unit) {
    val toAccept = holdings.filter { it.status == "AWAITING_ACCEPTANCE" }
    val first = toAccept.firstOrNull() ?: return
    Notice(Tone.WARNING) {
        Text(if (toAccept.size == 1) "An investment agreement is waiting for you." else "${toAccept.size} investment agreements are waiting for you.",
            fontWeight = FontWeight.SemiBold)
        Text("Your returns start once you accept the agreement.", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { open(first.id) }) { Text("Review and accept") }
    }
}

private data class PortfolioView(
    val portfolio: com.sealease.app.data.Portfolio,
    val earnings: com.sealease.app.data.EarningsSummary,
    val agreements: Map<String, LeaseAgreement>,
)

/** Filters as on the web's portfolio: null is "All". */
private val HOLDING_FILTERS = listOf(null to "All", "ACTIVE" to "Running", "AWAITING_ACCEPTANCE" to "Needs acceptance", "MATURED" to "Completed")

/** The investor's investments, their terms, returns so far and agreements. As the web's /portfolio. */
@Composable
fun PortfolioScreen(
    api: SeaLeaseApi,
    snackbar: SnackbarHostState,
    invest: () -> Unit,
    orders: () -> Unit,
    openAgreement: (String) -> Unit,
    openAgreementPdf: (String) -> Unit,
) {
    val loader = rememberLoader("portfolio") {
        coroutineScope {
            val portfolio = async { api.portfolio() }
            val earnings = async { api.earnings() }
            val agreements = async { api.agreements() }
            PortfolioView(portfolio.await(), earnings.await(), agreements.await().associateBy { it.holdingId })
        }
    }
    RefreshOnResume(loader)
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    LoadedList(loader, snackbar) { view ->
        val holdings = view.portfolio.holdings
        val leases = view.earnings.leases.associateBy { it.holdingId }
        item {
            SectionCard {
                BigFigure("Total invested", formatMoney(view.portfolio.totalsByCurrency))
                Field("Active plans", view.portfolio.activeHoldings.toString())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = invest, modifier = Modifier.weight(1f)) { Text("Invest more") }
                    OutlinedButton(onClick = orders, modifier = Modifier.weight(1f)) { Text("Orders") }
                }
            }
        }
        item { AgreementPrompt(holdings, openAgreement) }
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
                HoldingCard(h, leases[h.id], view.agreements[h.id], openAgreement = { openAgreement(h.id) }, openPdf = { openAgreementPdf(h.id) })
            }
        }
        item {
            Hint("Once your payment is confirmed, your investment agreement is issued. When you accept the agreement, the term starts at the next full hour and returns are credited to your wallet from then on.")
        }
    }
}

@Composable
private fun HoldingCard(h: Holding, lease: LeaseRent?, agreement: LeaseAgreement?, openAgreement: () -> Unit, openPdf: () -> Unit) {
    val awaiting = h.status == "AWAITING_ACCEPTANCE"
    SectionCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(h.productTitle ?: h.productCode ?: "Plan", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            StatusChip(holdingStatusLabel(h.status), toneFor(h.status))
        }
        BigFigure("Invested", formatMoney(h.amount))
        Hint("${formatPercent(h.monthlyRentPercent * 12)} a year · ${termLabel(h.tenureMonths)}")
        Field("Paid monthly", formatMoney(h.monthlyPayout ?: h.monthlyRent))
        if (h.monthlyCapitalReturn?.isPositive == true) {
            Hint("${formatMoney(h.monthlyRent)} returns + ${formatMoney(h.monthlyCapitalReturn)} capital")
        }
        Field("Term", if (h.leaseStartsOn != null && h.leaseEndsOn != null) "${formatDate(h.leaseStartsOn)} – ${formatDate(h.leaseEndsOn)}"
            else "Starts when you accept the agreement")
        if (lease != null) {
            val percent = leasePercent(lease)
            Field("Term elapsed", "${percent.roundToInt()}%")
            LinearProgressIndicator(progress = { (percent / 100).toFloat() }, modifier = Modifier.fillMaxWidth())
            Hint("${formatMoney(lease.rentCredited)} of ${formatMoney(lease.totalRent)}")
        } else if (awaiting) {
            Hint("Accept your investment agreement to start the term. Returns begin at the next full hour after you accept.")
        }
        if (awaiting) {
            Button(onClick = openAgreement, modifier = Modifier.fillMaxWidth()) { Text("Accept agreement") }
        } else if (agreement != null) {
            OutlinedButton(onClick = openPdf, modifier = Modifier.fillMaxWidth()) { Text("Agreement ${agreement.agreementNumber}") }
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
            SectionCard {
                BigFigure("Available to withdraw", formatMoney(o.available))
                Field("Pending withdrawal", formatMoney(o.pending))
                Field("Total withdrawn", formatMoney(o.withdrawn))
                Field("Minimum withdrawal", formatMoney(o.minimum))
                HorizontalDivider()
                o.wallets.filter { it.available.isPositive || it.openWithdrawalId != null }.ifEmpty { o.wallets.take(1) }.forEach { w ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(walletLabel(w.balance), style = MaterialTheme.typography.bodyMedium)
                            if (w.openWithdrawalId != null) {
                                TextButton(onClick = { go.open(w.openWithdrawalId) }) { Text("${w.openWithdrawalReference} in progress") }
                            } else Hint("Ready to withdraw")
                        }
                        Text(formatMoney(w.available), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (o.canRequest && kycApproved && requestable) {
                    Button(onClick = go.request, modifier = Modifier.fillMaxWidth()) { Text("Withdraw funds") }
                } else if (o.canRequest && kycApproved) {
                    Hint("A wallet needs at least ${formatMoney(o.minimum)} and no withdrawal already in progress.")
                } else if (!o.canRequest) {
                    Hint("Your returns and referral earnings are paid out when our team makes a withdrawal.")
                }
                if (o.canRequest && o.bankAccounts.isEmpty() && o.payoutMethod != "OFFICE_CASH") {
                    Notice(Tone.WARNING) {
                        Text("You need a verified bank account to withdraw.")
                        TextButton(onClick = go.bankAccounts) { Text("Add one") }
                    }
                }
            }
        }
        item {
            SectionCard("Your investments") {
                Field("Total investment", formatMoney(o.totalInvestment))
                Field("Total earned", formatMoney(o.totalEarned))
                Field("Locked investment", formatMoney(o.locked))
                Field("Active plans", o.activePlans.toString())
            }
        }
        if (o.investments.isNotEmpty()) {
            item { Text("Withdrawal eligibility by investment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(o.investments, key = { "inv-" + it.holdingId }) { i ->
                SectionCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(i.productTitle ?: i.productCode ?: "Plan", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        StatusChip(holdingStatusLabel(i.status), toneFor(i.status))
                    }
                    Field("Earned (withdrawable)", formatMoney(i.earned))
                    Field("Locked", formatMoney(i.lockedPrincipal))
                    Hint(listOfNotNull(i.lockReason, i.nextUnlock?.let { "Next on ${formatDate(it)}." },
                        i.leaseEndsOn?.let { "Term ends ${formatDate(it)}." }).joinToString(" "))
                }
            }
        }
        item { Text("Withdrawal history", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        if (view.history.content.isEmpty()) {
            item { EmptyNote(if (o.canRequest) "No withdrawals yet. Withdrawals you request appear here." else "No withdrawals yet. Your earnings are paid out when our team next makes a withdrawal.") }
        }
        items(view.history.content, key = { it.id }) { WithdrawalRow(it, investor = true) { go.open(it.id) } }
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
    SectionCard("How you are paid") {
        if (!mode.changeable) {
            Hint("Your returns and referral earnings are always paid by bank transfer.")
            return@SectionCard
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
            Hint("Cash is collected at ${it.officeAddress} (${it.officeHours}). Bring photo ID; you sign a receipt for the cash.")
        }
    }
}

@Composable
fun WithdrawalRow(w: Withdrawal, investor: Boolean, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(formatMoney(w.amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            StatusChip(withdrawalStatusLabel(w.status, investor, w.infoRequested), toneFor(w.status))
        }
        if (!investor && w.investorName != null) Text("${w.investorName}${w.investorCode?.let { " · $it" }.orEmpty()}")
        Text("${w.reference} · ${formatDate(w.createdAt)}", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
                    StatusChip(withdrawalStatusLabel(w.status, investor = true, w.infoRequested), toneFor(w.status))
                }
                Field("Reference", w.reference)
                Field("From", w.balance?.let(::walletLabel))
                Field("Charges", w.fee?.let(::formatMoney))
                Field("Tax", w.tax?.let(::formatMoney))
                Field("You receive", w.net?.let(::formatMoney))
                Field("Paid to", listOfNotNull(w.bankName, w.bankAccountMasked).joinToString(" ").ifBlank {
                    if (w.payoutMethod == "OFFICE_CASH") "Cash at the office" else null
                })
                Field("Payment reference", w.payoutReference)
                Field("Requested", formatDateTime(w.createdAt))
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
                        Field(withdrawalStatusLabel(e.to, investor = true), formatDateTime(e.at))
                    }
                }
            }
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
