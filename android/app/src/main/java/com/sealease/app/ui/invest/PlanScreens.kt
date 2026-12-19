package com.sealease.app.ui.invest

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sealease.app.data.ApiException
import com.sealease.app.data.Money
import com.sealease.app.data.PaymentMethod
import com.sealease.app.data.PaymentMethods
import com.sealease.app.data.Plan
import com.sealease.app.data.PlanDetail
import com.sealease.app.data.PlanQuote
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.account.FormSection
import com.sealease.app.ui.account.OnboardingAccent
import com.sealease.app.ui.account.OnboardingBrand
import com.sealease.app.ui.account.OnboardingButton
import com.sealease.app.ui.account.OnboardingInk
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.compareTo
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.minimumAmount
import com.sealease.app.ui.common.planRate
import com.sealease.app.ui.common.planStatusLabel
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.yearsLabel
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** The plan's terms and risk disclosure, on the website. */
const val TERMS_URL = "https://www.sealease.in/terms"

private const val QUOTE_DEBOUNCE_MS = 350L

/** The open plans for the investor's type, shortest tenure first. Closed plans are not shown. As the web's /invest. */
@Composable
fun PlansScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, open: (String) -> Unit) {
    val loader = rememberLoader("plans-open") { api.plans("OPEN") }
    LoadedList(loader, snackbar) { page ->
        if (page.content.isNotEmpty()) item { PlanFacts(page.content) }
        if (page.content.isEmpty()) item { EmptyNote("No plans here right now. New plans are added regularly.") }
        val top = highestReturnCode(page.content)
        items(page.content, key = { it.id }) { plan -> PlanCard(plan, highlight = plan.code == top) { open(plan.id) } }
        if (page.content.isNotEmpty()) {
            item {
                FormSection(Icons.Filled.Route, "How investing works") {
                    PlanStep(1, "Choose your units", "Open a plan and enter how many units to buy to see your exact returns.")
                    PlanStep(2, "Pay for your order", "Pay online, by bank, in cash at our office, or from your balance when reinvesting.")
                    PlanStep(3, "Accept and earn", "Accept your investment agreement and returns start at the next full hour.")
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
    // Network investors see only network plans: their rate reads by the month.
    val best = planRate(plans.maxOf { it.annualReturnPercent }, if (plans.all { it.audience == "NETWORK" }) "NETWORK" else "ONLINE")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Stat("Returns up to", best.value, best.per, Modifier.weight(1f))
        Stat("Tenures", if (tenures.min() == tenures.max()) "${tenures.min()}" else "${tenures.min()}–${tenures.max()}",
            if (tenures.max() == 1) "year" else "years", Modifier.weight(0.8f))
        Stat("Start from", formatMoney(minimumAmount(cheapest.unitPrice, cheapest.minUnits)), "minimum", Modifier.weight(1.2f))
    }
}

/** One figure with its label above and its unit below. */
@Composable
private fun Stat(label: String, value: String, unit: String, modifier: Modifier = Modifier) =
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

/** A numbered step: what to do, and a line about it. */
@Composable
private fun PlanStep(number: Int, title: String, body: String) = Row(Modifier.fillMaxWidth()) {
    Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Text("$number", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
    Column(Modifier.weight(1f).padding(start = 12.dp, top = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Hint(body)
    }
}

/** The dark top of a plan, on its card and its own screen: the tenure, the name and the return. */
@Composable
private fun PlanHeader(plan: Plan, highlight: Boolean, modifier: Modifier = Modifier) = Box(
    modifier.fillMaxWidth().background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))),
) {
    // Decoration only: the tenure pill says the same.
    Text("${plan.tenureYears}Y", fontSize = 96.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.07f),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp).clearAndSetSemantics {})
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            HeaderPill(yearsLabel(plan.tenureYears), Color.White.copy(alpha = 0.14f), Color.White)
            when {
                plan.status != "OPEN" -> HeaderPill(planStatusLabel(plan.status), Color.White.copy(alpha = 0.14f), Color.White)
                highlight -> HeaderPill("Highest return", OnboardingAccent, OnboardingInk)
            }
        }
        Text(plan.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() })
        val rate = planRate(plan.annualReturnPercent, plan.audience)
        Text(rate.value, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = OnboardingAccent)
        Text("${rate.per}, paid every month", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
    }
}

@Composable
private fun HeaderPill(text: String, background: Color, color: Color) =
    Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color,
        modifier = Modifier.clip(CircleShape).background(background).padding(horizontal = 10.dp, vertical = 4.dp))

