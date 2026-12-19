package com.sealease.app.ui.investor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.EarlyExit
import com.sealease.app.data.Holding
import com.sealease.app.data.LeaseAgreement
import com.sealease.app.data.LeaseRent
import com.sealease.app.data.Money
import com.sealease.app.data.Portfolio
import com.sealease.app.ui.account.OnboardingAccent
import com.sealease.app.ui.account.OnboardingBrand
import com.sealease.app.ui.account.OnboardingButton
import com.sealease.app.ui.account.OnboardingInk
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.formatPercent
import com.sealease.app.ui.common.holdingStatusLabel
import com.sealease.app.ui.common.isPositive
import com.sealease.app.ui.common.termLabel
import com.sealease.app.ui.common.toneFor
import kotlin.math.roundToInt

/** What the running investments pay a month, added up per currency. */
internal fun monthlyIncome(holdings: List<Holding>): List<Money> =
    holdings.filter { it.status == "ACTIVE" }.mapNotNull { it.monthlyPayout ?: it.monthlyRent }.groupBy { it.currency }
        .map { (currency, amounts) -> Money(amounts.sumOf { it.amount.toBigDecimal() }.toPlainString(), currency) }

/** The top of Portfolio: the total invested, what it pays a month, the returns so far, and where to go next. */
@Composable
internal fun PortfolioHeader(portfolio: Portfolio, received: List<Money>, invest: () -> Unit, orders: () -> Unit) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))),
) {
    Icon(Icons.Filled.Inventory2, contentDescription = null, tint = Color.White.copy(alpha = 0.08f),
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp).size(96.dp))
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Total invested", style = MaterialTheme.typography.labelLarge, color = OnboardingAccent)
            Text(formatMoney(portfolio.totalsByCurrency), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Color.White)
            val active = portfolio.activeHoldings
            Text(if (active == 1) "1 running investment" else "$active running investments",
                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeaderFigure("Monthly income", formatMoney(monthlyIncome(portfolio.holdings)), Modifier.weight(1f))
            HeaderFigure("Returns received", formatMoney(received), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeaderButton("Invest more", main = true, Modifier.weight(1f), invest)
            HeaderButton("Orders", main = false, Modifier.weight(1f), orders)
        }
    }
}

/** A button on a dark header: the main one white, the others outlined. */
@Composable
internal fun HeaderButton(text: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    if (main) {
        Button(onClick = onClick, modifier = modifier.height(48.dp), shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = OnboardingInk)) {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier.height(48.dp), shape = shape,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** A figure on a dark header: its label above, on a lighter tile. */
@Composable
internal fun HeaderFigure(label: String, value: String, modifier: Modifier) = Column(
    modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.12f)).padding(12.dp).semantics(mergeDescendants = true) {},
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
}

/** One investment: its plan, what is invested and what it pays, how far its term is, and what can be done with it. */
@Composable
internal fun HoldingCard(
    h: Holding,
    lease: LeaseRent?,
    agreement: LeaseAgreement?,
    exit: EarlyExit?,
    openAgreement: () -> Unit,
    openPdf: () -> Unit,
    openEarlyExit: () -> Unit,
) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(h.productTitle ?: h.productCode ?: "Plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Hint("${formatPercent(h.monthlyRentPercent * 12)} a year · ${termLabel(h.tenureMonths)}")
            }
            StatusChip(holdingStatusLabel(h.status), toneFor(h.status))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardFigure("Invested", formatMoney(h.amount), Modifier.weight(1f))
            CardFigure("Paid monthly", formatMoney(h.monthlyPayout ?: h.monthlyRent), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
        }
        if (h.monthlyCapitalReturn?.isPositive == true) {
            Hint("${formatMoney(h.monthlyRent)} returns + ${formatMoney(h.monthlyCapitalReturn)} capital")
        }
        when {
            h.status == "AWAITING_ACCEPTANCE" ->
                Hint("Accept your investment agreement to start the term. Returns begin at the next full hour after you accept.")
            lease != null -> TermProgress(h, lease)
            h.leaseStartsOn != null && h.leaseEndsOn != null -> Hint("${formatDate(h.leaseStartsOn)} – ${formatDate(h.leaseEndsOn)}")
        }
        HoldingActions(h, agreement, exit, openAgreement, openPdf, openEarlyExit)
    }
}

@Composable
private fun CardFigure(label: String, value: String, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurface) =
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = color)
    }

/** The returns received so far, how much of the term has passed, and when it starts and ends. */
@Composable
private fun TermProgress(h: Holding, lease: LeaseRent) {
    val percent = leasePercent(lease)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Returns received", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row {
            Text(formatMoney(lease.rentCredited), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alignByBaseline())
            Text(" of ${formatMoney(lease.totalRent)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline())
        }
        LinearProgressIndicator(
            progress = { (percent / 100).toFloat() },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            drawStopIndicator = {},
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val small = MaterialTheme.typography.labelMedium
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Text(h.leaseStartsOn?.let { formatDate(it) }.orEmpty(), style = small, color = muted)
            Text("${percent.roundToInt()}% of term", style = small, color = muted)
            Text(h.leaseEndsOn?.let { formatDate(it) }.orEmpty(), style = small, color = muted)
        }
    }
}

/** The agreement and the early exit. What needs the investor's answer comes as the main button. */
@Composable
private fun HoldingActions(
    h: Holding,
    agreement: LeaseAgreement?,
    exit: EarlyExit?,
    openAgreement: () -> Unit,
    openPdf: () -> Unit,
    openEarlyExit: () -> Unit,
) {
    if (h.status == "AWAITING_ACCEPTANCE") {
        OnboardingButton("Accept agreement", onClick = openAgreement)
        return
    }
    if (h.status == "ACTIVE" && exit?.status == "OFFERED") OnboardingButton("Review settlement offer", onClick = openEarlyExit)
    if (h.status == "ACTIVE" && exit?.status == "REQUESTED") Hint("Early exit requested. Your returns are on hold.")
    val exitLabel = when {
        h.status == "ACTIVE" && exit?.status == "OFFERED" -> null
        h.status == "ACTIVE" && exit?.status == "REQUESTED" -> "View request"
        h.status == "ACTIVE" -> "Early exit"
        h.status == "EXITED" && exit != null -> "Exit details"
        else -> null
    }
    if (agreement == null && exitLabel == null) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (agreement != null) {
            OutlinedButton(onClick = openPdf, modifier = Modifier.weight(1.3f).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                Text("Agreement")
            }
        }
        if (exitLabel != null) {
            TextButton(onClick = openEarlyExit, modifier = Modifier.weight(1f).height(48.dp)) { Text(exitLabel) }
        }
    }
}
