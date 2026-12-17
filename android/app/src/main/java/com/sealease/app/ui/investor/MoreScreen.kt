package com.sealease.app.ui.investor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.SectionCard

class MoreActions(
    val withdrawals: () -> Unit,
    val earnings: () -> Unit,
    val orders: () -> Unit,
    val statements: () -> Unit,
    val referrals: () -> Unit,
    val account: () -> Unit,
    val support: () -> Unit,
)

/** Everything without a tab of its own. */
@Composable
fun MoreScreen(open: MoreActions) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Links("Your money", listOf(
            Triple("Withdrawals", "Your wallet, and money paid out to you", open.withdrawals),
            Triple("Earnings", "The returns of each investment", open.earnings),
            Triple("Orders", "Your orders, payments and invoices", open.orders),
            Triple("Statements", "Your withdrawals for any period, as PDF or CSV", open.statements),
            Triple("Referrals", "Your referral link and commission", open.referrals),
        ))
        Links("Account and help", listOf(
            Triple("Account", "Your details, verification, bank accounts and settings", open.account),
            Triple("Help & support", "Help articles, and questions to our support team", open.support),
        ))
    }
}

@Composable
private fun Links(title: String, links: List<Triple<String, String, () -> Unit>>) = SectionCard(title) {
    links.forEachIndexed { i, (name, hint, onClick) ->
        if (i > 0) HorizontalDivider()
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
            Text(name, fontWeight = FontWeight.Medium)
            Hint(hint)
        }
    }
}
