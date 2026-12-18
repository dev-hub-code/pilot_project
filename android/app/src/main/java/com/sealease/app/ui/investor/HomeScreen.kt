package com.sealease.app.ui.investor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.formatPercent
import com.sealease.app.ui.common.formatRupees
import com.sealease.app.ui.common.holdingStatusLabel
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.sum
import com.sealease.app.ui.common.toneFor
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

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
)

/** Where Home leads. */
class HomeActions(
    val explore: () -> Unit,
    val portfolio: () -> Unit,
    val earnings: () -> Unit,
    val orders: () -> Unit,
    val order: (String) -> Unit,
    val agreement: (String) -> Unit,
    val account: () -> Unit,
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
            val kyc = async { runCatching { api.profile().kycStatus }.getOrNull() }
            Home(earnings.await(), portfolio.await(), months.await(), orders.await(), kyc.await())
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
        if (!user.emailVerified || (home.kycStatus != null && home.kycStatus != "APPROVED")) {
            item { SetupNotice(user, home.kycStatus, open.account) }
        }
        if (holdings.any { it.status == "AWAITING_ACCEPTANCE" }) item { AgreementPrompt(holdings, open.agreement) }
        home.unpaid?.takeIf { it.isNotEmpty() }?.let { unpaid -> item { UnpaidNotice(unpaid, open) } }

        item {
            TotalCard(
                invested = shown(home.portfolio.totalsByCurrency),
                note = holdings.count { it.status == "MATURED" || it.status == "EXITED" }.let { ended ->
                    investmentsNote(home.portfolio.activeHoldings, holdings.size - ended, ended)
                },
                received = shown(home.earnings.rentPaid),
                annualReturn = annualReturnPercent(holdings)?.let { formatPercent(it) } ?: "—",
                hidden = hidden, onToggle = { hidden = !hidden },
            )
        }
        item {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("Monthly Rent", shown(running.mapNotNull { it.monthlyRent }), "From running investments", Modifier.weight(1f))
                Tile("Total Rent", shown(running.mapNotNull { it.totalRent }), "Over their full terms", Modifier.weight(1f))
            }
        }
        item { ReferralCard(home.earnings.referralEarned, shown(home.earnings.referralEarned), open.referrals) }
        item { NextPayoutCard(home, now, hidden, open.earnings) }
        item {
            SectionCard {
                Text("Investment Performance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() })
                val received = sum(home.earnings.rentPaid)
                when {
                    home.months == null -> Hint("The chart could not be loaded. Pull down to try again.")
                    received.value().signum() <= 0 -> Hint("Your returns appear here once the first ones are credited.")
                    else -> {
                        Hint("Returns received so far")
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
                Text("My Investments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).semantics { heading() })
                if (holdings.isNotEmpty()) TextButton(onClick = open.portfolio) { Text("View All ›") }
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
        items(holdings.sortedBy { h -> order.indexOf(h.status).let { if (it < 0) order.size else it } }.take(SHOWN), key = { it.id }) { h ->
            InvestmentCard(h, leases[h.id], hidden, open.portfolio)
        }
    }
}

@Composable
private fun SetupNotice(user: CurrentUser, kycStatus: String?, openAccount: () -> Unit) = Notice(Tone.WARNING) {
    Text(when {
        !user.emailVerified -> "Confirm your email address to keep using SeaLease."
        kycStatus == "PENDING" -> "Your identity verification is being reviewed. You can invest and withdraw once it is approved."
        kycStatus == "REJECTED" -> "Your identity verification was not approved. Please upload your documents again."
        else -> "Finish setting up your account to invest and withdraw."
    })
    if (kycStatus != "PENDING" || !user.emailVerified) TextButton(onClick = openAccount) { Text("Continue account setup") }
}

@Composable
private fun UnpaidNotice(unpaid: List<Order>, open: HomeActions) = Notice(Tone.WARNING) {
    Text(if (unpaid.size == 1) "1 order is waiting for payment." else "${unpaid.size} orders are waiting for payment.",
        fontWeight = FontWeight.SemiBold)
    val first = unpaid.first()
    Text("${first.orderNumber} · ${formatMoney(first.total)} · pay by ${formatDateTime(first.expiresAt)}",
        style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { if (unpaid.size == 1) open.order(first.id) else open.orders() }) {
        Text(if (unpaid.size == 1) "Pay now" else "See your orders")
    }
}

/** The navy card at the top, the same in light and dark. */
@Composable
private fun TotalCard(invested: String, note: String, received: String, annualReturn: String, hidden: Boolean, onToggle: () -> Unit) {
    val soft = Color(0xFFC4D6F2)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF0B2A55), Color(0xFF1F4F9E))))
            .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("TOTAL INVESTMENT", color = soft, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onToggle) {
                Icon(if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (hidden) "Show amounts" else "Hide amounts", tint = Color.White)
            }
        }
        Text(invested, color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(note, color = soft, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, end = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Returns received", color = soft, style = MaterialTheme.typography.bodySmall)
                Text(received, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Annual return", color = soft, style = MaterialTheme.typography.bodySmall)
                Text(annualReturn, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, note: String, modifier: Modifier = Modifier) = SectionCard(label, modifier.fillMaxHeight()) {
    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Hint(note)
}

/** Commission from the people the investor invited: paid on top of their own returns, so shown apart from them. */
@Composable
private fun ReferralCard(earned: List<Money>, shown: String, openReferrals: () -> Unit) = SectionCard("Referral Earnings") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(shown, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Hint(if (sum(earned).value().signum() > 0) "Commission earned so far" else "Invite investors to earn commission")
        }
        TextButton(onClick = openReferrals) { Text("View referrals") }
    }
}

/** Returns are credited many times a month: what is still to come this month, and when the next credit is. */
@Composable
private fun NextPayoutCard(home: Home, now: YearMonth, hidden: Boolean, openEarnings: () -> Unit) = SectionCard("NEXT PAYOUT") {
    val next = home.months?.let { nextPayout(it, now) }
    val at = home.earnings.nextCreditAt
    if (next == null && at == null) {
        Hint("Payouts are scheduled once you accept an investment agreement and its term starts.")
        return@SectionCard
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        // Half each, so that large text wraps instead of squeezing the other side.
        if (next != null) Column(Modifier.weight(1f)) {
            Text(if (hidden) HIDDEN else formatRupees(next.second), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Hint("Still to come in ${next.first.format(MONTH_YEAR)}")
        }
        if (at != null) Column(Modifier.weight(1f), horizontalAlignment = if (next != null) Alignment.End else Alignment.Start) {
            Hint("Next credit")
            Text(formatDateTime(at), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Dot()
        Text("Scheduled", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp).weight(1f))
        TextButton(onClick = openEarnings) { Text("View details") }
    }
}

@Composable
private fun Dot() = Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF1E9E5A)))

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

@Composable
private fun InvestmentCard(h: Holding, lease: LeaseRent?, hidden: Boolean, open: () -> Unit) = SectionCard(onClick = open) {
    fun shown(amount: Money?) = if (hidden) HIDDEN else amount?.let(::formatRupees) ?: "—"
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(h.productTitle ?: h.productCode ?: "Plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(end = 8.dp))
        StatusChip(if (h.status == "ACTIVE") "Active" else holdingStatusLabel(h.status), toneFor(h.status))
    }
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Hint("Invested")
            Text(shown(h.amount), fontWeight = FontWeight.SemiBold)
        }
        Column(horizontalAlignment = Alignment.End) {
            Hint("Monthly Rent")
            Text(shown(h.monthlyRent), fontWeight = FontWeight.SemiBold)
        }
    }
    Hint("Annual return: ${formatPercent(h.monthlyRentPercent * 12)}")
    if (lease != null) {
        val percent = leasePercent(lease)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Hint("Lease progress", Modifier.padding(end = 12.dp))
            LinearProgressIndicator(progress = { (percent / 100).toFloat() }, modifier = Modifier.weight(1f))
            Hint("${percent.roundToInt()}%", Modifier.padding(start = 12.dp))
        }
    }
}