/** What an investment pays: the monthly amount large, then the total over the term. */
@Composable
private fun ReturnsPanel(label: String, monthly: Money, total: String) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Text(label, style = MaterialTheme.typography.labelMedium, color = color)
    Row {
        Text(formatMoney(monthly), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = color,
            modifier = Modifier.alignByBaseline())
        Text(" / month", style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.alignByBaseline())
    }
    Text(total, style = MaterialTheme.typography.bodySmall, color = color)
}

/** The plan with the highest return, when exactly one plan has it. */
private fun highestReturnCode(plans: List<Plan>): String? {
    if (plans.size < 2) return null
    val top = plans.maxOf { it.annualReturnPercent }
    return plans.singleOrNull { it.annualReturnPercent == top }?.code
}

/** A plan in the list: its return and what it takes to start. The description and earnings are on its own screen. */
@Composable
private fun PlanCard(plan: Plan, highlight: Boolean, onClick: () -> Unit) {
    val minimum = minimumAmount(plan.unitPrice, plan.minUnits)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        PlanHeader(plan, highlight)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("Starts at", formatMoney(minimum), unitsLabel(plan.minUnits), Modifier.weight(1f))
                Stat("Price per unit", formatMoney(plan.unitPrice), "each", Modifier.weight(1f))
            }
            // Looks like a button, but the whole card is the one thing to tap.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(OnboardingBrand).padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("View plan", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color.White,
                    modifier = Modifier.padding(start = 8.dp).size(18.dp))
            }
        }
    }
}

private fun unitsLabel(units: Int) = if (units == 1) "1 unit" else "$units units"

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
            PlanHeader(plan, highlight = false, Modifier.clip(RoundedCornerShape(24.dp)))
        }
        if (plan.summary.isNotBlank()) {
            item {
                FormSection(Icons.Filled.Info, "About this plan") {
                    Text(plan.summary, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item {
            BuyUnits(
                api, plan, view.quote, view.payment, canBuy = eligibility.eligible, listedReasons = eligibility.reasons, busy = loader.busy,
                invest = { units ->
                    loader.act(null, { api.placeOrder(id, units, orderKey) }, onDone = { openOrder(it.id) }, reload = false)
                },
            )
        }
        if (!eligibility.eligible) {
            item {
                if (plan.status == "OPEN") {
                    FormSection(Icons.Filled.VerifiedUser, "Before you can invest") {
                        eligibility.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        OnboardingButton("Complete onboarding", onClick = openVerification)
                    }
                } else {
                    Notice(Tone.NEUTRAL, "This plan is not accepting investments.")
                }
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
    /** Why the investor may not buy yet, which the card below lists: not repeated here. */
    listedReasons: List<String>,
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
    FormSection(Icons.Filled.ShoppingCart, "Buy units", "${formatMoney(plan.unitPrice)} each, from ${unitsLabel(plan.minUnits)}") {
        OutlinedTextField(
            value = units,
            onValueChange = { units = it.filter(Char::isDigit).take(9) },
            label = { Text("Units") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        // Quick picks: the minimum, and a few times it.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 5).map { (plan.minUnits * it).toString() }.forEach { pick ->
                FilterChip(selected = units == pick, onClick = { units = pick }, label = { Text(unitsLabel(pick.toInt())) })
            }
        }
        if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("You invest", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Hint("${quote.units} × ${formatMoney(quote.unitPrice)}")
            }
            Text(formatMoney(quote.amount), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        val rate = planRate(quote.annualReturnPercent, plan.audience)
        ReturnsPanel("You earn, at ${rate.value} ${rate.per}", quote.monthlyReturns,
            "${formatMoney(quote.totalReturns)} in total over ${yearsLabel(plan.tenureYears)} (${quote.payouts} payouts)")
        checkoutLimitNote(quote.amount, payment)?.takeIf { canBuy }?.let { Notice(Tone.WARNING, it) }
        quote.problems.filterNot { it in listedReasons }.forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

        if (canBuy) {
            val uri = LocalUriHandler.current
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = accepted, onCheckedChange = { accepted = it })
                Text("I have read and accept the terms and risk disclosure of this plan.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
            TextButton(onClick = { uri.openUri(TERMS_URL) }) { Text("Read the terms and risk disclosure") }
            OnboardingButton(
                if (busy) "Placing order…" else if (upToDate && quote.valid) "Invest ${formatMoney(quote.amount)}" else "Invest",
                enabled = upToDate && quote.valid && accepted && !busy,
            ) { invest(quote.units) }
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
