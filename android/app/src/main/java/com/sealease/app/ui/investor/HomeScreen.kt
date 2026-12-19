package com.sealease.app.ui.investor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sealease.app.data.CurrentUser
import com.sealease.app.data.EarningsSummary
import com.sealease.app.data.Holding
import com.sealease.app.data.LeaseRent
import com.sealease.app.data.Money
import com.sealease.app.data.Order
import com.sealease.app.data.PayoutMonth
import com.sealease.app.data.Portfolio
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.account.FormSection
import com.sealease.app.ui.account.OnboardingAccent
import com.sealease.app.ui.account.OnboardingBrand
import com.sealease.app.ui.account.OnboardingInk
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatPercent
import com.sealease.app.ui.common.formatRupees
import com.sealease.app.ui.common.holdingStatusLabel
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.sum
import com.sealease.app.ui.common.toneFor
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

// ------------------------------------------------------------------------------------------------- the figures

private val MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val MONTH_SHORT_YEAR = DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH)
private val MONTH_YEAR = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

/** The most months the backend answers at once. */
private const val MAX_MONTHS = 36
private const val MONTHS_AHEAD = 1

/** How far back the performance chart looks; null months is everything. */
internal enum class ChartRange(val label: String, val spoken: String, val months: Int?) {
    M1("1M", "this month", 1), M3("3M", "in the last 3 months", 3), M6("6M", "in the last 6 months", 6),
    Y1("1Y", "in the last year", 12), ALL("All", "since your first returns", null)
}

/** Returns received in all, up to the end of a month (or up to now, for the current one). */
internal data class ChartPoint(val label: String, val total: BigDecimal)

private fun Money.value(): BigDecimal = amount.toBigDecimalOrNull() ?: BigDecimal.ZERO

private fun PayoutMonth.yearMonth(): YearMonth? = runCatching { YearMonth.parse(month) }.getOrNull()

/**
 * The returns received so far, month by month, ending at [received] (the total now). It starts at the total just
 * before the range, so the line shows the real total and not only what was added in the range.
 */
internal fun performance(months: List<PayoutMonth>, received: Money, range: ChartRange, now: YearMonth): List<ChartPoint> {
    val paid = months.filter { it.rentPaid.currency == received.currency }
        .mapNotNull { m -> m.yearMonth()?.let { it to m.rentPaid.value() } }
        .filter { (month, _) -> !month.isAfter(now) }
        .groupBy({ it.first }, { it.second }).mapValues { (_, amounts) -> amounts.fold(BigDecimal.ZERO, BigDecimal::add) }
    val first = range.months?.let { now.minusMonths(it - 1L) }
        ?: paid.filterValues { it.signum() > 0 }.keys.minOrNull() ?: now
    val inRange = generateSequence(first) { it.plusMonths(1) }.takeWhile { !it.isAfter(now) }.toList()
    var total = (received.value() - inRange.fold(BigDecimal.ZERO) { t, m -> t + (paid[m] ?: BigDecimal.ZERO) }).max(BigDecimal.ZERO)
    // From a year on the same month comes up twice: add the year.
    val label = if (inRange.size >= 12) MONTH_SHORT_YEAR else MONTH
    return listOf(ChartPoint(first.minusMonths(1).format(label), total)) + inRange.map { m ->
        total += paid[m] ?: BigDecimal.ZERO
        ChartPoint(m.format(label), total)
    }
}

/** What is still to be credited in the nearest month with anything scheduled, or null when nothing is. */
internal fun nextPayout(months: List<PayoutMonth>, now: YearMonth): Pair<YearMonth, Money>? = months
    .mapNotNull { m -> m.yearMonth()?.let { it to sum(listOf(m.rentScheduled, m.capitalScheduled)) } }
    .filter { (month, amount) -> !month.isBefore(now) && amount.value().signum() > 0 }
    .minByOrNull { it.first }

/**
 * The yearly rate of the running investments, weighted by amount; null with none running. A rate of return on the
 * amount invested, not an IRR: the amount itself is not paid back (see planReturns).
 */
internal fun annualReturnPercent(holdings: List<Holding>): Double? {
    val active = holdings.filter { it.status == "ACTIVE" }
    val invested = active.sumOf { it.amount.value().toDouble() }
    if (invested <= 0.0) return null
    return active.sumOf { it.amount.value().toDouble() * it.monthlyRentPercent * 12 } / invested
}

