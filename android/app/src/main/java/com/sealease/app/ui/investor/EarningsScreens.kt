package com.sealease.app.ui.investor

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import com.sealease.app.data.DownlineMember
import com.sealease.app.data.EarningsSummary
import com.sealease.app.data.LeaseRent
import com.sealease.app.data.Money
import com.sealease.app.data.ReferralMonth
import com.sealease.app.data.ReferralOverview
import com.sealease.app.data.ReportDocument
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.CopyField
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.formatPercent
import com.sealease.app.ui.common.isPositive
import com.sealease.app.ui.common.rememberLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** The website, for links others open: a referral sign-up link works in any browser. */
const val SITE_URL = "https://www.sealease.in"

// ------------------------------------------------------------------------------------------------- earnings

/** Wallet balances as the web's earnings page names them. */
fun earningsBalanceLabel(balance: String): String = when (balance) {
    "RENT_BANK" -> "Returns (bank)"
    "RENT_CASH" -> "Returns (cash)"
    "REFERRAL" -> "Referral earnings"
    else -> balance
}

/** How much of the term has been credited, by time: 0 to 100. */
internal fun leasePercent(lease: LeaseRent): Double {
    val start = lease.startsAt?.let(::parseInstant) ?: return 0.0
    val end = lease.endsAt?.let(::parseInstant) ?: return 0.0
    val credited = lease.creditedUntil?.let(::parseInstant) ?: start
    val span = Duration.between(start, end).toMillis()
    if (span <= 0) return 100.0
    return (Duration.between(start, credited).toMillis() * 100.0 / span).coerceIn(0.0, 100.0)
}

/** Where an investment's returns stand: starting, waiting for the first credit, credited up to a time, or ended. */
internal fun leaseNote(lease: LeaseRent, now: Instant = Instant.now()): String {
    if (lease.status == "COMPLETED") return "Ended ${formatDate(lease.endsAt)}"
    val start = lease.startsAt?.let(::parseInstant) ?: return ""
    if (start.isAfter(now)) return "Starts ${formatDateTime(lease.startsAt)}"
    if (lease.creditedUntil == null || lease.creditedUntil == lease.startsAt) {
        return "First credit ${formatDateTime(start.plus(1, ChronoUnit.HOURS).toString())}"
    }
    return "Credited to ${formatDateTime(lease.creditedUntil)}"
}

/** When returns next reach the wallet, credited [every] (e.g. "every hour"). */
internal fun nextCreditNote(nextCreditAt: String?, every: String, now: Instant = Instant.now()): String {
    val next = nextCreditAt?.let(::parseInstant) ?: return "Credited $every once your term starts"
    return if (!next.isAfter(now)) "Next credit any minute now" else "Next credit ${formatDateTime(nextCreditAt)} (credited $every)"
}

private fun parseInstant(iso: String): Instant? = runCatching { Instant.parse(iso) }.getOrNull()

class EarningsActions(
    val withdrawals: () -> Unit,
    val statements: () -> Unit,
    val referrals: () -> Unit,
    val portfolio: () -> Unit,
)

private data class EarningsView(val summary: EarningsSummary, val every: String, val canWithdraw: Boolean)

