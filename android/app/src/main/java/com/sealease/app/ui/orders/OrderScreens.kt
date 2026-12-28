package com.sealease.app.ui.orders

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.CompanyBankAccount
import com.sealease.app.data.Invoice
import com.sealease.app.data.Money
import com.sealease.app.data.Order
import com.sealease.app.data.Payment
import com.sealease.app.data.PaymentMethod
import com.sealease.app.data.PaymentMethods
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.SubmitDepositRequest
import com.sealease.app.payments.CheckoutOutcome
import com.sealease.app.payments.GatewayCheckout
import com.sealease.app.ui.account.OnboardingButton
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.CopyField
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.FormField
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Loader
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Step
import com.sealease.app.ui.common.Steps
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.compareTo
import com.sealease.app.ui.common.depositModeHint
import com.sealease.app.ui.common.depositModeLabel
import com.sealease.app.ui.common.depositReferenceLabel
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.humanize
import com.sealease.app.ui.common.isPositive
import com.sealease.app.ui.common.minus
import com.sealease.app.ui.common.orderStatusLabel
import com.sealease.app.ui.common.paymentMethodLabel
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.sum
import com.sealease.app.ui.common.times
import com.sealease.app.ui.common.toneFor
import com.sealease.app.ui.investor.EmptyCard
import com.sealease.app.ui.investor.HeaderButton
import com.sealease.app.ui.investor.ListRow
import com.sealease.app.ui.investor.OverviewHeader
import com.sealease.app.ui.investor.RowAmount
import com.sealease.app.ui.investor.RowsCard
import com.sealease.app.ui.investor.SectionTitle
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private fun planNames(order: Order) = order.items.map { it.productTitle }.distinct().joinToString(", ")

private fun unitsLabel(order: Order): String? {
    val total = order.items.sumOf { it.units ?: 0 }
    return if (total > 0) "$total ${if (total == 1) "unit" else "units"}" else null
}

/** Every checkout, its payment status and invoice; orders waiting for payment first. As the web's /orders. */
@Composable
fun OrdersScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, open: (String) -> Unit, invest: () -> Unit) {
    val loader = rememberLoader("orders") { api.orders() }
    var cancelling by remember { mutableStateOf<Order?>(null) }
    // Back from paying or from another screen: show where the orders are now.
    RefreshOnResume(loader)
    LoadedList(loader, snackbar) { page ->
        val pending = page.content.filter { it.payable }
        items(pending, key = { it.id }) { o ->
            OverviewHeader(Icons.Filled.Schedule, "Waiting for payment", formatMoney(o.total),
                listOfNotNull(planNames(o), unitsLabel(o)).joinToString(" · ")) {
                Text("Pay by ${formatDateTime(o.expiresAt)} · ${o.orderNumber}", style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeaderButton("Pay now", main = true, Modifier.weight(1f)) { open(o.id) }
                    HeaderButton("Cancel", main = false, Modifier.weight(1f)) { if (!loader.busy) cancelling = o }
                }
            }
        }
        if (page.content.isEmpty()) {
            item {
                EmptyCard(Icons.AutoMirrored.Filled.ReceiptLong, "No orders yet", "Orders appear here once you invest in a plan.") {
                    OnboardingButton("See the plans", onClick = invest)
                }
            }
        }
        val others = page.content.filterNot { it.payable }
        if (others.isNotEmpty()) {
            item { SectionTitle(if (pending.isEmpty()) "Your orders" else "Other orders") }
            item {
                RowsCard(others) { o ->
                    ListRow(Icons.AutoMirrored.Filled.ReceiptLong, planNames(o),
                        listOfNotNull(formatDate(o.createdAt), unitsLabel(o)).joinToString(" · ") + "\n" + o.orderNumber, onClick = { open(o.id) }) {
                        RowAmount(formatMoney(o.total))
                        StatusChip(orderStatusLabel(o.status), toneFor(o.status))
                    }
                }
            }
        }
        if (page.totalPages > 1) item { Hint("Showing your latest ${page.content.size} of ${page.totalElements} orders.") }
    }
    cancelling?.let { o ->
        ConfirmDialog(
            title = "Cancel ${o.orderNumber}?",
            text = "If you have already paid for it, the money is refunded to you once it arrives.",
            confirm = "Cancel order",
            onDismiss = { cancelling = null },
            onConfirm = { cancelling = null; loader.act("Order cancelled.", { api.cancelOrder(o.id) }) },
        )
    }
}

