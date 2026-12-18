package com.sealease.app.ui.invest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import com.sealease.app.data.Money
import com.sealease.app.data.PaymentMethod
import com.sealease.app.data.PaymentMethods
import com.sealease.app.data.Plan
import com.sealease.app.data.PlanDetail
import com.sealease.app.data.PlanQuote
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.compareTo
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.minimumAmount
import com.sealease.app.ui.common.planReturns
import com.sealease.app.ui.common.planRate
import com.sealease.app.ui.common.planStatusLabel
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.yearsLabel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.UUID

/** The plan's terms and risk disclosure, on the website. */
const val TERMS_URL = "https://www.sealease.in/terms"

private const val QUOTE_DEBOUNCE_MS = 350L

/** The plans for the investor's type, shortest tenure first; closed ones on their own tab. As the web's /invest. */
@Composable
fun PlansScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, open: (String) -> Unit) {
    var closed by rememberSaveable { mutableStateOf(false) }
    val loader = rememberLoader(if (closed) "plans-closed" else "plans-open") { api.plans(if (closed) "CLOSED" else "OPEN") }
    LoadedList(loader, snackbar) { page ->
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to "Open for investment", true to "Closed").forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = closed == value, onClick = { closed = value },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                    ) { Text(label) }
                }
            }
        }
        if (!closed && page.content.isNotEmpty()) item { PlanFacts(page.content) }
        if (page.content.isEmpty()) item { EmptyNote("No plans here right now. New plans are added regularly.") }
        val top = if (closed) null else highestReturnCode(page.content)
        items(page.content, key = { it.id }) { plan -> PlanCard(plan, highlight = plan.code == top) { open(plan.id) } }
        if (!closed && page.content.isNotEmpty()) {
            item {
                SectionCard("How investing works") {
                    Text("1. Choose your units", fontWeight = FontWeight.SemiBold)
                    Hint("Open a plan and enter how many units to buy to see your exact returns.")
                    Text("2. Pay for your order", fontWeight = FontWeight.SemiBold)
                    Hint("Pay online, by bank, in cash at our office, or from your balance when reinvesting.")
                    Text("3. Accept and earn", fontWeight = FontWeight.SemiBold)
                    Hint("Accept your investment agreement and returns start at the next full hour.")
                }
            }
        }
    }
}

/** The quick facts above the list: the best return, the tenures and the smallest start. */
@Composable
private fun PlanFacts(plans: List<Plan>) {
    val tenures = plans.map { it.tenureYears }
    val cheapest = plans.minBy { minimumAmount(it.unitPrice, it.minUnits).amount.toBigDecimal() }
    SectionCard {
        // Network investors see only network plans: their rate reads by the month.
        val best = planRate(plans.maxOf { it.annualReturnPercent }, if (plans.all { it.audience == "NETWORK" }) "NETWORK" else "ONLINE")
        Field("Returns up to", "${best.value} ${best.per}")
        Field("Tenures", if (tenures.min() == tenures.max()) yearsLabel(tenures.min()) else "${tenures.min()}–${tenures.max()} years")
        Field("Start from", formatMoney(minimumAmount(cheapest.unitPrice, cheapest.minUnits)))
    }
}

/** The plan with the highest return, when exactly one plan has it. */
private fun highestReturnCode(plans: List<Plan>): String? {
    if (plans.size < 2) return null
    val top = plans.maxOf { it.annualReturnPercent }
    return plans.singleOrNull { it.annualReturnPercent == top }?.code
}