/**
 * "Across 5 active investments". The total counts the investments still held: running, or waiting for their agreement
 * (named too). Completed and early-exited ones have paid their capital back, so they are left out of [all] and only
 * counted in [ended].
 */
internal fun investmentsNote(active: Int, all: Int, ended: Int = 0): String {
    fun investments(n: Int) = if (n == 1) "investment" else "investments"
    return when {
        all == 0 && ended > 0 -> "No running investments"
        all == 0 -> "No investments yet"
        active == all -> "Across $active active ${investments(active)}"
        else -> "Across $all ${investments(all)}, $active active"
    }
}

// ------------------------------------------------------------------------------------------------- the screen

private data class Home(
    val earnings: EarningsSummary,
    val portfolio: Portfolio,
    /** Returns by month; null when they could not be loaded (the rest of Home still shows). */
    val months: List<PayoutMonth>?,
    /** Orders still to pay; null when they could not be loaded. */
    val unpaid: List<Order>?,
    /** Identity verification status; null when it could not be loaded. */
    val kycStatus: String?,
    /** Whether the personal details are complete; null when they could not be loaded. */
    val personalDone: Boolean? = null,
    /** Whether a bank account is added; null when that could not be loaded. */
    val bankAdded: Boolean? = null,
)

/** Where Home leads. */
class HomeActions(
    val explore: () -> Unit,
    val portfolio: () -> Unit,
    val earnings: () -> Unit,
    val orders: () -> Unit,
    val order: (String) -> Unit,
    val agreement: (String) -> Unit,
    val onboarding: () -> Unit,
    val referrals: () -> Unit,
)

/** Investments shown on Home; the rest are in Portfolio. */
private const val SHOWN = 3
private const val HIDDEN = "₹ ••••••"

