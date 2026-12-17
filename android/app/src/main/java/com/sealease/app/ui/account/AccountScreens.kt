package com.sealease.app.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.sealease.app.data.AddBankAccountRequest
import com.sealease.app.data.Address
import com.sealease.app.data.ApiException
import com.sealease.app.data.BankAccount
import com.sealease.app.data.City
import com.sealease.app.data.Country
import com.sealease.app.data.CurrentUser
import com.sealease.app.data.IfscLookup
import com.sealease.app.data.KycDocumentKind
import com.sealease.app.data.KycSubmission
import com.sealease.app.data.Profile
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.data.StateRegion
import com.sealease.app.data.UpdateProfileRequest
import com.sealease.app.ui.common.BirthDateField
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.FormField
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.ImageField
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.PickedImage
import com.sealease.app.ui.common.PickerField
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Step
import com.sealease.app.ui.common.Steps
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.humanize
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.toneFor
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Nationality, address country and phone country when none is chosen. */
private const val DEFAULT_COUNTRY = "IN"
private const val CURRENCY = "INR"

/** Identity verification has been sent (or approved): what account setup needs before a bank account. */
private fun identitySubmitted(kycStatus: String?) = kycStatus == "PENDING" || kycStatus == "APPROVED"

// ------------------------------------------------------------------------------------------------- account hub

class AccountActions(
    val email: () -> Unit,
    val personal: () -> Unit,
    val verification: () -> Unit,
    val bankAccounts: () -> Unit,
    val earnings: () -> Unit,
    val statements: () -> Unit,
    val referrals: () -> Unit,
    val support: () -> Unit,
    val notifications: () -> Unit,
    val password: () -> Unit,
    val security: () -> Unit,
    val privacy: () -> Unit,
    val signOut: () -> Unit,
)

private data class AccountView(val profile: Profile, val bankAccounts: List<BankAccount>)

/**
 * The investor's account: who they are, and account setup in order (email, personal details, identity, a bank
 * account), each step opening its screen. As the web's onboarding steps and profile pages.
 */
@Composable
fun AccountScreen(api: SeaLeaseApi, user: CurrentUser, snackbar: SnackbarHostState, open: AccountActions) {
    val loader = rememberLoader("account") {
        coroutineScope {
            val profile = async { api.profile() }
            val banks = async { runCatching { api.bankAccounts() }.getOrDefault(emptyList()) }
            AccountView(profile.await(), banks.await())
        }
    }
    RefreshOnResume(loader)
    LoadedList(loader, snackbar) { view ->
        val p = view.profile
        val emailDone = user.emailVerified
        val personalDone = p.missingPersonalDetails.isEmpty()
        val identityDone = identitySubmitted(p.kycStatus)
        val bankDone = view.bankAccounts.isNotEmpty()
        item {
            SectionCard {
                Text(p.fullName.ifEmpty { user.displayName }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Hint(listOfNotNull(p.userCode, p.email).joinToString(" · "))
            }
        }
        if (!(emailDone && personalDone && identityDone && bankDone)) {
            item {
                SectionCard("Account setup") {
                    val current = listOf(emailDone, personalDone, identityDone, bankDone).indexOfFirst { !it }
                    Steps(listOf(
                        Step("Confirm your email address", emailDone, current == 0),
                        Step("Personal details", personalDone, current == 1),
                        Step("Verify your identity", identityDone, current == 2),
                        Step("Add a bank account", bankDone, current == 3),
                    ))
                    Button(
                        onClick = listOf(open.email, open.personal, open.verification, open.bankAccounts)[current.coerceAtLeast(0)],
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Continue account setup") }
                }
            }
        }
        item {
            SectionCard(onClick = open.email) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Email address", fontWeight = FontWeight.SemiBold)
                    StatusChip(if (emailDone) "Confirmed" else "Not confirmed", if (emailDone) Tone.SUCCESS else Tone.WARNING)
                }
                Hint(p.email)
            }
        }
        item {
            SectionCard(onClick = open.personal) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Personal details", fontWeight = FontWeight.SemiBold)
                    StatusChip(if (personalDone) "Complete" else "Incomplete", if (personalDone) Tone.SUCCESS else Tone.WARNING)
                }
                Hint(if (personalDone) "Phone, date of birth, nationality and address" else "Still needed: ${p.missingPersonalDetails.joinToString(", ")}")
            }
        }
        item {
            SectionCard(onClick = open.verification) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Identity verification", fontWeight = FontWeight.SemiBold)
                    StatusChip(kycLabel(p.kycStatus), toneFor(p.kycStatus.orEmpty()))
                }
                Hint("Aadhaar, PAN and signature")
            }
        }
        item {
            SectionCard(onClick = open.bankAccounts) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Bank accounts", fontWeight = FontWeight.SemiBold)
                    val verified = view.bankAccounts.count { it.verified }
                    StatusChip(if (verified > 0) "$verified verified" else if (bankDone) "Being verified" else "None yet",
                        if (verified > 0) Tone.SUCCESS else Tone.WARNING)
                }
                Hint("Where withdrawals are paid")
            }
        }
        item {
            SectionCard("Earnings and reports") {
                listOf(
                    Triple("Earnings", "Your wallet and the returns of each investment", open.earnings),
                    Triple("Statements", "Your withdrawals for any period, as PDF or CSV", open.statements),
                    Triple("Referrals", "Your referral link and commission", open.referrals),
                ).forEachIndexed { i, (title, hint, onClick) ->
                    if (i > 0) HorizontalDivider()
                    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
                        Text(title, fontWeight = FontWeight.Medium)
                        Hint(hint)
                    }
                }
            }
        }
        item {
            SectionCard("Help and settings") {
                listOf(
                    Triple("Help & support", "Help articles, and questions to our support team", open.support),
                    Triple("Notifications", "Email and SMS alerts", open.notifications),
                    Triple("Password", "Change your password", open.password),
                    Triple("Security", "Two-step sign-in", open.security),
                    Triple("Privacy", "Your data, nominee, consent and requests", open.privacy),
                ).forEachIndexed { i, (title, hint, onClick) ->
                    if (i > 0) HorizontalDivider()
                    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
                        Text(title, fontWeight = FontWeight.Medium)
                        Hint(hint)
                    }
                }
            }
        }
        item { AppVersionCard(snackbar) }
        item { OutlinedButton(onClick = open.signOut, modifier = Modifier.fillMaxWidth()) { Text("Sign out") } }
    }
}