@Composable
private fun PlanCard(plan: Plan, highlight: Boolean, onClick: () -> Unit) {
    val minimum = minimumAmount(plan.unitPrice, plan.minUnits)
    val returns = planReturns(plan.annualReturnPercent, plan.tenureYears, minimum)
    SectionCard(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(yearsLabel(plan.tenureYears), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                plan.status != "OPEN" -> StatusChip(planStatusLabel(plan.status), Tone.NEUTRAL)
                highlight -> StatusChip("Highest return", Tone.SUCCESS)
            }
        }
        Text(plan.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val rate = planRate(plan.annualReturnPercent, plan.audience)
        Text(rate.value, style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Hint("${rate.per}, paid every month")
        if (plan.summary.isNotBlank()) Text(plan.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
        Field("Price per unit", formatMoney(plan.unitPrice))
        Field("Minimum units", plan.minUnits.toString())
        Field("Starts at", formatMoney(minimum))
        Field("On the minimum", "${formatMoney(returns.monthly)} / month")
        Hint("${formatMoney(returns.overTerm)} in total over ${yearsLabel(plan.tenureYears)}, paid to you as monthly income: your complete return")
    }
}

private data class PlanView(val detail: PlanDetail, val quote: PlanQuote, val payment: PaymentMethods?)

/**
 * One plan: the investor enters how many units to buy, sees what they cost and pay (worked out by the backend as they
 * type), accepts the terms and invests. The order is then paid on its own screen. As the web's /invest/[id].
 */
@Composable
fun PlanScreen(api: SeaLeaseApi, id: String, snackbar: SnackbarHostState, openOrder: (String) -> Unit, openVerification: () -> Unit) {
    val loader = rememberLoader("plan-$id") {
        coroutineScope {
            val detail = api.plan(id)
            val quote = async { api.quote(id, detail.plan.minUnits) }
            // Only for the checkout-limit hint; the screen works without it.
            val payment = async { runCatching { api.paymentMethods() }.getOrNull() }
            PlanView(detail, quote.await(), payment.await())
        }
    }
    // One key per order meant: a double tap or a retried request places one order, never two.
    val orderKey = rememberSaveable { UUID.randomUUID().toString() }
    LoadedList(loader, snackbar) { view ->
        val plan = view.detail.plan
        val eligibility = view.detail.eligibility
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (plan.status != "OPEN") StatusChip(planStatusLabel(plan.status), Tone.NEUTRAL)
                Text(plan.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (plan.summary.isNotBlank()) Hint(plan.summary)
            }
        }
        item {
            SectionCard {
                Field("Tenure", yearsLabel(plan.tenureYears))
                Field(if (plan.audience == "NETWORK") "Returns a month" else "Returns a year", planRate(plan.annualReturnPercent, plan.audience).value)
                Field("Price of 1 unit", formatMoney(plan.unitPrice))
                Field("Minimum", if (plan.minUnits == 1) "1 unit" else "${plan.minUnits} units")
            }
        }
        item {
            BuyUnits(
                api, plan, view.quote, view.payment, canBuy = eligibility.eligible, busy = loader.busy,
                invest = { units ->
                    loader.act(null, { api.placeOrder(id, units, orderKey) }, onDone = { openOrder(it.id) }, reload = false)
                },
            )
        }
        if (!eligibility.eligible) {
            item {
                if (plan.status == "OPEN") {
                    SectionCard("Before you can invest") {
                        eligibility.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        Button(onClick = openVerification, modifier = Modifier.fillMaxWidth()) { Text("Complete onboarding") }
                    }
                } else {
                    Notice(Tone.NEUTRAL, "This plan is not accepting investments.")
                }
            }
        }
        item {
            SectionCard("How it works") {
                listOf(
                    "Enter how many units to buy.",
                    "Pay within 30 minutes: online, by bank transfer, or as your account allows.",
                    "Once your payment is confirmed, accept your investment agreement. Your term starts at the next full hour.",
                    "Your rate is locked in the day you invest. You receive a fixed monthly income in your wallet for the whole tenure, and these payments are your complete return.",
                    "Your returns come from real shipping containers that SeaLease leases to businesses.",
                    "Every payment is credited to your wallet and follows your signed agreement, so you can track each one.",
                ).forEachIndexed { i, line -> Text("${i + 1}. $line", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** The units field, the live quote and, when the investor may buy, the terms box and the Invest button. */
@Composable
private fun BuyUnits(
    api: SeaLeaseApi,
    plan: Plan,
    initial: PlanQuote,
    payment: PaymentMethods?,
    canBuy: Boolean,
    busy: Boolean,
    invest: (Int) -> Unit,
) {
    var units by rememberSaveable { mutableStateOf(initial.units.toString()) }
    var quote by remember { mutableStateOf(initial) }
    var pending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var accepted by rememberSaveable { mutableStateOf(false) }

    // Asks the backend once typing pauses; a newer entry cancels the older request.
    LaunchedEffect(units) {
        error = null
        pending = false
        if (units.isEmpty()) return@LaunchedEffect
        val value = units.toIntOrNull()
        if (value == null || value < 1 || value > 100_000_000) {
            error = "Enter a whole number of units."
            return@LaunchedEffect
        }
        if (value == quote.units) return@LaunchedEffect
        delay(QUOTE_DEBOUNCE_MS)
        pending = true
        try {
            quote = api.quote(plan.id, value)
        } catch (_: ApiException) {
            error = "Couldn't calculate right now. Please try again."
        } finally {
            pending = false
        }
    }

    val upToDate = !pending && error == null && units.toIntOrNull() == quote.units
    SectionCard("Buy units") {
        OutlinedTextField(
            value = units,
            onValueChange = { units = it.filter(Char::isDigit).take(9) },
            label = { Text("Units") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
        BigFigure("You invest", formatMoney(quote.amount))
        Hint("${quote.units} × ${formatMoney(quote.unitPrice)}")
        BigFigure("Returns every month", formatMoney(quote.monthlyReturns))
        val rate = planRate(quote.annualReturnPercent, plan.audience)
        Hint("${rate.value} ${rate.per} on ${formatMoney(quote.amount)}")
        Field("Total returns over ${yearsLabel(plan.tenureYears)} (${quote.payouts} payouts)", formatMoney(quote.totalReturns))
        checkoutLimitNote(quote.amount, payment)?.takeIf { canBuy }?.let { Notice(Tone.WARNING, it) }
        quote.problems.forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

        if (canBuy) {
            val uri = LocalUriHandler.current
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = accepted, onCheckedChange = { accepted = it })
                Text("I have read and accept the terms and risk disclosure of this plan.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
            TextButton(onClick = { uri.openUri(TERMS_URL) }) { Text("Read the terms and risk disclosure") }
            Button(
                onClick = { invest(quote.units) },
                enabled = upToDate && quote.valid && accepted && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "Placing order…" else if (upToDate && quote.valid) "Invest ${formatMoney(quote.amount)}" else "Invest")
            }
            Hint("You then have 30 minutes to pay. Once your payment is confirmed, you accept your investment agreement to start your returns.")
        }
    }
}

/** The online checkout takes at most so much per payment: says how a larger order can be paid. */
private fun checkoutLimitNote(amount: Money, payment: PaymentMethods?): String? {
    val limit = payment?.checkoutLimit ?: return null
    if (amount <= limit) return null
    val balance = payment.availableBalance
    return "Online payment is limited to ${formatMoney(limit)} per payment. " + when {
        PaymentMethod.BANK_TRANSFER in payment.methods -> "You can pay this order by bank transfer instead."
        balance != null && balance >= amount -> "You can pay this order from your available balance instead."
        else -> "To pay online, invest up to ${formatMoney(limit)} per order."
    }
}