/** The investor's overview: what they have invested, what it pays, the next payout, and how returns have grown. */
@Composable
fun InvestorHomeScreen(api: SeaLeaseApi, user: CurrentUser, snackbar: SnackbarHostState, open: HomeActions) {
    val loader = rememberLoader("home") {
        coroutineScope {
            val now = YearMonth.now(ZoneOffset.UTC)
            val earnings = async { api.earnings() }
            val portfolio = async { api.portfolio() }
            val months = async {
                runCatching { api.payoutMonths(now.minusMonths(MAX_MONTHS - 1L - MONTHS_AHEAD).toString(), now.plusMonths(MONTHS_AHEAD.toLong()).toString()) }.getOrNull()
            }
            val orders = async { runCatching { api.orders().content.filter { it.payable } }.getOrNull() }
            val profile = async { runCatching { api.profile() }.getOrNull() }
            val banks = async { runCatching { api.bankAccounts().isNotEmpty() }.getOrNull() }
            val p = profile.await()
            Home(earnings.await(), portfolio.await(), months.await(), orders.await(), p?.kycStatus,
                p?.missingPersonalDetails?.isEmpty(), banks.await())
        }
    }
    RefreshOnResume(loader)
    var hidden by rememberSaveable { mutableStateOf(false) }
    var range by rememberSaveable { mutableStateOf(ChartRange.M6) }
    LoadedList(loader, snackbar) { home ->
        val holdings = home.portfolio.holdings
        val running = home.earnings.leases.filter { it.status == "RUNNING" }
        val leases = home.earnings.leases.associateBy { it.holdingId }
        val now = YearMonth.now(ZoneOffset.UTC)
        fun shown(amounts: List<Money>) = if (hidden) HIDDEN else formatRupees(sum(amounts))

        item {
            Column {
                Text("Welcome back, ${user.firstName ?: user.displayName}", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                Text("Your investment overview", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val setup = accountSetup(user.emailVerified, home.personalDone, home.kycStatus, home.bankAdded)
        if (setup != null) item { OnboardingCard(setup, open.onboarding) }
        if (holdings.any { it.status == "AWAITING_ACCEPTANCE" }) item { AgreementPrompt(holdings, open.agreement) }
        home.unpaid?.takeIf { it.isNotEmpty() }?.let { unpaid -> item { UnpaidCard(unpaid, open) } }

        item {
            TotalCard(
                invested = shown(home.portfolio.totalsByCurrency),
                note = holdings.count { it.status == "MATURED" || it.status == "EXITED" }.let { ended ->
                    investmentsNote(home.portfolio.activeHoldings, holdings.size - ended, ended)
                },
                monthly = shown(running.mapNotNull { it.monthlyRent }),
                annualReturn = annualReturnPercent(holdings)?.let { formatPercent(it) } ?: "—",
                hidden = hidden, onToggle = { hidden = !hidden },
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickAction(Icons.Filled.Add, "Invest", open.explore, Modifier.weight(1f))
                QuickAction(Icons.Filled.BarChart, "Earnings", open.earnings, Modifier.weight(1f))
                QuickAction(Icons.AutoMirrored.Filled.ReceiptLong, "Orders", open.orders, Modifier.weight(1f))
                QuickAction(Icons.Filled.GroupAdd, "Refer", open.referrals, Modifier.weight(1f))
            }
        }
        item { NextPayoutCard(home, now, hidden, open.earnings) }
        item {
            FormSection(Icons.AutoMirrored.Filled.TrendingUp, "Your returns", "Received so far, and over your full terms") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Figure("Received", shown(home.earnings.rentPaid), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                    Figure("Over full terms", shown(running.mapNotNull { it.totalRent }), Modifier.weight(1f))
                }
                val received = sum(home.earnings.rentPaid)
                when {
                    home.months == null -> Hint("The chart could not be loaded. Pull down to try again.")
                    received.value().signum() <= 0 -> Hint("Your chart appears here once the first returns are credited.")
                    else -> {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            ChartRange.entries.forEachIndexed { i, r ->
                                SegmentedButton(selected = range == r, onClick = { range = r }, icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(i, ChartRange.entries.size)) { Text(r.label, maxLines = 1) }
                            }
                        }
                        PerformanceChart(performance(home.months, received, range, now), received.currency, range, hidden)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("My investments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).semantics { heading() })
                if (holdings.isNotEmpty()) TextButton(onClick = open.portfolio) { Text("View all") }
            }
        }
        if (holdings.isEmpty()) {
            item {
                SectionCard {
                    EmptyNote("No investments yet. Choose a plan to start earning returns.")
                    Button(onClick = open.explore, modifier = Modifier.fillMaxWidth()) { Text("Explore plans") }
                }
            }
        }
        // Running ones first, then those to accept; finished ones last.
        val order = listOf("ACTIVE", "AWAITING_ACCEPTANCE")
        val top = holdings.sortedBy { h -> order.indexOf(h.status).let { if (it < 0) order.size else it } }.take(SHOWN)
        if (top.isNotEmpty()) {
            item {
                PlainCard {
                    top.forEachIndexed { i, h ->
                        if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        InvestmentRow(h, leases[h.id], hidden, open.portfolio)
                    }
                }
            }
        }
        item { ReferralCard(home.earnings.referralEarned, shown(home.earnings.referralEarned), open.referrals) }
    }
}

/** Where the investor is in account setup, for the onboarding card on Home. */
internal data class AccountSetup(
    /** Steps done of [ACCOUNT_STEPS]. */
    val done: Int,
    /** The next step to take, or null while only the identity review is left. */
    val next: String?,
    val state: SetupState,
)

internal enum class SetupState { CONFIRM_EMAIL, IN_PROGRESS, UNDER_REVIEW, REJECTED }

internal val ACCOUNT_STEPS = listOf("Confirm your email", "Add your personal details", "Verify your identity", "Add a bank account")

/**
 * The account setup steps as the Account screen lists them, or null once all are done. Identity counts as done once
 * submitted: its review is ours to finish. Unknown parts (null) count as done, so a failed read never nags.
 */
internal fun accountSetup(emailVerified: Boolean, personalDone: Boolean?, kycStatus: String?, bankAdded: Boolean?): AccountSetup? {
    val identityDone = kycStatus == null || kycStatus == "PENDING" || kycStatus == "APPROVED"
    val steps = listOf(emailVerified, personalDone ?: true, identityDone, bankAdded ?: true)
    if (steps.all { it } && kycStatus != "PENDING") return null
    val next = steps.indexOfFirst { !it }.takeIf { it >= 0 }?.let { ACCOUNT_STEPS[it] }
    val state = when {
        !emailVerified -> SetupState.CONFIRM_EMAIL
        kycStatus == "REJECTED" -> SetupState.REJECTED
        kycStatus == "PENDING" && next == null -> SetupState.UNDER_REVIEW
        else -> SetupState.IN_PROGRESS
    }
    return AccountSetup(steps.count { it }, next, state)
}


/** The onboarding card: how far account setup is, what comes next, and a way to carry on. */
@Composable
private fun OnboardingCard(setup: AccountSetup, openAccount: () -> Unit) {
    val left = ACCOUNT_STEPS.size - setup.done
    val (pill, title, body) = when (setup.state) {
        SetupState.CONFIRM_EMAIL -> Triple("Welcome to SeaLease", "Confirm your email to get started",
            "Then finish a few quick steps and you are ready to invest in container leases.")
        SetupState.REJECTED -> Triple("Action needed", "Let's verify your identity again",
            "Your documents were not approved. Upload them again to carry on with your onboarding.")
        SetupState.UNDER_REVIEW -> Triple("Almost there", "We're reviewing your documents",
            "You can invest and withdraw as soon as your identity is approved. We will let you know.")
        SetupState.IN_PROGRESS -> Triple("Account setup",
            if (left == 1) "One step away from investing" else "$left steps away from investing",
            "Finish your onboarding to invest in container leases and earn returns every month.")
    }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))),
    ) {
        Icon(Icons.Filled.Inventory2, contentDescription = null, tint = Color.White.copy(alpha = 0.08f),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp).size(96.dp))
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(pill.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = OnboardingAccent,
                modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White,
                modifier = Modifier.semantics { heading() })
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${setup.done} of ${ACCOUNT_STEPS.size} steps done", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    setup.next?.let { Text("Next: $it", style = MaterialTheme.typography.labelMedium, color = OnboardingAccent) }
                }
                LinearProgressIndicator(
                    progress = { setup.done.toFloat() / ACCOUNT_STEPS.size },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = OnboardingAccent,
                    trackColor = Color.White.copy(alpha = 0.15f),
                    drawStopIndicator = {},
                )
            }
            if (setup.next != null) {
                Button(
                    onClick = openAccount,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = OnboardingInk),
                ) {
                    Text("Continue onboarding", fontWeight = FontWeight.SemiBold)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, Modifier.padding(start = 8.dp).size(18.dp))
                }
            }
        }
    }
}