private data class OrderView(val order: Order, val payments: List<Payment>, val methods: PaymentMethods, val every: String)

/**
 * One order: what it buys, where it is, and how to pay it, as the web's /orders/[id]. Online investors pay through the
 * gateway's checkout, by bank transfer, or from their balance; network investors by bank or in cash at the office.
 */
@Composable
fun OrderScreen(api: SeaLeaseApi, id: String, snackbar: SnackbarHostState, openInvoice: () -> Unit, openPortfolio: () -> Unit) {
    val loader = rememberLoader("order-$id") {
        coroutineScope {
            val order = async { api.order(id) }
            val payments = async { api.orderPayments(id) }
            val methods = async { api.paymentMethods() }
            val credit = async { api.rentCredit() }
            OrderView(order.await(), payments.await(), methods.await(), credit.await()?.label ?: "regularly")
        }
    }
    RefreshOnResume(loader)
    // One idempotency key per way of paying, kept until that payment has started: a retry reuses it.
    val keys = remember { mutableStateMapOf<String, String>() }
    fun key(method: String) = keys.getOrPut(method) { UUID.randomUUID().toString() }
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    var checkoutError by remember { mutableStateOf<String?>(null) }

    // The gateway's checkout reports to the activity; a paid result goes to the backend to be checked.
    LaunchedEffect(Unit) {
        GatewayCheckout.results.collect { outcome ->
            when (outcome) {
                is CheckoutOutcome.Paid -> {
                    checkoutError = null
                    loader.act(
                        "Payment received. Your investment is confirmed.",
                        { api.verifyCheckout(outcome.paymentId, outcome.result) },
                        onError = { e ->
                            checkoutError = "${e.message} If money left your account, your order is confirmed automatically within a few minutes."
                            loader.refresh()
                        },
                    )
                }
                is CheckoutOutcome.Failed -> checkoutError = outcome.message
            }
        }
    }

    LoadedList(loader, snackbar) { view ->
        val order = view.order
        val payments = view.payments
        val pending = payments.firstOrNull { it.status == "PENDING" }
        val awaitingVerification = pending?.deposit != null || pending?.receiptNumber != null
        val rejected = payments.firstOrNull { it.method == PaymentMethod.BANK_TRANSFER && it.status == "FAILED" && it.deposit != null }
        val paid = payments.firstOrNull { it.status == "SUCCEEDED" }

        item {
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(order.orderNumber, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold)
                    StatusChip(orderStatusLabel(order.status), toneFor(order.status))
                }
                Hint("Placed ${formatDateTime(order.createdAt)}")
                BigFigure(if (paid != null) "Paid" else "Total", formatMoney(paid?.amount ?: pending?.amount ?: order.total))
                if (order.payable) {
                    Notice(Tone.WARNING, when {
                        awaitingVerification -> "Reserved until ${formatDateTime(order.expiresAt)}"
                        pending?.officeCash != null -> "Pay at ${pending.officeCash.branch ?: "our office"} by ${formatDateTime(order.expiresAt)}"
                        else -> "Pay by ${formatDateTime(order.expiresAt)}"
                    })
                }
                if (order.payable || order.status == "CONFIRMED") {
                    HorizontalDivider()
                    Steps(listOf(
                        Step("Order placed", done = true),
                        Step(if (awaitingVerification) "Payment being verified" else "Payment", done = order.status == "CONFIRMED", current = order.payable),
                        Step("Investment confirmed", done = order.status == "CONFIRMED"),
                        Step("Agreement accepted", done = false, current = order.status == "CONFIRMED"),
                    ))
                }
                if (order.status == "CONFIRMED") {
                    OutlinedButton(onClick = openInvoice, modifier = Modifier.fillMaxWidth()) { Text("View invoice") }
                }
            }
        }

        if (order.status == "CONFIRMED") {
            item {
                Notice(Tone.SUCCESS) {
                    Text("Your investment is confirmed (${formatDateTime(order.confirmedAt)}). Each term starts, and earns returns, once you accept its agreement in your portfolio.")
                    TextButton(onClick = openPortfolio) { Text("Go to portfolio") }
                }
            }
        }
        if (order.closed) item { Notice(Tone.WARNING, "${order.closeReason ?: orderStatusLabel(order.status)}. It can no longer be paid.") }
        if (order.payable && awaitingVerification && pending?.deposit != null) {
            val d = pending.deposit!!
            item {
                Notice(Tone.NEUTRAL, "We received your payment details (${depositModeLabel(d.mode)}, ${depositReferenceLabel(d.mode)}: ${d.reference}). " +
                    "Your order is confirmed once our finance team has verified the payment. Please pay by ${formatDateTime(order.expiresAt)}.")
            }
        }
        if (order.payable && pending == null && rejected != null) {
            item { Notice(Tone.WARNING, "We could not verify your payment ${rejected.deposit?.reference}: ${rejected.failureReason}. Please pay again below.") }
        }
        payments.filter { it.status == "REFUND_REQUIRED" || it.status == "REFUNDED" }.forEach { p ->
            item(key = "refund-${p.id}") {
                Notice(Tone.WARNING, "${formatMoney(p.amount)} paid by ${paymentMethodLabel(p.method).lowercase()} could not be applied to this order" +
                    if (p.status == "REFUNDED") " and was refunded on ${formatDateTime(p.refundedAt)}." else "; it will be refunded to you.")
            }
        }

        if (order.payable) {
            item {
                PaySection(
                    api, loader, view, pending, awaitingVerification, checkoutError,
                    key = ::key, started = { method -> keys.remove(method) },
                    cancel = { confirmCancel = true },
                )
            }
        }

        item { InvestmentSummary(order, view.every) }

        if (payments.isNotEmpty()) {
            item { Text("Payment history", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(payments, key = { it.id }) { p ->
                SectionCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(paymentMethodLabel(p.method), fontWeight = FontWeight.Medium)
                        StatusChip(humanize(p.status), toneFor(p.status))
                    }
                    p.receiptNumber?.let { Hint("Receipt · $it") }
                    p.deposit?.let { Hint("${depositModeLabel(it.mode)} · ${it.reference}") }
                    p.failureReason?.let { Hint(it) }
                    Field("Amount", formatMoney(p.amount))
                    Field("Started", formatDateTime(p.createdAt))
                    Field("Reference", p.providerReference)
                }
            }
        }
    }

    if (confirmCancel) {
        val view = (loader.state as? com.sealease.app.ui.common.Load.Ready)?.value
        val verifying = view?.payments?.any { it.status == "PENDING" && (it.deposit != null || it.receiptNumber != null) } == true
        ConfirmDialog(
            title = "Cancel ${view?.order?.orderNumber ?: "this order"}?",
            text = if (verifying) "Money you already paid is refunded once it arrives." else "Money that still arrives for it is refunded.",
            confirm = "Cancel order",
            onDismiss = { confirmCancel = false },
            onConfirm = { confirmCancel = false; loader.act("Order cancelled.", { api.cancelOrder(id) }) },
        )
    }
}

