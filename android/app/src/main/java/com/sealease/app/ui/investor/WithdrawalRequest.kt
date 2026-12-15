package com.sealease.app.ui.investor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import com.sealease.app.data.Money
import com.sealease.app.data.PayoutAccount
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.WalletBalance
import com.sealease.app.data.WithdrawalOverview
import com.sealease.app.data.WithdrawalQuote
import com.sealease.app.data.WithdrawalRequestBody
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.Step
import com.sealease.app.ui.common.Steps
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.compareTo
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.rememberLoader
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/** Wallet names, as on the web's withdrawals page. */
fun walletLabel(balance: String?): String = when (balance) {
    "RENT_BANK" -> "Returns wallet"
    "RENT_CASH" -> "Returns wallet (paid at office)"
    "REFERRAL" -> "Referral wallet"
    else -> "Wallet"
}

private val AMOUNT = Regex("^\\d{1,13}(\\.\\d{1,2})?$")

/**
 * An online investor's withdrawal, step by step: the wallet, the amount (quoted by the backend with charges and tax),
 * the verified bank account, then a review confirmed with the password. Nothing here is trusted: the backend works
 * the figures out again when the request is submitted. As the web's request form.
 */
@Composable
fun RequestWithdrawalScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, submitted: (String) -> Unit, addBankAccount: () -> Unit) {
    val loader = rememberLoader("withdrawal-request") { api.withdrawalOverview() }
    LoadedList(loader, snackbar) { overview ->
        val wallets = overview.wallets.filter { it.openWithdrawalId == null && it.available >= overview.minimum }
        when {
            !overview.canRequest -> item { Notice(Tone.NEUTRAL, "Your earnings are paid out when our team makes a withdrawal.") }
            wallets.isEmpty() -> item {
                EmptyNote("Nothing to withdraw right now. A wallet needs at least ${formatMoney(overview.minimum)} and no withdrawal already in progress.")
            }
            else -> item {
                RequestForm(api, overview, wallets, loader.busy, addBankAccount) { body, key, onError ->
                    loader.act(null, { api.requestWithdrawal(body, key) }, onDone = { submitted(it.id) }, onError = onError, reload = false)
                }
            }
        }
    }
}

@Composable
private fun RequestForm(
    api: SeaLeaseApi,
    overview: WithdrawalOverview,
    wallets: List<WalletBalance>,
    busy: Boolean,
    addBankAccount: () -> Unit,
    submit: (WithdrawalRequestBody, String, (ApiException) -> Unit) -> Unit,
) {
    val cash = overview.payoutMethod == "OFFICE_CASH"
    // One key per withdrawal meant: a double tap or a retry makes one withdrawal.
    val key = rememberSaveable { UUID.randomUUID().toString() }
    var step by rememberSaveable { mutableStateOf(0) }
    var balance by rememberSaveable { mutableStateOf(wallets.first().balance) }
    var amount by rememberSaveable { mutableStateOf("") }
    var accountId by rememberSaveable { mutableStateOf(overview.bankAccounts.firstOrNull { it.primary }?.id ?: overview.bankAccounts.firstOrNull()?.id) }
    var quote by remember { mutableStateOf<WithdrawalQuote?>(null) }
    var quoteError by remember { mutableStateOf<String?>(null) }
    var quoting by remember { mutableStateOf(false) }
    val wallet = wallets.firstOrNull { it.balance == balance } ?: wallets.first()
    val account = overview.bankAccounts.firstOrNull { it.id == accountId }

    // A fresh quote whenever the amount settles; a newer entry cancels the older request.
    LaunchedEffect(amount, balance) {
        quote = null
        quoteError = null
        if (amount.isBlank()) return@LaunchedEffect
        if (!AMOUNT.matches(amount.trim())) {
            quoteError = "Enter an amount in rupees, up to 2 decimals"
            return@LaunchedEffect
        }
        delay(350)
        quoting = true
        try {
            quote = api.withdrawalQuote(balance, amount.trim())
        } catch (e: ApiException) {
            quoteError = e.message ?: "Could not work out the amount. Try again."
        } finally {
            quoting = false
        }
    }
    val q = quote?.takeIf { it.balance == balance }

    // Wallet, amount, bank account (not for cash), review.
    val labels = if (cash) listOf("Wallet", "Amount", "Review") else listOf("Wallet", "Amount", "Bank account", "Review")
    val position = if (cash && step == 3) 2 else step
    SectionCard("Request a withdrawal") {
        Steps(labels.mapIndexed { i, label -> Step(label, done = i < position, current = i == position) })
        HorizontalDivider()
        when (step) {
            0 -> {
                Text("Which wallet do you want to withdraw from?", fontWeight = FontWeight.Medium)
                wallets.forEach { w ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = balance == w.balance, onClick = { balance = w.balance }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = balance == w.balance, onClick = null)
                        Text(walletLabel(w.balance), modifier = Modifier.weight(1f))
                        Text(formatMoney(w.available), fontWeight = FontWeight.SemiBold)
                    }
                }
                Button(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
            }
            1 -> {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' }.take(16) },
                    label = { Text("How much? (₹)") },
                    isError = quoteError != null || q?.problem != null,
                    supportingText = { Text(quoteError ?: q?.problem ?: "Available ${formatMoney(wallet.available)}. Minimum ${formatMoney(overview.minimum)}. Charges and tax are worked out by us.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25, 50, 75).forEach { pct ->
                        AssistChip(onClick = { amount = share(wallet.available, pct) }, label = { Text("$pct%") })
                    }
                    AssistChip(onClick = { amount = wallet.available.amount }, label = { Text("Max") })
                }
                if (quoting) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (q?.allowed == true) Breakdown(q, remaining = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { step = 0 }, modifier = Modifier.weight(1f)) { Text("Back") }
                    Button(onClick = { step = if (cash) 3 else 2 }, enabled = q?.allowed == true && !quoting, modifier = Modifier.weight(1f)) { Text("Continue") }
                }
            }
            2 -> {
                Text("Where should we pay it?", fontWeight = FontWeight.Medium)
                if (overview.bankAccounts.isEmpty()) {
                    Hint("You need a verified bank account.")
                    TextButton(onClick = addBankAccount) { Text("Add a bank account") }
                }
                overview.bankAccounts.forEach { a -> AccountOption(a, a.id == accountId) { accountId = a.id } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { step = 1 }, modifier = Modifier.weight(1f)) { Text("Back") }
                    Button(onClick = { step = 3 }, enabled = account != null, modifier = Modifier.weight(1f)) { Text("Continue") }
                }
            }
            else -> {
                val confirmed = q
                if (confirmed == null || !confirmed.allowed) {
                    // The quote went stale (the app was in the background): back to the amount.
                    Hint("Check the amount again.")
                    OutlinedButton(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) { Text("Back") }
                    return@SectionCard
                }
                Review(confirmed, wallet, cash, account, busy, back = { step = if (cash) 1 else 2 }) { password, onError ->
                    submit(WithdrawalRequestBody(balance, confirmed.amount.amount, if (cash) null else accountId, password), key, onError)
                }
            }
        }
    }
    SectionCard("Good to know") {
        val charges = listOfNotNull(
            overview.feeFlat.takeIf { it > 0 }?.let { formatMoney(Money(BigDecimal(it.toString()).setScale(2).toPlainString(), overview.currency)) },
            overview.feePercent.takeIf { it > 0 }?.let { "${BigDecimal(it.toString()).stripTrailingZeros().toPlainString()}%" },
        ).joinToString(" + ").ifEmpty { "None" }
        val tax = overview.taxPercent.takeIf { it > 0 }?.let { "${BigDecimal(it.toString()).stripTrailingZeros().toPlainString()}%" } ?: "None"
        Field("Charges", charges)
        Field("Tax withheld (TDS)", tax)
        Hint(overview.processingDays?.let { "Usually paid within $it working days of approval." } ?: "Reviewed by our finance team, then paid to your bank.")
        Hint("Confirmed with your password. You are notified at every step.")
    }
}