/** Orders still to pay: what is due, for which plan and by when, with the way to pay it. */
@Composable
private fun UnpaidCard(unpaid: List<Order>, open: HomeActions) {
    val first = unpaid.minBy { it.expiresAt }
    val one = unpaid.size == 1
    ActionCard(
        Icons.Filled.Schedule,
        title = if (one) "Complete your payment" else "${unpaid.size} payments to complete",
        about = if (one) first.items.map { it.productTitle }.distinct().joinToString(", ") else "Your orders are waiting",
        amount = formatRupees(sum(unpaid.map { it.total })),
        note = (if (one) "Pay by " else "Pay the first by ") + formatDateTime(first.expiresAt) + " to keep your order",
        button = if (one) "Pay now" else "See your orders",
    ) { if (one) open.order(first.id) else open.orders() }
}

/** The dark card at the top, the same in light and dark: the total invested, what it pays a month and its yearly rate. */
@Composable
private fun TotalCard(invested: String, note: String, monthly: String, annualReturn: String, hidden: Boolean, onToggle: () -> Unit) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))),
) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Total invested", color = OnboardingAccent, style = MaterialTheme.typography.labelLarge)
                Text(invested, color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text(note, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onToggle, modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                Icon(if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (hidden) "Show amounts" else "Hide amounts", tint = Color.White)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeaderFigure("Monthly income", monthly, Modifier.weight(1f))
            HeaderFigure("Annual return", annualReturn, Modifier.weight(1f))
        }
    }
}

/** One of the shortcuts under the top card: an icon on a tile, and its name. */
@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier) = Column(
    modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    IconTile(icon, 52.dp)
    Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, maxLines = 1)
}

@Composable
internal fun IconTile(icon: ImageVector, size: Dp = 44.dp) = Box(
    Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
    contentAlignment = Alignment.Center,
) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(size / 2))
}

@Composable
internal fun PlainCard(content: @Composable ColumnScope.() -> Unit) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    content = content,
)

@Composable
internal fun Figure(label: String, value: String, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurface) =
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = color)
    }

