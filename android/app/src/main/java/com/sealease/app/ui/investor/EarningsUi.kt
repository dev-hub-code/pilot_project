package com.sealease.app.ui.investor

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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.EarningsSummary
import com.sealease.app.data.LeaseRent
import com.sealease.app.data.Money
import com.sealease.app.ui.account.OnboardingAccent
import com.sealease.app.ui.account.OnboardingBrand
import com.sealease.app.ui.account.OnboardingInk
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.isPositive
import kotlin.math.roundToInt

/** The top of Earnings: what the wallet holds, when it next grows, and what can be done with it. */
@Composable
internal fun WalletHeader(s: EarningsSummary, nextCredit: String, canWithdraw: Boolean, go: EarningsActions) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))),
) {
    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color.White.copy(alpha = 0.08f),
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp).size(96.dp))
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Wallet balance", style = MaterialTheme.typography.labelLarge, color = OnboardingAccent)
            Text(formatMoney(s.balances), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Color.White)
            Text(nextCredit, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
        }
        // What the balance is made of, when it is more than one thing.
        s.wallet.filter { it.amount.isPositive }.takeIf { it.size > 1 }?.chunked(2)?.forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { HeaderFigure(earningsBalanceLabel(it.balance), formatMoney(it.amount), Modifier.weight(1f)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (canWithdraw) HeaderButton("Withdraw", main = true, Modifier.weight(1f), go.withdrawals)
            HeaderButton("Statements", main = false, Modifier.weight(1f), go.statements)
        }
    }
}

/** What has been earned and withdrawn in all, a line each. */
@Composable
internal fun EarningsTotals(s: EarningsSummary, canWithdraw: Boolean, go: EarningsActions) = PlainCard {
    TotalRow(Icons.AutoMirrored.Filled.TrendingUp, "Returns received", "From your investments", s.rentPaid)
    // Plans pay returns only; capital shows only for units bought before that.
    if (s.capitalReturned.isNotEmpty() || s.leases.any { it.capitalTotal?.isPositive == true }) {
        RowDivider()
        TotalRow(Icons.Filled.Inventory2, "Capital returned", "From your investments", s.capitalReturned)
    }
    RowDivider()
    TotalRow(Icons.Filled.GroupAdd, "Referral earnings", "See them by month", s.referralEarned, go.referrals)
    RowDivider()
    TotalRow(Icons.Filled.AccountBalance, "Total withdrawn", if (canWithdraw) "See your withdrawals" else "Paid out to you", s.totalWithdrawn,
        go.withdrawals.takeIf { canWithdraw })
    if (s.withdrawalInProgress.isNotEmpty()) {
        RowDivider()
        TotalRow(Icons.Filled.Schedule, "Withdrawal in progress", "On its way to you", s.withdrawalInProgress)
    }
}

@Composable
private fun TotalRow(icon: ImageVector, label: String, note: String, amount: List<Money>, onClick: (() -> Unit)? = null) =
    ListRow(icon, label, note, onClick) { RowAmount(formatMoney(amount)) }

/** One investment's returns: what it pays a month, what it has paid so far, and how far its term is. */
@Composable
internal fun LeaseRow(lease: LeaseRent) {
    val percent = leasePercent(lease)
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(lease.productTitle ?: "Investment", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Hint("${formatMoney(lease.monthlyRent)} / month")
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatMoney(lease.rentCredited), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary)
                // Earning is the usual state: only a finished one is named.
                if (lease.status == "COMPLETED") StatusChip(if (exitedEarly(lease)) "Exited early" else "Completed", Tone.NEUTRAL) else Hint("received so far")
            }
        }
        LinearProgressIndicator(progress = { (percent / 100).toFloat() }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            trackColor = MaterialTheme.colorScheme.outlineVariant, drawStopIndicator = {})
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Hint("${percent.roundToInt()}% of term")
            Hint("${formatMoney(lease.totalRent)} in total")
        }
        Hint(leaseNote(lease))
    }
}
