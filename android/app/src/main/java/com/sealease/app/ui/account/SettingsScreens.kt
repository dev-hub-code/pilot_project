package com.sealease.app.ui.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import com.sealease.app.data.Correction
import com.sealease.app.data.Country
import com.sealease.app.data.CreatePrivacyRequest
import com.sealease.app.data.Nominee
import com.sealease.app.data.PrivacyOverview
import com.sealease.app.data.PrivacyRequest
import com.sealease.app.alerts.PhoneAlertsNotice
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.ui.auth.ChangePasswordForm
import com.sealease.app.ui.common.BirthDateField
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.FormField
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Loader
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.PickerField
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.investor.SITE_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------------------------------------- notifications

/** Email and SMS alerts on or off; in-app notifications are always on. */
@Composable
fun NotificationSettingsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState) {
    val loader = rememberLoader("notification-settings") { api.profile() }
    LoadedList(loader, snackbar) { profile ->
        item { PhoneAlertsNotice() }
        item {
            SectionCard("Tell me about investments, earnings and withdrawals by") {
                var email by rememberSaveable { mutableStateOf(profile.emailNotifications) }
                var sms by rememberSaveable { mutableStateOf(profile.smsNotifications) }
                Toggle("Email", "Payment confirmations, monthly payouts, withdrawals and support replies.", email) { email = it }
                Toggle("SMS", "Short alerts to the phone number on your profile.", sms) { sms = it }
                Hint("Alerts in the app are always on. When the app is closed, your phone looks for new ones about every 15 minutes and rings.")
                Button(
                    onClick = { loader.act("Notification preferences saved.", { api.saveNotificationPreferences(email, sms) }) },
                    enabled = !loader.busy && (email != profile.emailNotifications || sms != profile.smsNotifications),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (loader.busy) "Saving…" else "Save preferences") }
            }
        }
    }
}