private fun kycLabel(status: String?) = when (status) {
    "APPROVED" -> "Verified"
    "PENDING" -> "Under review"
    "REJECTED" -> "Not approved"
    null, "", "NOT_STARTED", "NONE" -> "Not started"
    else -> humanize(status)
}

// ------------------------------------------------------------------------------------------------- email

/**
 * Confirms the email address with the 6-digit code from the email (or a new email). The other setup steps wait for it.
 */
@Composable
fun EmailScreen(api: SeaLeaseApi, session: Session, user: CurrentUser, snackbar: SnackbarHostState, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val loader = rememberLoader("email") { user.email }
    LoadedList(loader, snackbar) { email ->
        if (user.emailVerified) {
            item { Notice(Tone.SUCCESS, "$email is confirmed.") }
            return@LoadedList
        }
        item {
            SectionCard("Confirm your email address") {
                Text("We sent a 6-digit code to $email. Enter it below, or open the link in that email. Identity verification and bank accounts open once your email address is confirmed.",
                    style = MaterialTheme.typography.bodyMedium)
                FormField(code, { code = it.filter(Char::isDigit).take(6); error = null }, "6-digit code", error = error, keyboard = KeyboardType.NumberPassword)
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                api.verifyEmailCode(email, code)
                                session.refreshUser()
                                snackbar.showSnackbar("Your email address is confirmed.")
                                done()
                            } catch (e: ApiException) {
                                error = e.fieldErrors["code"] ?: e.message
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = code.length == 6 && !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy) "Confirming…" else "Confirm") }
            }
        }
        item {
            SectionCard {
                Hint("Nothing arrived, or the code expired? Check your spam folder, or send a new email.")
                OutlinedButton(
                    onClick = {
                        busy = true
                        scope.launch {
                            val sent = try { api.resendVerification(email); true } catch (_: ApiException) { false }
                            busy = false
                            snackbar.showSnackbar(if (sent) "A new email is on its way to $email." else "Could not send the email. Try again in a minute.")
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Send a new email") }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------- personal details

private data class ProfileView(val profile: Profile, val countries: List<Country>)

/** The investor's phone, date of birth, nationality and address. Name, birth date and nationality are fixed once saved. */
@Composable
fun PersonalDetailsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, next: () -> Unit) {
    val loader = rememberLoader("personal") {
        coroutineScope {
            val profile = async { api.profile() }
            val countries = async { api.countries() }
            ProfileView(profile.await(), countries.await())
        }
    }
    LoadedList(loader, snackbar) { view -> item { ProfileForm(api, view, loader.busy, next, save = { request, onError ->
        loader.act("Profile saved.", { api.updateProfile(request) }, onError = onError)
    }) } }
}

@Composable
private fun ProfileForm(
    api: SeaLeaseApi,
    view: ProfileView,
    busy: Boolean,
    next: () -> Unit,
    save: (UpdateProfileRequest, (ApiException) -> Unit) -> Unit,
) {
    val p = view.profile
    val countries = view.countries
    fun countryName(code: String?) = countries.firstOrNull { it.code == code }?.name ?: code.orEmpty()

    var phoneCountry by rememberSaveable { mutableStateOf(p.phoneCountry ?: DEFAULT_COUNTRY) }
    val dial = countries.firstOrNull { it.code == phoneCountry }?.phoneCode?.let { if (it.startsWith("+")) it else "+$it" }
    var phone by rememberSaveable { mutableStateOf(nationalNumber(p.phone, dial)) }
    var birth by rememberSaveable { mutableStateOf(p.dateOfBirth) }
    var nationality by rememberSaveable { mutableStateOf(p.nationality ?: DEFAULT_COUNTRY) }
    var line1 by rememberSaveable { mutableStateOf(p.address.line1.orEmpty()) }
    var line2 by rememberSaveable { mutableStateOf(p.address.line2.orEmpty()) }
    var country by rememberSaveable { mutableStateOf(p.address.country ?: DEFAULT_COUNTRY) }
    var stateRegion by rememberSaveable { mutableStateOf(p.address.stateRegion.orEmpty()) }
    var city by rememberSaveable { mutableStateOf(p.address.city.orEmpty()) }
    var postal by rememberSaveable { mutableStateOf(p.address.postalCode.orEmpty()) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    // Country → its states → the chosen state's cities. A country or state with none listed is typed instead.
    var states by remember { mutableStateOf<List<StateRegion>?>(null) }
    var cities by remember { mutableStateOf<List<City>?>(null) }
    LaunchedEffect(country) { states = runCatching { api.states(country) }.getOrNull() }
    val stateId = states?.firstOrNull { it.name.equals(stateRegion.trim(), ignoreCase = true) }?.id
    LaunchedEffect(stateId) { cities = stateId?.let { id -> runCatching { api.cities(id) }.getOrNull() } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Personal") {
            Field("Name", p.fullName)
            Field("Email", p.email)
            if (p.dateOfBirth != null) Field("Date of birth", formatDate(p.dateOfBirth))
            else BirthDateField(birth, { birth = it; errors = errors - "dateOfBirth" }, errors["dateOfBirth"])
            if (p.nationality != null) Field("Nationality", countryName(p.nationality))
            else PickerField("Nationality", countryName(nationality), countries, { it.name }, { nationality = it.code }, error = errors["nationality"])
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                PickerField("Code", dial ?: phoneCountry, countries, { "${it.name} (${it.phoneCode?.let { c -> if (c.startsWith("+")) c else "+$c" } ?: ""})" },
                    { phoneCountry = it.code }, modifier = Modifier.weight(0.38f))
                FormField(phone, { phone = it.filter { c -> c.isDigit() || c == ' ' }.take(20); errors = errors - "phone" }, "Mobile phone",
                    error = errors["phone"], keyboard = KeyboardType.Phone, modifier = Modifier.weight(0.62f))
            }
            Hint("Your name is as given at registration, and your date of birth and nationality cannot be changed once saved. If one is wrong, ask us to correct it.")
        }
        SectionCard("Address") {
            FormField(line1, { line1 = it.take(200); errors = errors - "line1" }, "Address line 1", error = errors["line1"])
            FormField(line2, { line2 = it.take(200) }, "Address line 2 (optional)")
            PickerField("Country", countryName(country), countries, { it.name }, {
                if (it.code != country) { country = it.code; stateRegion = ""; city = "" }
            }, error = errors["country"])
            val stateList = states
            if (stateList.isNullOrEmpty()) {
                FormField(stateRegion, { stateRegion = it.take(100); errors = errors - "stateRegion" }, "State", error = errors["stateRegion"])
            } else {
                PickerField("State", stateRegion, stateList, { it.name }, { if (it.name != stateRegion) { stateRegion = it.name; city = "" } },
                    error = errors["stateRegion"])
            }
            val cityList = cities
            if (cityList.isNullOrEmpty()) {
                FormField(city, { city = it.take(100); errors = errors - "city" }, "City", error = errors["city"])
            } else {
                // Listed cities, plus typing one that is not listed.
                val listed = cityList.any { it.name.equals(city, ignoreCase = true) }
                var typing by rememberSaveable(stateId) { mutableStateOf(city.isNotBlank() && !listed) }
                if (typing) {
                    FormField(city, { city = it.take(100); errors = errors - "city" }, "City", error = errors["city"])
                    TextButton(onClick = { typing = false; city = "" }) { Text("Choose from the list") }
                } else {
                    PickerField("City", city, cityList + City(-1, OTHER_CITY), { it.name }, {
                        if (it.id == -1) { typing = true; city = "" } else city = it.name
                        errors = errors - "city"
                    }, error = errors["city"])
                }
            }
            FormField(postal, { postal = it.filter(Char::isDigit).take(6); errors = errors - "postalCode" }, "Postal code",
                error = errors["postalCode"], keyboard = KeyboardType.Number)
        }
        Button(
            onClick = {
                val problems = buildMap {
                    if (line1.isBlank()) put("line1", "Enter the first line of your address")
                    if (city.isBlank()) put("city", "Enter your city")
                    if (stateRegion.isBlank()) put("stateRegion", "Enter your state")
                    if (!Regex("^\\d{6}$").matches(postal)) put("postalCode", "Enter a 6-digit postal code, numbers only")
                }
                errors = problems
                if (problems.isNotEmpty()) return@Button
                save(UpdateProfileRequest(
                    firstName = p.firstName, lastName = p.lastName,
                    phone = phone.filter(Char::isDigit).ifEmpty { null }, phoneCountry = phoneCountry,
                    dateOfBirth = p.dateOfBirth ?: birth,
                    // Once saved, nationality is fixed: send nothing so the saved one is kept.
                    nationality = if (p.nationality == null) nationality else null,
                    address = Address(line1.trim(), line2.trim().ifEmpty { null }, city.trim(), stateRegion.trim(), postal, country),
                )) { e ->
                    // "address.city" is the form's "city"; a number already in use is the phone's.
                    errors = e.fieldErrors.mapKeys { it.key.removePrefix("address.") }
                        .let { if (e.message?.contains("mobile number is already registered") == true) it + ("phone" to e.message!!) else it }
                        .ifEmpty { mapOf("line1" to e.message.orEmpty()) }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Saving…" else "Save profile") }
        if (p.missingPersonalDetails.isEmpty() && !identitySubmitted(p.kycStatus)) {
            OutlinedButton(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Next: verify your identity") }
        } else if (p.missingPersonalDetails.isNotEmpty()) {
            Hint("To continue setting up your account, add your ${p.missingPersonalDetails.joinToString(", ")}.")
        }
    }
}

private const val OTHER_CITY = "Not listed: type it"

/** "+919876543210" with dial code "+91" → "9876543210"; anything else as it is. */
internal fun nationalNumber(stored: String?, dial: String?): String {
    if (stored.isNullOrBlank()) return ""
    return if (dial != null && stored.startsWith(dial)) stored.removePrefix(dial) else stored.removePrefix("+")
}

// ------------------------------------------------------------------------------------------------- identity

private data class KycView(val submission: KycSubmission?, val profile: Profile)

/** "234567890124" → "2345 6789 0124", as printed on the card. */
internal fun formatAadhaar(digits: String?): String = digits?.chunked(4)?.joinToString(" ") ?: "—"

/**
 * Shows the typed digits grouped in fours while the field itself holds only the digits. Putting the spaces into
 * the field's value instead leaves the cursor behind each inserted space, so later digits land out of order.
 */
internal object AadhaarGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(AnnotatedString(formatAadhaar(text.text)), object : OffsetMapping {
            // A space follows every fourth digit, so digit offset n sits after (n - 1) / 4 spaces.
            override fun originalToTransformed(offset: Int): Int = if (offset == 0) 0 else offset + (offset - 1) / 4
            override fun transformedToOriginal(offset: Int): Int = (offset - offset / 5).coerceIn(0, text.length)
        })
}

/**
 * Identity verification: Aadhaar with its number, PAN with its number, and a signature, uploaded together or at
 * different times; reviewed once all three are in, and replaceable until we decide. As the web's /profile/verification.
 */
@Composable
fun VerificationScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, openPersonal: () -> Unit, next: () -> Unit) {
    val loader = rememberLoader("verification") {
        coroutineScope {
            val kyc = async { api.myKyc() }
            val profile = async { api.profile() }
            KycView(kyc.await(), profile.await())
        }
    }
    var submittedForReview by remember { mutableStateOf(false) }
    LoadedList(loader, snackbar) { view ->
        val latest = view.submission
        val draft = latest?.takeIf { it.status == "DRAFT" }
        val reviewed = latest?.takeIf { it.status != "DRAFT" }
        // Until we decide, a wrong document can still be replaced; not in older submissions with a single identity document.
        val correctable = latest?.takeIf { it.status == "PENDING" && it.aadhaarNumber != null && it.panNumber != null }
        val canUpload = latest == null || latest.status == "REJECTED" || draft != null || correctable != null
        val held = draft ?: correctable
        val hasSignature = correctable != null || draft?.documents?.any { it.purpose == "KYC_SIGNATURE" } == true
        val hasAadhaar = correctable != null || hasAadhaarCard(draft)
        val stillNeeded = listOfNotNull("Aadhaar".takeIf { !hasAadhaar }, "PAN".takeIf { draft?.panNumber == null },
            "signature".takeIf { !hasSignature })
        val missing = view.profile.missingPersonalDetails

        if (reviewed != null) {
            item {
                val (title, text, tone) = when (reviewed.status) {
                    "APPROVED" -> Triple("Your identity is verified",
                        reviewed.reviewedAt?.let { "Verified on ${formatDateTime(it)}." } ?: "You can invest and withdraw.", Tone.SUCCESS)
                    "REJECTED" -> Triple("Not approved", "${reviewed.rejectionReason}. Please upload your documents again with the issue corrected.", Tone.DANGER)
                    else -> Triple("Under review", "We are reviewing your Aadhaar, PAN and signature. This usually takes one to two business days.", Tone.WARNING)
                }
                Notice(tone) {
                    Text(title, fontWeight = FontWeight.SemiBold)
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                SectionCard {
                    Field("Full name", reviewed.name)
                    Field("Date of birth", reviewed.dateOfBirth?.let(::formatDate))
                    Field("Nationality", reviewed.nationality)
                    Field("Aadhaar number", reviewed.aadhaarNumber?.let(::formatAadhaar))
                    Field("PAN", reviewed.panNumber)
                    Field("Submitted on", reviewed.submittedAt?.let(::formatDateTime))
                    Field(if (reviewed.status == "APPROVED") "Verified on" else "Reviewed on", reviewed.reviewedAt?.let(::formatDateTime))
                }
            }
            if (reviewed.status == "PENDING" || submittedForReview) {
                item { OutlinedButton(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Next: add a bank account") } }
            }
        }
        if (!canUpload) return@LoadedList
        if (missing.isNotEmpty() && correctable == null) {
            item {
                SectionCard(if (reviewed != null) "Upload again" else "Verify your identity") {
                    Notice(Tone.WARNING, "First complete your personal details. Still needed: ${missing.joinToString(", ")}.")
                    Button(onClick = openPersonal, modifier = Modifier.fillMaxWidth()) { Text("Complete personal details") }
                }
            }
            return@LoadedList
        }
        if (correctable != null) item {
            SectionCard("Need to correct something?") {
                Hint("You can replace a document until we finish checking it. If we had already started, we check it again with the new one.")
                Hint("Name, date of birth or nationality wrong? Ask us to correct it from your personal details.")
            }
        } else item {
            SectionCard(if (reviewed != null) "Upload again" else "Verify your identity") {
                Hint("Required by regulation before you can invest or withdraw. Upload your Aadhaar, PAN and signature together or one at a time: we review them once all three are in.")
                Field("Name", view.profile.fullName)
                Field("Born", view.profile.dateOfBirth?.let(::formatDate))
                val uploaded = 3 - stillNeeded.size
                Text("$uploaded of 3 uploaded", fontWeight = FontWeight.Medium)
                LinearProgressIndicator(progress = { uploaded / 3f }, modifier = Modifier.fillMaxWidth())
                Hint(if (stillNeeded.isEmpty()) "Ready for review" else "Still needed: ${stillNeeded.joinToString(", ")}")
                Hint("We use these documents only to verify your identity. They are stored encrypted and only visible to our verification team.")
            }
        }
        val upload = { kind: KycDocumentKind, number: String?, images: List<PickedImage>, onError: (ApiException) -> Unit ->
            loader.act(null, { api.uploadKyc(kind, number, images.map { it.upload }) }, onDone = { result ->
                if (correctable != null) loader.message = "${kind.label.replaceFirstChar { it.uppercase() }} replaced. We will check the new one."
                else scopeMessage(loader, result, kind)
                if (result.status == "PENDING") submittedForReview = true
            }, onError = onError)
        }
        item {
            DocumentCard(KycDocumentKind.AADHAAR, "Aadhaar card", "Two photos: the front and the back",
                uploaded = held?.aadhaarNumber?.takeIf { hasAadhaar }?.let { "Aadhaar ${formatAadhaar(it)}" },
                version = documentIds(held, "KYC_AADHAAR_FRONT", "KYC_AADHAAR_BACK"), busy = loader.busy, upload = upload)
        }
        item {
            DocumentCard(KycDocumentKind.PAN, "PAN card", "Your PAN, e.g. ABCDE1234F, and the card",
                uploaded = held?.panNumber?.let { "PAN $it" }, version = documentIds(held, "KYC_PAN_CARD"), busy = loader.busy, upload = upload)
        }
        item {
            DocumentCard(KycDocumentKind.SIGNATURE, "Signature", "Sign on plain white paper, then photograph or scan it",
                uploaded = "Signature image".takeIf { hasSignature }, version = documentIds(held, "KYC_SIGNATURE"), busy = loader.busy, upload = upload)
        }
    }
}

/** What uploading one document led to: in for review, or which ones are still to come. */
private fun scopeMessage(loader: com.sealease.app.ui.common.Loader<*>, result: KycSubmission, kind: KycDocumentKind) {
    if (result.status == "PENDING") {
        loader.message = "Thank you. Your Aadhaar, PAN and signature are in and were sent for review."
        return
    }
    val has = result.documents.map { it.purpose }.toSet()
    val still = listOfNotNull("Aadhaar".takeIf { !hasAadhaarCard(result) }, "PAN".takeIf { "KYC_PAN_CARD" !in has },
        "signature".takeIf { "KYC_SIGNATURE" !in has }).joinToString(" and ")
    loader.message = "${kind.label.replaceFirstChar { it.uppercase() }} saved." + if (still.isNotEmpty()) " Upload your $still too: we review them once all are in." else ""
}

/**
 * Whether a draft's Aadhaar card is in: its number and both sides. A draft started when the card was one image still
 * needs the two sides. As the web's hasAadhaarCard.
 */
internal fun hasAadhaarCard(s: KycSubmission?): Boolean {
    val has = s?.documents?.map { it.purpose }?.toSet() ?: return false
    return s.aadhaarNumber != null && "KYC_AADHAAR_FRONT" in has && "KYC_AADHAAR_BACK" in has
}

/** Which images a submission holds for one document: they change when it is replaced. */
private fun documentIds(s: KycSubmission?, vararg purposes: String): String =
    s?.documents.orEmpty().filter { it.purpose in purposes }.map { it.id }.sorted().joinToString()

private val AADHAAR = Regex("^\\d{12}$")
private val PAN = Regex("^[A-Z]{5}\\d{4}[A-Z]$")

/**
 * One document: its number (Aadhaar, PAN) and images; once uploaded, it can be replaced until we decide. [version]
 * changes when it has been uploaded, which closes and empties the form.
 */
@Composable
private fun DocumentCard(
    kind: KycDocumentKind,
    title: String,
    hint: String,
    uploaded: String?,
    version: String,
    busy: Boolean,
    upload: (KycDocumentKind, String?, List<PickedImage>, (ApiException) -> Unit) -> Unit,
) {
    var replacing by rememberSaveable(version) { mutableStateOf(false) }
    var number by remember(version) { mutableStateOf("") }
    // One image per part: the Aadhaar card's front and back, or the one image of the others.
    var images by remember(version) { mutableStateOf<Map<String, PickedImage>>(emptyMap()) }
    var errors by remember(version) { mutableStateOf<Map<String, String>>(emptyMap()) }
    SectionCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            StatusChip(if (uploaded != null) "Uploaded" else "Needed", if (uploaded != null) Tone.SUCCESS else Tone.NEUTRAL)
        }
        Hint(uploaded ?: hint)
        if (uploaded != null && !replacing) {
            TextButton(onClick = { replacing = true }) { Text("Upload a different one") }
            return@SectionCard
        }
        if (uploaded != null) TextButton(onClick = { replacing = false }, enabled = !busy) { Text("Keep the current one") }
        when (kind) {
            KycDocumentKind.AADHAAR -> OutlinedTextField(
                value = number,
                onValueChange = { number = it.filter(Char::isDigit).take(12); errors = errors - "aadhaarNumber" },
                label = { Text("Aadhaar number") },
                isError = errors["aadhaarNumber"] != null,
                supportingText = errors["aadhaarNumber"]?.let { { Text(it) } },
                singleLine = true,
                visualTransformation = AadhaarGrouping,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            KycDocumentKind.PAN -> OutlinedTextField(
                value = number,
                onValueChange = { number = it.filter(Char::isLetterOrDigit).uppercase().take(10); errors = errors - "panNumber" },
                label = { Text("PAN") },
                placeholder = { Text("ABCDE1234F") },
                isError = errors["panNumber"] != null,
                supportingText = errors["panNumber"]?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
            KycDocumentKind.SIGNATURE -> {}
        }
        kind.parts.forEach { part ->
            ImageField(part.label, images[part.field], errors[part.field],
                onPicked = { picked -> images = if (picked == null) images - part.field else images + (part.field to picked); errors = errors - part.field },
                onError = { errors = errors + (part.field to it) })
        }
        Button(
            onClick = {
                val problems = buildMap {
                    if (kind == KycDocumentKind.AADHAAR && !AADHAAR.matches(number)) put("aadhaarNumber", "An Aadhaar number has exactly 12 digits")
                    if (kind == KycDocumentKind.PAN && !PAN.matches(number)) put("panNumber", "Enter your PAN, e.g. ABCDE1234F")
                    kind.parts.filter { it.field !in images }.forEach { put(it.field, it.missing) }
                }
                errors = problems
                if (problems.isEmpty()) {
                    upload(kind, number.takeIf { kind != KycDocumentKind.SIGNATURE }, kind.parts.map { images.getValue(it.field) }) { e ->
                        errors = e.fieldErrors.mapKeys { (k, _) -> k.removePrefix("submission.") }
                            .ifEmpty { mapOf(kind.parts.last().field to e.message.orEmpty()) }
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Uploading…" else "${if (uploaded != null) "Replace" else "Upload"} ${kind.label}") }
    }
}

// ------------------------------------------------------------------------------------------------- bank accounts

private data class BankView(val accounts: List<BankAccount>, val profile: Profile)

private val PROOF_TYPES = listOf("BANK_STATEMENT" to "Statement", "CANCELLED_CHEQUE" to "Cheque", "PASSBOOK" to "Passbook")
private val IFSC = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")

/**
 * Payout accounts: verified accounts cannot be edited, so a change is a new account made primary once verified. The
 * holder is always the investor's registered name. As the web's /profile/bank-accounts.
 */
@Composable
fun BankAccountsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, openVerification: () -> Unit) {
    val loader = rememberLoader("bank-accounts") {
        coroutineScope {
            val accounts = async { api.bankAccounts() }
            val profile = async { api.profile() }
            BankView(accounts.await(), profile.await())
        }
    }
    var removing by remember { mutableStateOf<BankAccount?>(null) }
    // With an account already there, the form stays closed behind a button: most people add only one.
    var adding by rememberSaveable { mutableStateOf(false) }
    LoadedList(loader, snackbar) { view ->
        val accounts = view.accounts
        val kycStatus = view.profile.kycStatus
        val verifiedCount = accounts.count { it.verified }
        if (identitySubmitted(kycStatus) && kycStatus != "APPROVED") {
            item { Notice(Tone.WARNING, "Accounts can be verified once your identity verification is approved.") }
        }
        if (accounts.isEmpty()) item { EmptyNote("No bank accounts yet. Add the account you want withdrawals paid into.") }
        items(accounts, key = { it.id }) { a ->
            val keepReason = when {
                !a.verified -> null
                verifiedCount <= 1 -> "Your only verified account can't be removed. Add another account first."
                a.primary -> "To remove this account, make another verified account primary first."
                else -> null
            }
            val pendingChange = accounts.firstOrNull { it.replacesAccountId == a.id && it.status == "PENDING_VERIFICATION" }
            val replaces = a.replacesAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
            val isPendingChange = a.status == "PENDING_VERIFICATION" && replaces != null
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.bankName ?: "Bank account", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (a.primary) StatusChip("Primary", Tone.SUCCESS)
                    StatusChip(if (isPendingChange) "Change requested" else humanize(a.status), toneFor(a.status))
                }
                Text(a.accountNumber ?: a.accountNumberMasked.orEmpty(), fontFamily = FontFamily.Monospace)
                Field("Holder", a.accountHolderName)
                Field("IFSC", a.ifsc)
                a.proofType?.let { type -> Hint("${PROOF_TYPES.firstOrNull { it.first == type }?.second ?: humanize(type)} uploaded") }
                a.rejectionReason?.let { Hint("Not verified: $it") }
                if (isPendingChange && replaces != null) Hint("New details for ${replaces.bankName} ${replaces.accountNumber}. Once verified, this account replaces it.")
                pendingChange?.let { Notice(Tone.NEUTRAL, "Change to ${it.bankName} ${it.accountNumber} is waiting for verification. Payouts keep going to this account until then.") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!a.primary && a.verified) {
                        TextButton(onClick = { loader.act("Primary account changed.", { api.makePrimary(a.id) }) }, enabled = !loader.busy) { Text("Make primary") }
                    }
                    if (keepReason == null) {
                        TextButton(onClick = { removing = a }, enabled = !loader.busy) { Text(if (isPendingChange) "Cancel change" else "Remove") }
                    }
                }
                keepReason?.let { Hint(it) }
            }
        }
        item {
            if (accounts.isNotEmpty() && !adding) {
                OutlinedButton(onClick = { adding = true }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Add new bank account") }
                return@item
            }
            SectionCard("Add a bank account") {
                if (identitySubmitted(kycStatus)) {
                    AddBankAccountForm(api, view.profile.fullName, loader.busy) { request, proofType, proof, onDone, onError ->
                        loader.act("Bank account added. It will be verified by our finance team.",
                            { api.addBankAccount(request, proofType, proof.upload) }, onDone = { onDone(); adding = false }, onError = onError)
                    }
                    if (accounts.isNotEmpty()) {
                        TextButton(onClick = { adding = false }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                    }
                } else {
                    Notice(Tone.WARNING, "First verify your identity. Your bank account is checked against your verified name.")
                    Button(onClick = openVerification, modifier = Modifier.fillMaxWidth()) { Text("Continue account setup") }
                }
            }
        }
    }
    removing?.let { a ->
        val change = a.status == "PENDING_VERIFICATION" && a.replacesAccountId != null
        ConfirmDialog(
            title = if (change) "Cancel the change?" else "Remove this account?",
            text = if (change) "Cancel the change to ${a.bankName ?: "Account"} ${a.accountNumber}? Your current account stays as it is."
                else "Remove ${a.bankName ?: "Account"} ${a.accountNumber}?",
            confirm = if (change) "Cancel change" else "Remove",
            onDismiss = { removing = null },
            onConfirm = { removing = null; loader.act(if (change) "Change cancelled." else "Account removed.", { api.removeBankAccount(a.id) }) },
        )
    }
}

@Composable
private fun AddBankAccountForm(
    api: SeaLeaseApi,
    holderName: String,
    busy: Boolean,
    add: (AddBankAccountRequest, String, PickedImage, () -> Unit, (ApiException) -> Unit) -> Unit,
) {
    var ifsc by rememberSaveable { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var proofType by rememberSaveable { mutableStateOf<String?>(null) }
    var proof by remember { mutableStateOf<PickedImage?>(null) }
    var lookup by remember { mutableStateOf<IfscLookup?>(null) }
    var checking by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    // The bank's name from the IFSC code, once a whole code is typed. Only a help: the backend looks it up again.
    LaunchedEffect(ifsc) {
        lookup = null
        if (!IFSC.matches(ifsc)) return@LaunchedEffect
        delay(250)
        checking = true
        lookup = try { api.lookupIfsc(ifsc) } catch (_: ApiException) { IfscLookup("UNAVAILABLE") }
        checking = false
    }

    Field("Account holder", holderName)
    OutlinedTextField(
        value = ifsc,
        onValueChange = { ifsc = it.filter(Char::isLetterOrDigit).uppercase().take(11); errors = errors - "routingCode" },
        label = { Text("IFSC code") },
        placeholder = { Text("e.g. HDFC0001234") },
        isError = errors["routingCode"] != null || (ifsc.length == 11 && !IFSC.matches(ifsc)),
        supportingText = {
            Text(errors["routingCode"] ?: when {
                ifsc.length == 11 && !IFSC.matches(ifsc) -> "Check this code: 4 letters, then the number 0 (not the letter O), then 6 letters or digits"
                checking -> "Checking the IFSC code…"
                lookup?.bank != null -> lookup!!.bank!!
                lookup != null -> "We could not find the bank for this code. You can still add the account; our team checks it."
                else -> "The bank's name is filled in from the code"
            })
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth(),
    )
    FormField(account, { account = it.filter(Char::isDigit).take(15); errors = errors - "accountNumber" }, "Account number",
        error = errors["accountNumber"], keyboard = KeyboardType.Number, supporting = "8 to 15 digits")
    Text("Proof of account", style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        PROOF_TYPES.forEachIndexed { i, (value, label) ->
            SegmentedButton(selected = proofType == value, onClick = { proofType = value; errors = errors - "proofType" },
                shape = SegmentedButtonDefaults.itemShape(i, PROOF_TYPES.size)) { Text(label) }
        }
    }
    errors["proofType"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    ImageField("Bank statement, cancelled cheque or passbook", proof, errors["proof"],
        onPicked = { proof = it; errors = errors - "proof" }, onError = { errors = errors + ("proof" to it) })
    Hint("Showing your name, the account number and the IFSC (for a passbook, its first page).")
    Hint("The account must be in your own name. Verified accounts cannot be edited: to have payouts sent elsewhere, add the new account and make it primary once it is verified. Numbers and documents are stored encrypted.")
    HorizontalDivider()
    Button(
        onClick = {
            val problems = buildMap {
                if (!IFSC.matches(ifsc)) put("routingCode", "Enter the IFSC code: 4 letters, a zero, then 6 letters or digits (e.g. HDFC0001234)")
                if (!Regex("^\\d{8,15}$").matches(account)) put("accountNumber", "Enter the account number: 8 to 15 digits, numbers only")
                if (proofType == null) put("proofType", "Choose a bank statement, a cancelled cheque or a passbook")
                if (proof == null) put("proof", "Upload your bank statement, cancelled cheque or passbook")
            }
            errors = problems
            val chosenProof = proof
            val chosenType = proofType
            if (problems.isNotEmpty() || chosenProof == null || chosenType == null) return@Button
            add(AddBankAccountRequest(DEFAULT_COUNTRY, CURRENCY, account, ifsc), chosenType, chosenProof,
                { ifsc = ""; account = ""; proofType = null; proof = null },
                { e -> errors = e.fieldErrors.mapKeys { (k, _) -> k.removePrefix("account.") }.ifEmpty { mapOf("accountNumber" to e.message.orEmpty()) } })
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (busy) "Sending…" else "Add bank account") }
}

/** The installed version, and checking for a newer one now rather than at the next automatic check. */
@Composable
private fun AppVersionCard(snackbar: SnackbarHostState) {
    val check = com.sealease.app.updates.LocalCheckForUpdate.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SeaLease for Android", fontWeight = FontWeight.Medium)
                Hint("Version ${com.sealease.app.BuildConfig.VERSION_NAME} (${com.sealease.app.BuildConfig.VERSION_CODE})")
            }
            TextButton(onClick = {
                checking = true
                scope.launch {
                    val answer = check()
                    checking = false
                    snackbar.showSnackbar(answer)
                }
            }, enabled = !checking) { Text(if (checking) "Checking…" else "Check for updates") }
        }
    }
}
