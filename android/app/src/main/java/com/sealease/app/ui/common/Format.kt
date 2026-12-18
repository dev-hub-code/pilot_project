package com.sealease.app.ui.common

import com.sealease.app.data.Money
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Currency
import java.util.Locale

private val IN = Locale.forLanguageTag("en-IN")
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", IN)
private val DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", IN)

/** "₹1,25,000.00", grouped the Indian way like the web app. */
fun formatMoney(money: Money?): String {
    if (money == null) return "—"
    val format = NumberFormat.getCurrencyInstance(IN)
    try {
        format.currency = Currency.getInstance(money.currency)
    } catch (_: IllegalArgumentException) {
        // Unknown currency code: keep rupees' formatting.
    }
    return runCatching { format.format(BigDecimal(money.amount)) }.getOrDefault("${money.currency} ${money.amount}")
}

/** "₹25,00,000": without the paise when there are none, for the dashboard's large figures. */
fun formatRupees(money: Money): String = formatMoney(money).removeSuffix(".00")

/** Several currencies on one line; zero in rupees when there is nothing. */
fun formatMoney(amounts: List<Money>): String =
    if (amounts.isEmpty()) formatMoney(Money("0", "INR")) else amounts.joinToString(" + ") { formatMoney(it) }

private fun instant(iso: String): Instant? =
    runCatching { Instant.parse(iso) }.recoverCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull()

fun formatDateTime(iso: String?): String =
    iso?.let(::instant)?.atZone(ZoneId.systemDefault())?.format(DATE_TIME) ?: iso.orEmpty()

/** A date ("2026-12-15") or the date of a timestamp. */
fun formatDate(iso: String?): String {
    if (iso == null) return "—"
    try {
        return LocalDate.parse(iso).format(DATE)
    } catch (_: DateTimeParseException) {
        // A timestamp, not a date.
    }
    return instant(iso)?.atZone(ZoneId.systemDefault())?.format(DATE) ?: iso
}

/** "just now", "5 min ago", "3 h ago", "2 d ago", then the date. Same steps as the web app's bell. */
fun formatAgo(iso: String?, now: Instant = Instant.now()): String {
    val then = iso?.let(::instant) ?: return ""
    val minutes = Duration.between(then, now).toMinutes()
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} h ago"
        minutes < 7 * 24 * 60 -> "${minutes / (24 * 60)} d ago"
        else -> formatDate(iso)
    }
}

/** "UNDER_REVIEW" → "Under review". */
fun humanize(code: String?): String =
    code.orEmpty().lowercase().replace('_', ' ').replaceFirstChar { it.titlecase(IN) }

/** Withdrawal status wording, from frontend features/withdrawals/labels.ts. */
fun withdrawalStatusLabel(status: String, infoRequested: Boolean = false): String {
    if (status == "ON_HOLD" && infoRequested) return "Information needed"
    return when (status) {
        "PENDING_APPROVAL" -> "Under review"
        "BATCHED" -> "Payment initiated"
        "PROCESSING" -> "Payment pending"
        "FAILED" -> "Payment failed"
        "RETURNED" -> "Returned to balance"
        else -> humanize(status)
    }
}

enum class Tone { NEUTRAL, WARNING, SUCCESS, DANGER }

fun toneFor(status: String): Tone = when (status) {
    "APPROVED", "PAID", "ACTIVE", "VERIFIED", "RESOLVED", "CLOSED", "MATURED", "COMPLETED", "CONFIRMED", "SUCCEEDED",
    "OPEN" -> Tone.SUCCESS
    "UNDER_REVIEW", "ON_HOLD", "PENDING_APPROVAL", "PROCESSING", "PENDING", "WAITING_ON_CUSTOMER",
    "WAITING_ON_INTERNAL", "IN_PROGRESS", "PENDING_PAYMENT", "AWAITING_ACCEPTANCE" -> Tone.WARNING
    "FAILED", "REJECTED", "ESCALATED", "REFUND_REQUIRED" -> Tone.DANGER
    else -> Tone.NEUTRAL
}

// ---------- Orders and payments: wording from frontend features/orders/labels.ts ----------

fun orderStatusLabel(status: String): String = when (status) {
    "PENDING_PAYMENT" -> "Awaiting payment"
    else -> humanize(status)
}

fun paymentMethodLabel(method: String): String = when (method) {
    "BANK_TRANSFER" -> "Bank payment"
    "OFFICE_CASH" -> "Cash"
    "CARD" -> "Card"
    "GATEWAY" -> "Online payment"
    "VIRTUAL_ACCOUNT" -> "Bank transfer"
    "WALLET" -> "Available balance"
    else -> humanize(method)
}

fun depositModeLabel(mode: String): String = when (mode) {
    "ONLINE" -> "Online transfer"
    "CHEQUE" -> "Cheque"
    "CASH_DEPOSIT" -> "Cash deposit"
    else -> humanize(mode)
}

/** What the investor's reference is called for each way of paying. */
fun depositReferenceLabel(mode: String): String = when (mode) {
    "CHEQUE" -> "Cheque number"
    "CASH_DEPOSIT" -> "Deposit receipt number"
    else -> "Transaction ID (UTR)"
}

fun depositModeHint(mode: String): String = when (mode) {
    "CHEQUE" -> "Write the payment reference on the back of the cheque. Cheques take a few days to clear."
    else -> "NEFT, RTGS, IMPS or UPI. The transaction ID is on your bank's confirmation."
}

/** Holding status wording, from frontend features/orders/holding-card.tsx. */
fun holdingStatusLabel(status: String): String = when (status) {
    "AWAITING_ACCEPTANCE" -> "Accept agreement"
    "ACTIVE" -> "Running"
    "MATURED" -> "Term completed"
    "EXITED" -> "Exited early"
    else -> humanize(status)
}

/** Early exit wording, from frontend features/early-exit/labels.ts. */
fun earlyExitStatusLabel(status: String): String = when (status) {
    "REQUESTED" -> "Early exit requested"
    "OFFERED" -> "Settlement offered"
    "ACCEPTED" -> "Exited"
    "DECLINED" -> "Declined"
    "REJECTED" -> "Turned down"
    else -> humanize(status)
}

fun earlyExitTone(status: String): Tone = when (status) {
    "REQUESTED", "OFFERED" -> Tone.WARNING
    "REJECTED" -> Tone.DANGER
    else -> Tone.NEUTRAL
}

/** A plan's return as its investors read it, e.g. "2.00%" and "a month". */
data class PlanRate(val value: String, val per: String)

/**
 * Network plans by the month, online plans by the year, as the web's features/plans/rate.ts. Plans store the yearly
 * rate; a month is a twelfth of it, shown to 2 decimals or, when that would round, up to 4 ("2.0833%").
 */
fun planRate(annualReturnPercent: Double, audience: String?): PlanRate {
    if (audience != "NETWORK") return PlanRate(formatPercent(annualReturnPercent), "a year")
    val monthly = BigDecimal(annualReturnPercent.toString()).divide(BigDecimal(12), 4, java.math.RoundingMode.HALF_UP)
    val value = if (monthly.setScale(2, java.math.RoundingMode.HALF_UP).compareTo(monthly) == 0) monthly.setScale(2).toPlainString()
        else monthly.stripTrailingZeros().toPlainString()
    return PlanRate("$value%", "a month")
}

fun planStatusLabel(status: String): String = when (status) {
    "CLOSED" -> "Closed to new investors"
    else -> humanize(status)
}
