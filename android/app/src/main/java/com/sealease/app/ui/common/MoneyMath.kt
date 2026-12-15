package com.sealease.app.ui.common

import com.sealease.app.data.Money
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Money arithmetic in exact decimals, never binary floats. Amounts are decimal strings at the paisa ("50000.00").
 */

private fun Money.decimal(): BigDecimal = amount.toBigDecimalOrNull() ?: BigDecimal.ZERO

private fun money(value: BigDecimal, currency: String) = Money(value.setScale(2, RoundingMode.HALF_UP).toPlainString(), currency)

/** Amounts added up, in the first one's currency (or [currency] when there are none). */
fun sum(amounts: List<Money>, currency: String = "INR"): Money =
    money(amounts.fold(BigDecimal.ZERO) { total, m -> total + m.decimal() }, amounts.firstOrNull()?.currency ?: currency)

operator fun Money.times(n: Int): Money = money(decimal() * BigDecimal(n), currency)

operator fun Money.minus(other: Money): Money = money(decimal() - other.decimal(), currency)

operator fun Money.compareTo(other: Money): Int = decimal().compareTo(other.decimal())

val Money.isPositive: Boolean get() = decimal().signum() > 0

/** "15.00%", as the web app writes rates. */
fun formatPercent(value: Double, digits: Int = 2): String = "%.${digits}f%%".format(java.util.Locale.ROOT, value)

/** "1 year", "3 years". */
fun yearsLabel(years: Int): String = if (years == 1) "1 year" else "$years years"

/** "3 years" for whole years, otherwise "18 months". */
fun termLabel(months: Int): String = if (months % 12 == 0) yearsLabel(months / 12) else "$months months"

/**
 * Plan returns, worked out exactly as the backend does (ProductTerms.monthlyRent) and as the website shows them
 * (frontend features/plans/returns.ts):
 *   monthly rate  = annual % ÷ 12, rounded half-up to 8 decimal places
 *   monthly       = amount × monthly rate ÷ 100, rounded half-up to 4 decimals and then to the paisa
 *   over the term = monthly × 12 × tenure years
 * The amount invested is not paid back: the returns over the term are all an investor receives.
 */
data class PlanReturns(val amount: Money, val monthly: Money, val months: Int, val overTerm: Money)

fun planReturns(annualReturnPercent: Double, tenureYears: Int, amount: Money): PlanReturns {
    // The rate has at most 2 decimals; go through its string so 15.5 stays 15.5 and not 15.4999…
    val annual = BigDecimal(annualReturnPercent.toString()).setScale(2, RoundingMode.HALF_UP)
    val monthlyRate = annual.divide(BigDecimal(12), 8, RoundingMode.HALF_UP)
    val monthly = amount.decimal().multiply(monthlyRate).divide(BigDecimal(100), 4, RoundingMode.HALF_UP)
        .setScale(2, RoundingMode.HALF_UP)
    val months = tenureYears * 12
    return PlanReturns(
        amount = amount,
        monthly = money(monthly, amount.currency),
        months = months,
        overTerm = money(monthly * BigDecimal(months), amount.currency),
    )
}

/** The smallest amount a plan accepts: its minimum units at its unit price. */
fun minimumAmount(unitPrice: Money, minUnits: Int): Money = unitPrice * minUnits