/** The wallet, what has been earned and withdrawn, and the returns of each investment. As the web's /earnings. */
@Composable
fun EarningsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, go: EarningsActions) {
    val loader = rememberLoader("earnings") {
        coroutineScope {
            val summary = async { api.earnings() }
            val credit = async { api.rentCredit() }
            // Only online investors request withdrawals; network investors are paid when our team makes one.
            val referrals = async { runCatching { api.referralOverview() }.getOrNull() }
            EarningsView(summary.await(), credit.await()?.label ?: "regularly", referrals.await()?.online == true)
        }
    }
    RefreshOnResume(loader)
    LoadedList(loader, snackbar) { view ->
        val s = view.summary
        // Plans pay returns only; capital shows only for units bought before that.
        val hasCapital = s.capitalReturned.isNotEmpty() || s.leases.any { it.capitalTotal?.isPositive == true }
        val wallet = s.wallet.filter { it.amount.isPositive }
        item {
            SectionCard {
                BigFigure("Wallet balance", formatMoney(s.balances))
                Hint(nextCreditNote(s.nextCreditAt, view.every))
                if (wallet.size > 1) {
                    HorizontalDivider()
                    wallet.forEach { Field(earningsBalanceLabel(it.balance), formatMoney(it.amount)) }
                }
                Text("Each of your investments earns returns throughout its term, credited to your wallet ${view.every}.",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (view.canWithdraw) Button(onClick = go.withdrawals, modifier = Modifier.weight(1f)) { Text("Withdraw") }
                    OutlinedButton(onClick = go.statements, modifier = Modifier.weight(1f)) { Text("Statements") }
                }
            }
        }
        item {
            SectionCard {
                Field("Returns received", formatMoney(s.rentPaid))
                if (hasCapital) Field("Capital returned", formatMoney(s.capitalReturned))
                Field("Referral earnings", formatMoney(s.referralEarned))
                Field("Total withdrawn", formatMoney(s.totalWithdrawn))
                if (s.withdrawalInProgress.isNotEmpty()) Field("Withdrawal in progress", formatMoney(s.withdrawalInProgress))
                TextButton(onClick = go.referrals) { Text("Referral earnings by month") }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Returns by investment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Hint("What each term pays a month, and how much has been credited")
                }
                TextButton(onClick = go.portfolio) { Text("Portfolio") }
            }
        }
        if (s.leases.isEmpty()) item { EmptyNote("No terms running yet. Your term starts once you accept your investment agreement.") }
        items(s.leases, key = { it.holdingId }) { lease -> LeaseCard(lease) }
    }
}

@Composable
private fun LeaseCard(lease: LeaseRent) {
    val percent = leasePercent(lease)
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(lease.productTitle ?: "Investment", fontWeight = FontWeight.SemiBold)
                Hint(leaseNote(lease))
            }
            if (lease.status == "COMPLETED") StatusChip("Completed", Tone.NEUTRAL) else StatusChip("Earning", Tone.SUCCESS)
        }
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Hint("Monthly returns")
                Text(formatMoney(lease.monthlyRent), fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Hint("Credited so far")
                Text(formatMoney(lease.rentCredited), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
        }
        LinearProgressIndicator(progress = { (percent / 100).toFloat() }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Hint("${percent.roundToInt()}% of the term")
            Hint("of ${formatMoney(lease.totalRent)}")
        }
    }
}

// ------------------------------------------------------------------------------------------------- statements

/** A statement period, both dates included ("yyyy-MM-dd"). */
data class Period(val label: String, val from: String, val to: String)

/** This month so far, last month, the year so far and last year, as the web's period buttons. */
internal fun periodPresets(today: LocalDate): List<Period> {
    val month = YearMonth.from(today)
    val last = month.minusMonths(1)
    return listOf(
        Period("This month", month.atDay(1).toString(), today.toString()),
        Period("Last month", last.atDay(1).toString(), last.atEndOfMonth().toString()),
        Period("Year to date", LocalDate.of(today.year, 1, 1).toString(), today.toString()),
        Period("Last year", LocalDate.of(today.year - 1, 1, 1).toString(), LocalDate.of(today.year - 1, 12, 31).toString()),
    )
}

/** The name a saved statement gets: "SeaLease-statement-2026-12-01-to-2026-12-15.csv". */
internal fun statementFileName(from: String, to: String, ext: String) = "SeaLease-statement-$from-to-$to.$ext"