/** A share of what is available, rounded down to the paisa. */
private fun share(available: Money, pct: Int): String =
    (available.amount.toBigDecimalOrNull() ?: BigDecimal.ZERO).multiply(BigDecimal(pct)).divide(BigDecimal(100), 2, RoundingMode.DOWN).toPlainString()

@Composable
private fun Breakdown(q: WithdrawalQuote, remaining: Boolean) {
    Field("Amount withdrawn", formatMoney(q.amount))
    Field("Charges", "− ${formatMoney(q.fee)}")
    Field("Tax withheld (TDS)", "− ${formatMoney(q.tax)}")
    Field("You receive", formatMoney(q.net))
    if (remaining) Field("Left in wallet", formatMoney(q.remaining))
}

@Composable
private fun AccountOption(a: PayoutAccount, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text("${a.bankName ?: "Bank account"} ${a.accountMasked}", fontWeight = FontWeight.Medium)
            Hint(listOfNotNull(a.holderName, "Verified", "Primary".takeIf { a.primary }).joinToString(" · "))
        }
    }
}

@Composable
private fun Review(
    q: WithdrawalQuote,
    wallet: WalletBalance,
    cash: Boolean,
    account: PayoutAccount?,
    busy: Boolean,
    back: () -> Unit,
    submit: (String, (ApiException) -> Unit) -> Unit,
) {
    val password = rememberTextFieldState()
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(password.text) { errors = errors - "password" }
    BigFigure("You receive", formatMoney(q.net))
    Hint("from your ${walletLabel(wallet.balance).lowercase()} to " +
        if (cash) "cash at our office" else account?.let { "${it.bankName ?: "Bank account"} ${it.accountMasked}" } ?: "—")
    Breakdown(q, remaining = false)
    errors[""]?.let { Notice(Tone.DANGER, it) }
    OutlinedSecureTextField(
        state = password,
        label = { Text("Confirm with your password") },
        isError = errors["password"] != null,
        supportingText = errors["password"]?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
        Text("I confirm the amount and account are correct. The amount is held from my wallet until the withdrawal is paid, rejected or cancelled.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = back, modifier = Modifier.weight(1f)) { Text("Back") }
        Button(
            onClick = {
                if (password.text.isEmpty()) {
                    errors = mapOf("password" to "Enter your password to confirm")
                    return@Button
                }
                submit(password.text.toString()) { e -> errors = e.fieldErrors.ifEmpty { mapOf("" to e.message.orEmpty()) } }
            },
            enabled = confirmed && !busy,
            modifier = Modifier.weight(1f),
        ) { Text(if (busy) "Submitting…" else "Submit withdrawal") }
    }
}