/** Commission from the people the investor invited: paid on top of their own returns, so shown apart from them. */
@Composable
private fun ReferralCard(earned: List<Money>, shown: String, openReferrals: () -> Unit) = PlainCard {
    val any = sum(earned).value().signum() > 0
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = openReferrals).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(Icons.Filled.GroupAdd)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(if (any) "Referral earnings" else "Invite and earn", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Hint(if (any) "Commission earned so far" else "Earn commission when people you invite invest")
        }
        if (any) Text(shown, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        else Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp))
    }
}

/** Returns are credited many times a month: what is still to come this month, and when the next credit is. */
@Composable
private fun NextPayoutCard(home: Home, now: YearMonth, hidden: Boolean, openEarnings: () -> Unit) {
    val next = home.months?.let { nextPayout(it, now) }
    val at = home.earnings.nextCreditAt
    PlainCard {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "View earnings", role = Role.Button, onClick = openEarnings).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(Icons.Filled.CalendarMonth)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Next payout", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (next == null && at == null) {
                    Text("Nothing scheduled yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Hint("Payouts are scheduled once you accept an investment agreement and its term starts.")
                }
                if (next != null) {
                    Text(if (hidden) HIDDEN else formatRupees(next.second), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Hint("Still to come in ${next.first.format(MONTH_YEAR)}")
                }
                if (at != null) Hint("Next credit: ${formatDateTime(at)}")
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp))
        }
    }
}

/** A line of the total received, from the start of the range to now. Read out as one sentence. */
@Composable
private fun ColumnScope.PerformanceChart(points: List<ChartPoint>, currency: String, range: ChartRange, hidden: Boolean) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val from = points.first().total
    val to = points.last().total
    fun money(value: BigDecimal) = formatRupees(Money(value.toPlainString(), currency))
    val added = if (hidden) HIDDEN else "+${money(to - from)}"
    Text("$added ${range.spoken}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = line)
    Canvas(Modifier.fillMaxWidth().height(150.dp).padding(vertical = 8.dp).clearAndSetSemantics {
        contentDescription = if (hidden) "Chart of returns received, amounts hidden"
            else "Returns received grew from ${money(from)} to ${money(to)} ${range.spoken}"
    }) {
        val span = (to - from).toDouble().takeIf { it > 0 } ?: 1.0
        val flat = to.compareTo(from) == 0
        val at = points.mapIndexed { i, p ->
            val share = if (flat) 0.5 else (p.total - from).toDouble() / span
            Offset(size.width * i / (points.size - 1), (size.height * (1 - share)).toFloat())
        }
        for (i in 0..3) (size.height * i / 3).let { y -> drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) }
        val path = Path().apply { at.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(line.copy(alpha = 0.25f), line.copy(alpha = 0f))))
        drawPath(path, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(line, 4.dp.toPx(), at.last())
    }
    // Both ends and evenly spread months between them; about four gaps when the months do not divide evenly.
    val gaps = points.size - 1
    val steps = if (gaps <= 6) gaps else (4 downTo 3).firstOrNull { gaps % it == 0 } ?: 4
    val labels = (0..steps).map { points[(it * gaps / steps.toDouble()).roundToInt()].label }
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) { labels.forEach { Hint(it) } }
}

/** One investment in Home's short list: its plan and rate, the amount, and how far its term is. */
@Composable
private fun InvestmentRow(h: Holding, lease: LeaseRent?, hidden: Boolean, open: () -> Unit) {
    fun shown(amount: Money?) = if (hidden) HIDDEN else amount?.let(::formatRupees) ?: "—"
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Filled.Inventory2)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(h.productTitle ?: h.productCode ?: "Plan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Hint("${formatPercent(h.monthlyRentPercent * 12)} a year")
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(shown(h.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                // Running is the usual state: only the others are named.
                if (h.status == "ACTIVE") Hint("${shown(h.monthlyRent)} / month") else StatusChip(holdingStatusLabel(h.status), toneFor(h.status))
            }
        }
        if (lease != null && h.status == "ACTIVE") {
            val percent = leasePercent(lease)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(progress = { (percent / 100).toFloat() }, modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape),
                    trackColor = MaterialTheme.colorScheme.outlineVariant, drawStopIndicator = {})
                Hint("${percent.roundToInt()}% of term", Modifier.padding(start = 12.dp))
            }
        }
    }
}