/** What the order buys and what it pays. */
@Composable
private fun InvestmentSummary(order: Order, every: String) {
    val monthly = sum(order.items.map { it.monthlyPayout }, order.total.currency)
    val overTerm = sum(order.items.map { it.monthlyPayout * it.tenureMonths }, order.total.currency)
    SectionCard("Your investment") {
        order.items.forEach { item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.productTitle, fontWeight = FontWeight.SemiBold)
                    Hint(listOfNotNull(
                        if (item.units != null && item.unitPrice != null) "${item.units} units × ${formatMoney(item.unitPrice)}" else null,
                        "${item.tenureMonths} months",
                    ).joinToString(" · "))
                }
                Text(formatMoney(item.amount), fontWeight = FontWeight.SemiBold)
            }
        }
        HorizontalDivider()
        Field("You invest", formatMoney(order.total))
        Field("You receive monthly", formatMoney(monthly))
        Field("Paid to you over the term", formatMoney(overTerm))
        Hint("Fixed for the whole term and credited to your wallet $every, under an agreement in your name.")
    }
}

/** The ways to pay an order still awaiting payment, and cancelling it. Mirrors the web order page's "Pay" card. */
@Composable
private fun PaySection(
    api: SeaLeaseApi,
    loader: Loader<OrderView>,
    view: OrderView,
    pending: Payment?,
    awaitingVerification: Boolean,
    checkoutError: String?,
    key: (String) -> String,
    started: (String) -> Unit,
    cancel: () -> Unit,
) {
    val order = view.order
    val methods = view.methods.methods
    // Online investors can pay from a balance; network investors pay by bank or at the office.
    val online = PaymentMethod.WALLET in methods
    val gateway = PaymentMethod.GATEWAY in methods
    val companyTransfer = PaymentMethod.BANK_TRANSFER in methods
    val limit = view.methods.checkoutLimit
    val overLimit = limit != null && order.total > limit
    val available = view.methods.availableBalance
    val balancePayable = online && available != null && !awaitingVerification
    val balanceCovers = available != null && available >= order.total
    fun start(method: String) = loader.act(null, { api.startPayment(order.id, method, key(method)) }, onDone = { started(method) })

    SectionCard("Pay") {
        if (online) {
            when {
                awaitingVerification -> Hint("We are checking the payment you told us about.")
                pending == null -> Hint("Choose how you would like to pay.")
            }
            if (balancePayable && available != null && balanceCovers) BalancePayment(api, loader, order, available, key(PaymentMethod.WALLET))
            pending?.takeIf { it.bankTransfer != null }?.let { DepositForm(api, loader, it) }
            pending?.checkout?.let { checkout ->
                val activity = LocalActivity.current
                checkoutError?.let { Notice(Tone.DANGER, it) }
                Button(
                    onClick = { activity?.let { GatewayCheckout.open(it, pending.id, checkout) } },
                    enabled = !loader.busy && activity != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Pay ${formatMoney(Money(java.math.BigDecimal.valueOf(checkout.amountPaise, 2).toPlainString(), checkout.currency))} online") }
                Hint("UPI, net banking or card, through Razorpay. UPI usually allows up to ₹1 lakh per payment; for more, use net banking or a bank transfer.")
            }
            pending?.virtualAccount?.let { va ->
                Text("Pay by bank transfer", fontWeight = FontWeight.SemiBold)
                Hint("This account is for this order only. Pay by NEFT, RTGS, IMPS or UPI from your own bank.")
                BigFigure("Amount, exactly", formatMoney(va.amount))
                CopyField("Account number", va.accountNumber)
                CopyField("IFSC", va.ifsc)
                CopyField("Account name", va.accountName, mono = false)
                Field("Bank", va.bankName)
                CopyField("Or UPI ID", va.upiId)
                Field("Pay by", formatDateTime(va.payBy))
                Hint("Your order is confirmed automatically when the money arrives: within minutes by IMPS or UPI, the same day by NEFT or RTGS. Pull down to refresh. A different amount is refunded to you.")
            }
            if (overLimit && limit != null) {
                Notice(Tone.NEUTRAL, "Online payment is limited to ${formatMoney(limit)} per payment. " + when {
                    companyTransfer -> "Please pay this order by bank transfer."
                    balancePayable && balanceCovers -> "Please pay this order from your available balance above."
                    else -> "Please cancel this order and place orders of up to ${formatMoney(limit)} each."
                })
            }
            val showGateway = gateway && !overLimit && pending?.method != PaymentMethod.GATEWAY
            val showTransfer = companyTransfer && pending?.method != PaymentMethod.BANK_TRANSFER
            if (!awaitingVerification && (showGateway || showTransfer)) {
                if (pending != null) Text("Or pay another way", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (showGateway) PayOption("Pay online", "Instant", "UPI, net banking or card. Confirmed as soon as you pay.", loader.busy) { start(PaymentMethod.GATEWAY) }
                if (showTransfer) PayOption("Bank transfer to SeaLease", null, "NEFT, RTGS or IMPS from your bank. Confirmed once our team verifies it.", loader.busy) { start(PaymentMethod.BANK_TRANSFER) }
            }
            if (balancePayable && available != null && !balanceCovers && available.isPositive) {
                Hint("Your available balance (${formatMoney(available)}) does not cover this order, so it cannot be paid from your balance.")
            }
        } else {
            pending?.takeIf { it.bankTransfer != null }?.let { DepositForm(api, loader, it) }
            pending?.officeCash?.let { cash ->
                Text("Pay in cash", fontWeight = FontWeight.SemiBold)
                BigFigure("Amount", formatMoney(cash.amount))
                CopyField("Quote this reference", cash.reference)
                Text(cash.branch ?: "Office", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(cash.address, style = MaterialTheme.typography.bodyMedium)
                if (cash.branch == null) Field("Hours", cash.hours)
                Field("Pay by", formatDateTime(cash.payBy))
                when (cashStage(pending)) {
                    CashStage.RECEIVED_AT_BRANCH -> Notice(Tone.SUCCESS, "${pending.cashBranch} received your cash on ${formatDateTime(pending.receiptSubmittedAt)}. " +
                        "Receipt ${pending.receiptNumber}. Your order is confirmed once Head Office checks it.")
                    CashStage.BRING_TO_BRANCH -> Hint("Bring exactly this amount in cash and quote the reference. Your branch gives you a receipt, and your order is confirmed once Head Office checks it.")
                    CashStage.OFFICE -> {
                        Hint("Bring the amount in cash and quote the reference. You get a receipt: enter its number below, and your order is confirmed once our finance team records it.")
                        ReceiptForm(api, loader, pending)
                    }
                }
            }
            // Once cash at the office is chosen it stays the way to pay (or the order is cancelled).
            if (pending == null) {
                Button(onClick = { start(PaymentMethod.BANK_TRANSFER) }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Pay now") }
            }
            if (PaymentMethod.OFFICE_CASH in methods && pending?.method != PaymentMethod.OFFICE_CASH) {
                OutlinedButton(onClick = { start(PaymentMethod.OFFICE_CASH) }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Pay in cash") }
            }
        }
        HorizontalDivider()
        TextButton(onClick = cancel, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Cancel order") }
    }
}

@Composable
private fun PayOption(title: String, badge: String?, hint: String, busy: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                badge?.let { StatusChip(it, Tone.SUCCESS) }
            }
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Online investors: pay from the available balance, confirmed with the password. The backend checks the balance. */
@Composable
private fun BalancePayment(api: SeaLeaseApi, loader: Loader<OrderView>, order: Order, available: Money, idempotencyKey: String) {
    val password = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    Notice(Tone.SUCCESS) {
        Text("Pay from your available balance", fontWeight = FontWeight.SemiBold)
        Text("${formatMoney(available)} available · ${formatMoney(available - order.total)} left after this order. Confirmed at once; your returns are spent first, then your referral commission.",
            style = MaterialTheme.typography.bodySmall)
    }
    // Cleared as the investor types again.
    LaunchedEffect(password.text) { error = null }
    OutlinedSecureTextField(
        state = password,
        label = { Text("Confirm with your password") },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { if (password.text.isEmpty()) error = "Enter your password to confirm" else confirm = true },
        enabled = !loader.busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Pay ${formatMoney(order.total)} from balance") }
    if (confirm) {
        ConfirmDialog(
            title = "Pay from your balance?",
            text = "Pay ${formatMoney(order.total)} for ${order.orderNumber} from your available balance?",
            confirm = "Pay",
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                loader.act(
                    "Paid from your balance. Your investment is confirmed.",
                    { api.payFromBalance(order.id, password.text.toString(), idempotencyKey) },
                    onDone = { password.clearText() },
                    onError = { e -> error = e.fieldErrors["password"] ?: e.message },
                )
            },
        )
    }
}

/** Cash deposits at the bank are no longer accepted; their label stays for earlier payments. */
private val DEPOSIT_MODES = listOf("ONLINE", "CHEQUE")
private val REFERENCE = Regex("^[A-Za-z0-9/ -]{3,100}$")

/**
 * Bank payment: the investor pays into one of the company's accounts, then says which, how they paid, and the
 * transaction ID or cheque number. They may correct it until finance has verified the money.
 */
@Composable
private fun DepositForm(api: SeaLeaseApi, loader: Loader<OrderView>, payment: Payment) {
    val instructions = payment.bankTransfer ?: return
    val submitted = payment.deposit
    if (instructions.accounts.isEmpty()) {
        Hint("Bank payment is not available right now. Please contact support.")
        return
    }
    var account by rememberSaveable(payment.id) {
        mutableStateOf(submitted?.companyBankAccountId ?: instructions.accounts.singleOrNull()?.id)
    }
    var mode by rememberSaveable(payment.id) { mutableStateOf(submitted?.mode?.takeIf { it in DEPOSIT_MODES } ?: "ONLINE") }
    var reference by rememberSaveable(payment.id) { mutableStateOf(submitted?.reference.orEmpty()) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    Text("Pay exactly ${formatMoney(instructions.amount)} into one of our accounts, quoting the reference", style = MaterialTheme.typography.bodyMedium)
    CopyField("Payment reference", instructions.reference)

    Text("1. Account you paid into", fontWeight = FontWeight.Medium)
    instructions.accounts.forEach { a -> BankAccountOption(a, selected = a.id == account) { account = a.id } }
    errors["companyBankAccountId"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

    Text("2. How you paid", fontWeight = FontWeight.Medium)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        DEPOSIT_MODES.forEachIndexed { i, m ->
            SegmentedButton(selected = mode == m, onClick = { mode = m }, shape = SegmentedButtonDefaults.itemShape(i, DEPOSIT_MODES.size)) {
                Text(depositModeLabel(m))
            }
        }
    }
    Hint(depositModeHint(mode))

    FormField(reference, { reference = it.take(100); errors = errors - "reference" }, "3. ${depositReferenceLabel(mode)}", error = errors["reference"])
    Button(
        onClick = {
            val problems = buildMap {
                if (account == null) put("companyBankAccountId", "Choose the account you paid into")
                if (!REFERENCE.matches(reference.trim())) put("reference",
                    if (reference.trim().length < 3) "Enter the transaction ID or cheque number" else "Use letters, digits, spaces, dashes or slashes only")
            }
            errors = problems
            if (problems.isEmpty()) {
                loader.act(
                    "Thank you. We will confirm your order once the payment is verified.",
                    { api.submitDeposit(payment.id, SubmitDepositRequest(account!!, mode, reference.trim())) },
                    onError = { e -> errors = e.fieldErrors.ifEmpty { mapOf("reference" to e.message.orEmpty()) } },
                )
            }
        },
        enabled = !loader.busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (submitted != null) "Update payment details" else "I have paid — submit details") }
}

@Composable
private fun BankAccountOption(a: CompanyBankAccount, selected: Boolean, onSelect: () -> Unit) {
    SectionCard(modifier = Modifier.selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Text(a.bankName + (a.branch?.let { " · $it" } ?: ""), fontWeight = FontWeight.SemiBold)
        }
        CopyField("Account name", a.accountName, mono = false)
        CopyField("Account no.", a.accountNumber)
        CopyField("IFSC", a.ifscCode)
        CopyField("UPI ID", a.upiId)
    }
}

/** Who records an investor's cash: their branch does it itself, the office's receipt number is entered by the investor. */
internal enum class CashStage { BRING_TO_BRANCH, RECEIVED_AT_BRANCH, OFFICE }

internal fun cashStage(payment: Payment): CashStage = when {
    payment.cashBranch != null -> CashStage.RECEIVED_AT_BRANCH
    // Someone who gave the office's receipt number before their branch took over has paid already: never ask for the cash again.
    payment.officeCash?.branch != null && payment.receiptNumber == null -> CashStage.BRING_TO_BRANCH
    else -> CashStage.OFFICE
}

/** Cash at the office: the receipt number the office handed the investor, for finance to confirm. */
@Composable
private fun ReceiptForm(api: SeaLeaseApi, loader: Loader<OrderView>, payment: Payment) {
    var receipt by rememberSaveable(payment.id) { mutableStateOf(payment.receiptNumber.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    FormField(receipt, { receipt = it.take(100); error = null }, "Receipt number", error = error)
    Button(
        onClick = {
            if (!REFERENCE.matches(receipt.trim())) {
                error = if (receipt.trim().length < 3) "Enter the receipt number" else "Use letters, digits, spaces, dashes or slashes only"
            } else {
                loader.act(
                    "Thank you. We will confirm your order once our finance team records the cash.",
                    { api.submitReceipt(payment.id, receipt) },
                    onError = { e -> error = e.fieldErrors["receiptNumber"] ?: e.message },
                )
            }
        },
        enabled = !loader.busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (payment.receiptNumber != null) "Update receipt number" else "I have paid — submit receipt number") }
}

/** The invoice of a confirmed order, with its PDF. As the web's /orders/[id]/invoice. */
@Composable
fun InvoiceScreen(api: SeaLeaseApi, orderId: String, snackbar: SnackbarHostState, openPdf: () -> Unit) {
    val loader = rememberLoader("invoice-$orderId") { api.invoice(orderId) }
    LoadedList(loader, snackbar) { invoice: Invoice ->
        item { OutlinedButton(onClick = openPdf, modifier = Modifier.fillMaxWidth()) { Text("Open PDF") } }
        item {
            SectionCard {
                Text("Invoice", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(invoice.invoiceNumber, fontFamily = FontFamily.Monospace)
                HorizontalDivider()
                Text(invoice.issuer.name, fontWeight = FontWeight.SemiBold)
                invoice.issuer.address?.let { Hint(it) }
                invoice.issuer.taxId?.let { Hint("Tax ID $it") }
                HorizontalDivider()
                Text("Billed to", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(invoice.buyer.name, fontWeight = FontWeight.Medium)
                invoice.buyer.address?.let { Hint(it) }
                invoice.buyer.email?.let { Hint(it) }
                Field("Issued", formatDate(invoice.issuedAt))
                Field("Order", invoice.orderNumber)
                HorizontalDivider()
                invoice.lines.forEach { line ->
                    Row(Modifier.fillMaxWidth()) {
                        Text("${line.lineNumber}. ${line.description}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(formatMoney(line.amount), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (invoice.demonstration) "Total" else "Total paid", fontWeight = FontWeight.Medium)
                    Text(formatMoney(invoice.total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                invoice.notes?.let { Hint(it) }
            }
        }
    }
}