@Composable
private fun Toggle(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Hint(hint)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ------------------------------------------------------------------------------------------------- password

@Composable
fun PasswordScreen(api: SeaLeaseApi, session: Session, snackbar: SnackbarHostState, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    val loader = rememberLoader("password") { Unit }
    LoadedList(loader, snackbar) {
        item {
            SectionCard("Change your password") {
                ChangePasswordForm(api, session, forced = false, done = {
                    scope.launch { snackbar.showSnackbar("Password changed. You were signed out on your other devices.") }
                    done()
                })
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------- privacy

private data class PrivacyView(val overview: PrivacyOverview, val countries: List<Country>)

internal fun privacyRequestLabel(type: String) = when (type) {
    "CORRECTION" -> "Correct my details"
    "DELETION" -> "Delete my data"
    "CONSENT_WITHDRAWAL" -> "Consent withdrawn"
    "COMPLAINT" -> "Privacy complaint"
    else -> type
}

private fun requestStatus(status: String) = when (status) {
    "OPEN" -> "Open" to Tone.WARNING
    "COMPLETED" -> "Done" to Tone.SUCCESS
    "DECLINED" -> "Declined" to Tone.DANGER
    else -> "Cancelled" to Tone.NEUTRAL
}

private fun channelLabel(channel: String) = when (channel) {
    "EMAIL" -> "by email"
    "PHONE" -> "by phone"
    "LETTER" -> "by letter"
    else -> "in person"
}

/**
 * The investor's privacy rights, as the website's Settings › Privacy: their requests, a copy of their data, corrections
 * to fixed details, a nominee, consent, deletion and complaints.
 */
@Composable
fun PrivacyScreen(api: SeaLeaseApi, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val loader = rememberLoader("privacy") {
        coroutineScope {
            val overview = async { api.privacy() }
            val countries = async { runCatching { api.countries() }.getOrDefault(emptyList()) }
            PrivacyView(overview.await(), countries.await())
        }
    }
    var confirming by remember { mutableStateOf<String?>(null) }

    val saveExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = try {
                val bytes = api.privacyExport().second
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(target)?.use { it.write(bytes) } != null }
            } catch (_: ApiException) { false }
            snackbar.showSnackbar(if (saved) "Your data was saved." else "Could not save your data. Try again.")
        }
    }

    LoadedList(loader, snackbar) { view ->
        val o = view.overview
        val open = o.requests.filter { it.status == "OPEN" }.map { it.type }.toSet()
        if (o.requests.isNotEmpty()) {
            item { Text("Your requests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(o.requests, key = { it.id }) { r -> RequestCard(r, view.countries, loader, api) }
        }
        item {
            SectionCard("Download my data") {
                Hint("A file with the personal data we hold about you: your profile, verification, investments, payments, support messages and sign-ins. Identity and bank numbers show only their last four digits.")
                OutlinedButton(onClick = { saveExport.launch("SeaLease-my-data.json") }, modifier = Modifier.fillMaxWidth()) { Text("Download") }
            }
        }
        item {
            SectionCard("Correct my details") {
                Hint("Change your phone and address in Personal details. Your name, date of birth and nationality are fixed once saved, so tell us here if one is wrong. Fill in only what needs correcting.")
                if ("CORRECTION" in open) Waiting() else CorrectionForm(view.countries, loader, api)
            }
        }
        item {
            SectionCard("Nominee") {
                Hint("Someone who may use these privacy rights for you if you die or cannot do it yourself. This does not make them an heir to your investments.")
                NomineeForm(o.nominee, loader, api)
            }
        }
        o.consent.version?.let { version ->
            item {
                SectionCard("My consent") {
                    Hint(when {
                        o.consent.withdrawnAt != null -> "You withdrew your consent on ${formatDate(o.consent.withdrawnAt)}. You cannot make new investments. Agreements you already made carry on, and you can still withdraw your money."
                        o.consent.agreed -> "You agreed to our privacy notice on ${formatDate(o.consent.agreedAt)}. If you withdraw your consent, you cannot make new investments. Agreements you already made carry on, and we keep what the law makes us keep."
                        else -> "You have not agreed to our current privacy notice."
                    })
                    TextButton(onClick = { uri.openUri("$SITE_URL/privacy") }) { Text("Read the privacy notice") }
                    if (o.consent.agreed) {
                        OutlinedButton(onClick = { confirming = "consent" }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Withdraw my consent") }
                    } else {
                        Button(onClick = { loader.act("Thank you. Your consent is recorded.", { api.agreePrivacy(version) }) },
                            enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("I agree to the privacy notice") }
                    }
                }
            }
        }
        item {
            SectionCard("Delete my data") {
                Hint("Ask us to close your account and delete your personal data. You will no longer be able to sign in. We cannot do it while you have running investments or money in your account, and the law makes us keep some records for a time. Our answer will say what is kept and why.")
                if ("DELETION" in open) Waiting() else DetailsRequest("DELETION", "Anything we should know (optional)", "Ask to delete my data",
                    required = false, loader = loader, api = api, confirm = "Ask SeaLease to close your account and delete your personal data? Once done, you can no longer sign in.")
            }
        }
        item {
            SectionCard("Make a privacy complaint") {
                if ("COMPLAINT" in open) Waiting() else DetailsRequest("COMPLAINT", "What went wrong", "Send complaint",
                    required = true, loader = loader, api = api, confirm = null)
            }
        }
    }

    if (confirming == "consent") {
        ConfirmDialog(
            title = "Withdraw your consent?",
            text = "You will not be able to make new investments. Agreements you already made carry on, and you can still withdraw your money.",
            confirm = "Withdraw consent",
            onDismiss = { confirming = null },
            onConfirm = { confirming = null; loader.act("Your consent is withdrawn.", { api.withdrawConsent() }) },
        )
    }
}

@Composable
private fun Waiting() = Hint("We are working on your request. Its answer will show under “Your requests”.")

@Composable
private fun RequestCard(r: PrivacyRequest, countries: List<Country>, loader: Loader<*>, api: SeaLeaseApi) {
    var cancelling by remember { mutableStateOf(false) }
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(privacyRequestLabel(r.type), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            val (label, tone) = requestStatus(r.status)
            StatusChip(label, tone)
        }
        Hint(formatDate(r.createdAt) + if (r.status == "OPEN" && r.dueAt != null) " · answer due by ${formatDate(r.dueAt)}" else "")
        r.correction?.let { c ->
            Hint(listOfNotNull(
                c.firstName?.let { "First name: $it" }, c.lastName?.let { "Last name: $it" },
                c.dateOfBirth?.let { "Date of birth: ${formatDate(it)}" },
                c.nationality?.let { code -> "Nationality: ${countries.firstOrNull { it.code == code }?.name ?: code}" },
            ).joinToString(" · "))
        }
        r.channel?.let { Hint("Recorded by our staff after you asked ${channelLabel(it)}.") }
        r.details?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        r.response?.let { Notice(Tone.NEUTRAL, it) }
        if (r.status == "OPEN" && r.type != "CONSENT_WITHDRAWAL") {
            TextButton(onClick = { cancelling = true }, enabled = !loader.busy) { Text("Cancel request") }
        }
    }
    if (cancelling) {
        ConfirmDialog("Cancel this request?", "We will stop working on it. You can make a new one at any time.", "Cancel request",
            onDismiss = { cancelling = false },
            onConfirm = { cancelling = false; loader.act("Request cancelled.", { api.cancelPrivacyRequest(r.id) }) })
    }
}

@Composable
private fun CorrectionForm(countries: List<Country>, loader: Loader<*>, api: SeaLeaseApi) {
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    var birth by rememberSaveable { mutableStateOf<String?>(null) }
    var nationality by rememberSaveable { mutableStateOf<String?>(null) }
    var details by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    FormField(first, { first = it.take(100); errors = emptyMap() }, "Right first name", errors["firstName"])
    FormField(last, { last = it.take(100) }, "Right last name", errors["lastName"])
    BirthDateField(birth, { birth = it }, errors["dateOfBirth"])
    PickerField("Right nationality", countries.firstOrNull { it.code == nationality }?.name.orEmpty(), countries, { it.name },
        { nationality = it.code }, error = errors["nationality"])
    OutlinedTextField(details, { details = it.take(2000) }, label = { Text("Anything else (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
    Button(
        onClick = {
            if (first.isBlank() && last.isBlank() && birth == null && nationality == null) {
                errors = mapOf("firstName" to "Enter the right value for at least one detail")
                return@Button
            }
            val request = CreatePrivacyRequest("CORRECTION", details.trim().ifEmpty { null },
                Correction(first.trim().ifEmpty { null }, last.trim().ifEmpty { null }, birth, nationality))
            loader.act("Sent. We will answer within 90 days.", { api.createPrivacyRequest(request) },
                onDone = { first = ""; last = ""; birth = null; nationality = null; details = "" },
                onError = { e -> errors = e.fieldErrors.mapKeys { it.key.removePrefix("correction.") }.ifEmpty { mapOf("firstName" to e.message.orEmpty()) } })
        },
        enabled = !loader.busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Ask for a correction") }
}

@Composable
private fun NomineeForm(nominee: Nominee?, loader: Loader<*>, api: SeaLeaseApi) {
    var name by rememberSaveable(nominee) { mutableStateOf(nominee?.name.orEmpty()) }
    var relationship by rememberSaveable(nominee) { mutableStateOf(nominee?.relationship.orEmpty()) }
    var phone by rememberSaveable(nominee) { mutableStateOf(nominee?.phone.orEmpty()) }
    var email by rememberSaveable(nominee) { mutableStateOf(nominee?.email.orEmpty()) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var removing by remember { mutableStateOf(false) }
    FormField(name, { name = it.take(200); errors = errors - "name" }, "Their full name", errors["name"])
    FormField(relationship, { relationship = it.take(100); errors = errors - "relationship" }, "How they are related to you", errors["relationship"])
    FormField(phone, { phone = it.take(30); errors = errors - "phone" }, "Phone", errors["phone"], keyboard = KeyboardType.Phone)
    FormField(email, { email = it.trim().take(254); errors = errors - "email" }, "Email", errors["email"], keyboard = KeyboardType.Email)
    Hint("Give a phone number or an email address, or both.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                errors = buildMap {
                    if (name.isBlank()) put("name", "Enter their full name")
                    if (relationship.isBlank()) put("relationship", "Enter how they are related to you")
                    if (phone.isBlank() && email.isBlank()) put("phone", "Give a phone number or an email address")
                    if (email.isNotBlank() && !Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email)) put("email", "Enter a valid email address")
                }
                if (errors.isNotEmpty()) return@Button
                loader.act("Nominee saved.", { api.saveNominee(Nominee(name.trim(), relationship.trim(), phone.trim().ifEmpty { null }, email.ifEmpty { null })) },
                    onError = { e -> errors = e.fieldErrors.ifEmpty { mapOf("name" to e.message.orEmpty()) } })
            },
            enabled = !loader.busy,
            modifier = Modifier.weight(1f),
        ) { Text(if (nominee == null) "Save nominee" else "Update nominee") }
        if (nominee != null) OutlinedButton(onClick = { removing = true }, enabled = !loader.busy, modifier = Modifier.weight(1f)) { Text("Remove") }
    }
    if (removing) {
        ConfirmDialog("Remove your nominee?", "${nominee?.name} will no longer be able to use your privacy rights for you.", "Remove",
            onDismiss = { removing = false },
            onConfirm = { removing = false; loader.act("Nominee removed.", { api.removeNominee() }) })
    }
}

/** A request with only a free-text explanation: deletion (optional, confirmed first) or a complaint. */
@Composable
private fun DetailsRequest(type: String, label: String, button: String, required: Boolean, loader: Loader<*>, api: SeaLeaseApi, confirm: String?) {
    var details by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    fun send() = loader.act("Sent. We will answer within 90 days.",
        { api.createPrivacyRequest(CreatePrivacyRequest(type, details.trim().ifEmpty { null })) },
        onDone = { details = "" }, onError = { e -> error = e.fieldErrors["details"] ?: e.message })
    OutlinedTextField(details, { details = it.take(2000); error = null }, label = { Text(label) }, minLines = 3,
        isError = error != null, supportingText = error?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth())
    HorizontalDivider()
    OutlinedButton(
        onClick = {
            if (required && details.isBlank()) error = "Tell us what went wrong"
            else if (confirm != null) confirming = true
            else send()
        },
        enabled = !loader.busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(button) }
    if (confirming && confirm != null) {
        ConfirmDialog(button + "?", confirm, button, onDismiss = { confirming = false }, onConfirm = { confirming = false; send() })
    }
}