/**
 * The investor's statement for a period of up to a year: their withdrawals, where each was paid and how it stands.
 * Shown here section by section; the PDF opens in the app, and the CSV can be saved. As the web's /statements.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, openPdf: (from: String, to: String) -> Unit) {
    val today = LocalDate.now(ZoneId.systemDefault())
    val presets = periodPresets(today)
    var from by rememberSaveable { mutableStateOf(presets.first().from) }
    var to by rememberSaveable { mutableStateOf(presets.first().to) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = try {
                val bytes = api.statementFile(from, to, "csv").second
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null }
            } catch (_: ApiException) { false }
            snackbar.showSnackbar(if (result) "Statement saved." else "Could not save the statement.")
        }
    }

    // One loader per period: switching back to a period shows it at once.
    val loader = rememberLoader("statement-$from-$to") {
        try {
            StatementView(api.statement(from, to), null)
        } catch (e: ApiException) {
            // A period the backend refuses (more than a year, or ending before it starts) is a message, not a failure.
            if (e.status == 400) StatementView(null, e.message ?: "Choose a valid period.") else throw e
        }
    }
    LoadedList(loader, snackbar) { view ->
        item {
            Text("Your withdrawals for any period of up to a year: where each was paid and how it stands.",
                style = MaterialTheme.typography.bodyMedium)
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { p ->
                    FilterChip(selected = p.from == from && p.to == to, onClick = { from = p.from; to = p.to }, label = { Text(p.label) })
                }
                FilterChip(selected = presets.none { it.from == from && it.to == to }, onClick = { picking = true }, label = { Text("Choose dates") })
            }
        }
        item { Hint("${formatDate(from)} – ${formatDate(to)}") }
        view.problem?.let { item { Notice(Tone.WARNING, it) } }
        view.report?.let { report ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { openPdf(from, to) }, modifier = Modifier.weight(1f)) { Text("View PDF") }
                    OutlinedButton(onClick = { saveCsv.launch(statementFileName(from, to, "csv")) }, modifier = Modifier.weight(1f)) { Text("Save CSV") }
                }
            }
            if (report.subtitle.isNotBlank()) item { Hint(report.subtitle) }
            report.sections.forEach { section ->
                item(key = "s-" + section.name) { ReportSectionCard(section) }
            }
            report.footnote?.let { item { Hint(it) } }
        }
    }

    if (picking) {
        val zone = ZoneOffset.UTC
        fun millis(date: String) = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
        val state = rememberDateRangePickerState(initialSelectedStartDateMillis = millis(from), initialSelectedEndDateMillis = millis(to))
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = state.selectedStartDateMillis
                        val end = state.selectedEndDateMillis ?: start
                        if (start != null && end != null) {
                            from = Instant.ofEpochMilli(start).atZone(zone).toLocalDate().toString()
                            to = Instant.ofEpochMilli(end).atZone(zone).toLocalDate().toString()
                        }
                        picking = false
                    },
                    enabled = state.selectedStartDateMillis != null,
                ) { Text("Show") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) {
            DateRangePicker(state, title = { Text("Statement period", Modifier.padding(start = 24.dp, top = 16.dp)) },
                modifier = Modifier.weight(1f))
        }
    }
}

private data class StatementView(val report: ReportDocument?, val problem: String?)

/** One section of a report: on a phone, each row is a small block rather than a four-column table. */
@Composable
private fun ReportSectionCard(section: com.sealease.app.data.ReportSection) {
    SectionCard(section.name) {
        if (section.rows.isEmpty()) {
            Hint("Nothing in this period.")
            return@SectionCard
        }
        section.rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider()
            val weight = if (row.emphasis) FontWeight.SemiBold else FontWeight.Normal
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(row.c2.ifBlank { row.c1 }, fontWeight = weight, style = MaterialTheme.typography.bodyMedium)
                    Hint(listOf(row.c1.takeIf { row.c2.isNotBlank() }, row.c3).filterNot { it.isNullOrBlank() }.joinToString(" · "))
                }
                Text(row.c4, fontWeight = weight, textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------- referrals

private data class ReferralsView(val overview: ReferralOverview, val members: List<DownlineMember>, val truncated: Boolean, val monthly: List<ReferralMonth>)

private fun ratePercent(value: Double) = formatPercent(value, if (value % 1.0 == 0.0) 0 else 2)

/** What [percent] of ₹1,00,000 comes to, for the worked examples. */
private fun ofLakh(percent: Double): String =
    formatMoney(Money(BigDecimal(1000).multiply(BigDecimal.valueOf(percent)).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), "INR"))

private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

internal fun formatMonth(month: String): String = runCatching { YearMonth.parse(month).format(MONTH) }.getOrDefault(month)

private val SHORT_MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

/** Months in the commission chart: the last five and this one, as the web's /referrals. */
private const val COMMISSION_MONTHS = 6

/**
 * The commission of each of the last six months (UTC), oldest first; months without any are zero. Rupees only: the
 * one currency commission is paid in.
 */
internal fun commissionMonths(monthly: List<ReferralMonth>, now: YearMonth, currency: String = "INR"): List<Pair<YearMonth, BigDecimal>> {
    val byMonth = monthly.filter { it.total.currency == currency }
        .groupBy({ it.month }, { it.total.amount.toBigDecimalOrNull() ?: BigDecimal.ZERO })
        .mapValues { (_, amounts) -> amounts.fold(BigDecimal.ZERO, BigDecimal::add) }
    return (COMMISSION_MONTHS - 1 downTo 0).map { back ->
        val month = now.minusMonths(back.toLong())
        month to (byMonth[month.toString()] ?: BigDecimal.ZERO)
    }
}

/** Columns of the commission earned in each of the last six months; read out as one sentence. */
@Composable
private fun CommissionChart(monthly: List<ReferralMonth>, online: Boolean) = SectionCard("Referral commission") {
    Hint("Earned from your network, last six months")
    val months = commissionMonths(monthly, YearMonth.now(ZoneOffset.UTC))
    val top = months.maxOf { it.second }
    if (top.signum() <= 0) {
        EmptyNote(if (online) "No commission yet. Share your referral link: you earn a one-time commission on the first order of each person you invite."
            else "No commission yet. Share your referral link: you earn a share of what the people you invite invest, every month.")
        return@SectionCard
    }
    val bar = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    fun money(value: BigDecimal) = formatMoney(Money(value.toPlainString(), "INR")).removeSuffix(".00")
    Text("${money(top)} in your best month", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = bar)
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(140.dp).padding(vertical = 8.dp).clearAndSetSemantics {
        contentDescription = "Referral commission by month: " + months.joinToString("; ") { (m, v) -> "${m.format(MONTH)} ${money(v)}" }
    }) {
        for (i in 0..3) (size.height * i / 3).let { y -> drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) }
        val slot = size.width / months.size
        val width = slot * 0.55f
        months.forEachIndexed { i, (_, value) ->
            val height = (size.height * value.toDouble() / top.toDouble()).toFloat()
            if (height > 0f) {
                drawRoundRect(bar, Offset(slot * i + (slot - width) / 2, size.height - height), Size(width, height),
                    CornerRadius(3.dp.toPx(), 3.dp.toPx()))
            }
        }
    }
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
        months.forEach { (m, _) -> Hint(m.format(SHORT_MONTH), Modifier.weight(1f)) }
    }
}

/**
 * The investor's referral link and code, and what their referrals earn them. Online investors earn once on each
 * person they invite; network investors earn monthly on four levels. As the web's /referrals.
 */
@Composable
fun ReferralsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, openLevel: (Int) -> Unit) {
    val loader = rememberLoader("referrals") {
        coroutineScope {
            val overview = async { api.referralOverview() }
            val downline = async { api.downline() }
            val monthly = async { runCatching { api.referralMonthly() }.getOrDefault(emptyList()) }
            val d = downline.await()
            ReferralsView(overview.await(), d.members, d.truncated, monthly.await())
        }
    }
    RefreshOnResume(loader)
    LoadedList(loader, snackbar) { view ->
        val o = view.overview
        item {
            Text(
                if (o.online) "Invite investors. You earn a one-time commission on the first order of each person you invite."
                else "Invite investors. Every month of their term you earn a percentage of what they invested, and of what the people they invite invest, four levels deep.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!o.eligible && o.ineligibleReason != null) {
            item { Notice(Tone.WARNING, "${o.ineligibleReason}. Until then, commissions on your referrals are not paid to you.") }
        }
        item { ShareCard(o) }
        item {
            SectionCard {
                BigFigure("Commission earned", formatMoney(o.totalEarned))
                if (o.online) {
                    Field("People you invited", view.members.count { it.level == 1 }.toString())
                    Field("Your commission", "${ratePercent(o.oneTimePercent)} once per person")
                    Hint("You earn ${ratePercent(o.oneTimePercent)} of the first order of each person you invite, once, paid by SeaLease when its term starts" +
                        (if (o.oneTimePercent > 0) " (e.g. ${ratePercent(o.oneTimePercent)} of ₹1,00,000 is ${ofLakh(o.oneTimePercent)})" else "") +
                        ". Their later orders, and the people they invite, earn you nothing more. Your referrals' own income is never reduced.")
                } else {
                    val level1 = o.levels.firstOrNull { it.level == 1 }
                    Hint("Each level's rate is a percentage of the referred investor's investment, paid to you every month of its term by SeaLease" +
                        (level1?.takeIf { it.ratePercent > 0 }?.let { " (e.g. ${ratePercent(it.ratePercent)} of ₹1,00,000 is ${ofLakh(it.ratePercent)} a month at level 1)" } ?: "") +
                        ". Your referrals' own income is never reduced." +
                        (o.ratesEffectiveFrom?.let { " Rates in force since ${formatDate(it)}." } ?: ""))
                }
            }
        }
        item { CommissionChart(view.monthly, o.online) }
        if (o.online) {
            item { Text("People you invited", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            val invited = view.members.filter { it.level == 1 }
            if (invited.isEmpty()) item { EmptyNote("No referrals yet. People who sign up with your link appear here.") }
            items(invited, key = { it.id }) { m -> MemberRow(m, invitedBy = null) }
            if (view.truncated) item { Hint("Showing the earliest people you invited.") }
        } else {
            item { Text("Your network", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(o.levels, key = { "level-" + it.level }) { l ->
                SectionCard(onClick = { openLevel(l.level) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Level ${l.level} · ${ratePercent(l.ratePercent)}", fontWeight = FontWeight.SemiBold)
                            Hint(if (l.level == 1) "Invited by you" else "Invited by level ${l.level - 1}")
                        }
                        Text("${l.members}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item { Text("Monthly earnings by level", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            if (view.monthly.isEmpty()) {
                item { Hint("Each month's commission appears here, split by level. It is added to your wallet with your referrals' returns.") }
            }
            items(view.monthly, key = { it.month + it.total.currency }) { m ->
                SectionCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMonth(m.month), fontWeight = FontWeight.SemiBold)
                        Text(formatMoney(m.total), fontWeight = FontWeight.SemiBold)
                    }
                    m.levels.forEachIndexed { i, amount -> if (amount.isPositive) Field("Level ${i + 1}", formatMoney(amount)) }
                }
            }
        }
    }
}

/** The sign-up link with the investor's code: shared through any app (WhatsApp, SMS, email), or copied. */
@Composable
private fun ShareCard(o: ReferralOverview) {
    val context = LocalContext.current
    val link = "$SITE_URL/register?ref=${o.code}"
    SectionCard("Your referral link") {
        o.referredBy?.let { Hint("You were referred by $it.") }
        CopyField("Link", link)
        CopyField("Code", o.code)
        Button(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Join me on SeaLease")
                    putExtra(Intent.EXTRA_TEXT, "Invest with SeaLease and receive returns every month. Sign up with my referral code ${o.code}: $link")
                }
                context.startActivity(Intent.createChooser(send, "Share your referral link"))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Share") }
    }
}

@Composable
private fun MemberRow(m: DownlineMember, invitedBy: String?) {
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.displayName, fontWeight = FontWeight.Medium)
                Hint(listOfNotNull(invitedBy?.let { "Invited by $it" }, m.joinedAt?.let { "Joined ${formatDate(it)}" }).joinToString(" · "))
            }
            Box(contentAlignment = Alignment.CenterEnd) {
                Text(if (m.earned.isEmpty()) "Not earned yet" else formatMoney(m.earned),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = if (m.earned.isEmpty()) FontWeight.Normal else FontWeight.SemiBold)
            }
        }
    }
}

/** The members of one level of a network investor's downline, who invited each, and what each earned them. */
@Composable
fun ReferralLevelScreen(api: SeaLeaseApi, level: Int, snackbar: SnackbarHostState) {
    val loader = rememberLoader("referral-level-$level") {
        coroutineScope {
            val overview = async { api.referralOverview() }
            val downline = async { api.downline() }
            overview.await() to downline.await()
        }
    }
    LoadedList(loader, snackbar) { (overview, downline) ->
        val rate = overview.levels.firstOrNull { it.level == level }?.ratePercent
        val names = downline.members.associate { it.id to it.displayName }
        val members = downline.members.filter { it.level == level }
        item {
            Text((if (level == 1) "People you invited." else "People invited by your level ${level - 1}.") +
                (rate?.let { " You earn ${ratePercent(it)} of what each invests, every month of its term." } ?: ""),
                style = MaterialTheme.typography.bodyMedium)
        }
        if (members.isEmpty()) item { EmptyNote("No members at this level yet. Members appear here as your network grows.") }
        items(members, key = { it.id }) { m -> MemberRow(m, invitedBy = m.parentId?.let { names[it] ?: "—" } ?: "you") }
        if (downline.truncated) item { Hint("Showing members among the earliest ${downline.members.size} in your network.") }
    }
}
