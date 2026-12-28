package com.sealease.app.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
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
    val onboarding: () -> Unit,
    val support: () -> Unit,
    val notifications: () -> Unit,
    val security: () -> Unit,
    val privacy: () -> Unit,
    val about: () -> Unit,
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
                    Button(onClick = open.onboarding, modifier = Modifier.fillMaxWidth()) { Text("Continue onboarding") }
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
            SectionCard("Help and settings") {
                listOf(
                    Triple("Help & support", "Help articles, and questions to our support team", open.support),
                    Triple("Notifications", "Email and SMS alerts", open.notifications),
                    Triple("Security", "Password and two-step sign-in", open.security),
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
        item {
            SectionCard("SeaLease") {
                Column(Modifier.fillMaxWidth().clickable(onClick = open.about).padding(vertical = 8.dp)) {
                    Text("About SeaLease", fontWeight = FontWeight.Medium)
                    Hint("Our story, mission, track record and company details")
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
    LoadedList(loader, snackbar) { view -> item { ProfileForm(api, view, loader.busy, next, save = { request, onSaved, onError ->
        loader.act("Profile saved.", { api.updateProfile(request) }, onDone = onSaved, onError = onError)
    }) } }
}

@Composable
private fun ProfileForm(
    api: SeaLeaseApi,
    view: ProfileView,
    busy: Boolean,
    next: () -> Unit,
    save: (UpdateProfileRequest, (Profile) -> Unit, (ApiException) -> Unit) -> Unit,
) {
    val p = view.profile
    // Still setting up the account: saving carries on to the next step, identity verification.
    val onboarding = !identitySubmitted(p.kycStatus)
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

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OnboardingHeader(
            step = if (onboarding) 2 else null,
            title = if (onboarding) "Tell us about yourself" else "Personal details",
            subtitle = "We use these to verify your identity, so they must match your documents.",
        )
        FormSection(Icons.Filled.Person, "About you", "As on your identity documents") {
            HolderBadge(p.fullName, p.email)
            if (p.dateOfBirth != null) Field("Date of birth", formatDate(p.dateOfBirth))
            else BirthDateField(birth, { birth = it; errors = errors - "dateOfBirth" }, errors["dateOfBirth"])
            if (p.nationality != null) Field("Nationality", countryName(p.nationality))
            else PickerField("Nationality", countryName(nationality), countries, { it.name }, { nationality = it.code }, error = errors["nationality"])
            InfoLine(Icons.Filled.Lock, "Your name is as given at registration. Date of birth and nationality can't be changed once saved: if one is wrong, ask us to correct it.")
        }
        FormSection(Icons.Filled.PhoneAndroid, "Contact", "Your mobile number") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                PickerField("Code", dial ?: phoneCountry, countries, { "${it.name} (${it.phoneCode?.let { c -> if (c.startsWith("+")) c else "+$c" } ?: ""})" },
                    { phoneCountry = it.code }, modifier = Modifier.weight(0.38f))
                FormField(phone, { phone = it.filter { c -> c.isDigit() || c == ' ' }.take(20); errors = errors - "phone" }, "Mobile phone",
                    error = errors["phone"], keyboard = KeyboardType.Phone, modifier = Modifier.weight(0.62f))
            }
        }
        FormSection(Icons.Filled.Home, "Your address", "Where you live now") {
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
                ), { saved ->
                    if (onboarding && saved.missingPersonalDetails.isEmpty()) next()
                }) { e ->
                    // "address.city" is the form's "city"; a number already in use is the phone's.
                    errors = e.fieldErrors.mapKeys { it.key.removePrefix("address.") }
                        .let { if (e.message?.contains("mobile number is already registered") == true) it + ("phone" to e.message!!) else it }
                        .ifEmpty { mapOf("line1" to e.message.orEmpty()) }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = OnboardingBrand, contentColor = Color.White),
        ) {
            Text(if (busy) "Saving…" else if (onboarding) "Save and continue" else "Save changes", fontWeight = FontWeight.SemiBold)
            if (onboarding && !busy) Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, Modifier.padding(start = 8.dp).size(18.dp))
        }
        if (onboarding) {
            InfoLine(Icons.Filled.VerifiedUser, "Next, you'll verify your identity with your documents.")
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

        // Still onboarding: nothing sent for review yet, or sent back to upload again.
        val onboarding = reviewed == null || reviewed.status == "REJECTED"
        item {
            OnboardingHeader(
                step = if (onboarding) 3 else null,
                title = "Verify your identity",
                subtitle = "Required by regulation before you can invest or withdraw. Upload your Aadhaar, PAN and signature.",
            )
        }
        if (reviewed != null) {
            item {
                when (reviewed.status) {
                    "APPROVED" -> ReviewStatus(Icons.Filled.VerifiedUser, OnboardingSuccess, "Your identity is verified",
                        reviewed.reviewedAt?.let { "Verified on ${formatDateTime(it)}. You can invest and withdraw." } ?: "You can invest and withdraw.")
                    "REJECTED" -> ReviewStatus(Icons.Filled.ErrorOutline, MaterialTheme.colorScheme.error, "Not approved",
                        "${reviewed.rejectionReason}. Please upload your documents again with the issue corrected.")
                    else -> ReviewStatus(Icons.Filled.HourglassTop, Color(0xFFB7791F), "We're reviewing your documents",
                        "We are reviewing your Aadhaar, PAN and signature. This usually takes one to two business days.")
                }
            }
            item {
                FormSection(Icons.Filled.Badge, "Submitted details") {
                    Field("Full name", reviewed.name)
                    Field("Date of birth", reviewed.dateOfBirth?.let(::formatDate))
                    Field("Nationality", reviewed.nationality)
                    Field("Aadhaar number", reviewed.aadhaarNumber?.let(::formatAadhaar))
                    Field("PAN", reviewed.panNumber)
                    Field("Submitted on", reviewed.submittedAt?.let(::formatDateTime))
                    Field(if (reviewed.status == "APPROVED") "Verified on" else "Reviewed on", reviewed.reviewedAt?.let(::formatDateTime))
                }
            }
        }
        // The next step is always the last thing on the page.
        val sent = reviewed != null && (reviewed.status == "PENDING" || submittedForReview)
        if (!canUpload) {
            if (sent) item { OnboardingButton("Continue to bank account", onClick = next) }
            return@LoadedList
        }
        if (missing.isNotEmpty() && correctable == null) {
            item {
                FormSection(Icons.Filled.Person, "Personal details first", "Your documents are checked against them") {
                    InfoLine(Icons.Filled.Info, "Still needed: ${missing.joinToString(", ")}.")
                    OnboardingButton("Complete personal details", onClick = openPersonal)
                }
            }
            return@LoadedList
        }
        if (correctable != null) item {
            FormSection(Icons.Filled.Edit, "Need to correct something?") {
                InfoLine(Icons.Filled.Info, "You can replace a document until we finish checking it. If we had already started, we check it again with the new one.")
                InfoLine(Icons.Filled.Person, "Name, date of birth or nationality wrong? Ask us to correct it from your personal details.")
            }
        } else item {
            val hasPan = draft?.panNumber != null
            FormSection(Icons.Filled.Badge, if (reviewed != null) "Upload again" else "Your documents",
                "Upload them together or one at a time: we review them once all three are in") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DocumentTile(Icons.Filled.Fingerprint, "Aadhaar", hasAadhaar, Modifier.weight(1f))
                    DocumentTile(Icons.Filled.CreditCard, "PAN", hasPan, Modifier.weight(1f))
                    DocumentTile(Icons.Filled.Draw, "Signature", hasSignature, Modifier.weight(1f))
                }
                val uploaded = 3 - stillNeeded.size
                Text(if (stillNeeded.isEmpty()) "All 3 uploaded: ready for review" else "$uploaded of 3 uploaded · still needed: ${stillNeeded.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                InfoLine(Icons.Filled.Person, "They must show ${view.profile.fullName}" +
                    (view.profile.dateOfBirth?.let { ", born ${formatDate(it)}" } ?: "") + ".")
                InfoLine(Icons.Filled.Lock, "We use these documents only to verify your identity. They are stored encrypted and only visible to our verification team.")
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
            DocumentCard(1, Icons.Filled.Fingerprint, KycDocumentKind.AADHAAR, "Aadhaar card", "The front and the back, each as an image or a PDF",
                uploaded = held?.aadhaarNumber?.takeIf { hasAadhaar }?.let { "Aadhaar ${formatAadhaar(it)}" },
                version = documentIds(held, "KYC_AADHAAR_FRONT", "KYC_AADHAAR_BACK"), busy = loader.busy, upload = upload)
        }
        item {
            DocumentCard(2, Icons.Filled.CreditCard, KycDocumentKind.PAN, "PAN card", "Your PAN, e.g. ABCDE1234F, and the card",
                uploaded = held?.panNumber?.let { "PAN $it" }, version = documentIds(held, "KYC_PAN_CARD"), busy = loader.busy, upload = upload)
        }
        item {
            DocumentCard(3, Icons.Filled.Draw, KycDocumentKind.SIGNATURE, "Signature", "Sign on plain white paper, then photograph or scan it",
                uploaded = "Signature image".takeIf { hasSignature }, version = documentIds(held, "KYC_SIGNATURE"), busy = loader.busy, upload = upload)
        }
        // The next step shows from the start; it opens once all three are in and sent for review.
        if (sent) {
            item { OnboardingButton("Continue to bank account", onClick = next) }
        } else if (onboarding && !submittedForReview) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnboardingButton("Continue to bank account", enabled = false, onClick = next)
                    InfoLine(Icons.Filled.Info, "Upload all three documents to continue. Your bank account is checked against your verified name.")
                }
            }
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
    number: Int,
    icon: ImageVector,
    kind: KycDocumentKind,
    title: String,
    hint: String,
    uploaded: String?,
    version: String,
    busy: Boolean,
    upload: (KycDocumentKind, String?, List<PickedImage>, (ApiException) -> Unit) -> Unit,
) {
    var replacing by rememberSaveable(version) { mutableStateOf(false) }
    var docNumber by remember(version) { mutableStateOf("") }
    // One image per part: the Aadhaar card's front and back, or the one image of the others.
    var images by remember(version) { mutableStateOf<Map<String, PickedImage>>(emptyMap()) }
    var errors by remember(version) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val done = uploaded != null
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(if (done) 1.dp else 1.5.dp, if (done) OnboardingSuccess.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
    ) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background((if (done) OnboardingSuccess else OnboardingBrand).copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center) {
                Icon(if (done) Icons.Filled.CheckCircle else icon, contentDescription = null,
                    tint = if (done) OnboardingSuccess else OnboardingBrand, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("$number. $title", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(uploaded ?: hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusChip(if (done) "Uploaded" else "Needed", if (done) Tone.SUCCESS else Tone.NEUTRAL)
        }
        if (done && !replacing) {
            TextButton(onClick = { replacing = true }) { Text("Upload a different one") }
            return@Column
        }
        if (uploaded != null) TextButton(onClick = { replacing = false }, enabled = !busy) { Text("Keep the current one") }
        when (kind) {
            KycDocumentKind.AADHAAR -> OutlinedTextField(
                value = docNumber,
                onValueChange = { docNumber = it.filter(Char::isDigit).take(12); errors = errors - "aadhaarNumber" },
                label = { Text("Aadhaar number") },
                isError = errors["aadhaarNumber"] != null,
                supportingText = errors["aadhaarNumber"]?.let { { Text(it) } },
                singleLine = true,
                visualTransformation = AadhaarGrouping,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            KycDocumentKind.PAN -> OutlinedTextField(
                value = docNumber,
                onValueChange = { docNumber = it.filter(Char::isLetterOrDigit).uppercase().take(10); errors = errors - "panNumber" },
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
            // Aadhaar and PAN may be a PDF; the signature is drawn into the agreement, so it is an image.
            ImageField(part.label, images[part.field], errors[part.field], allowPdf = kind != KycDocumentKind.SIGNATURE,
                onPicked = { picked -> images = if (picked == null) images - part.field else images + (part.field to picked); errors = errors - part.field },
                onError = { errors = errors + (part.field to it) })
        }
        Button(
            onClick = {
                val problems = buildMap {
                    if (kind == KycDocumentKind.AADHAAR && !AADHAAR.matches(docNumber)) put("aadhaarNumber", "An Aadhaar number has exactly 12 digits")
                    if (kind == KycDocumentKind.PAN && !PAN.matches(docNumber)) put("panNumber", "Enter your PAN, e.g. ABCDE1234F")
                    kind.parts.filter { it.field !in images }.forEach { put(it.field, it.missing) }
                }
                errors = problems
                if (problems.isEmpty()) {
                    upload(kind, docNumber.takeIf { kind != KycDocumentKind.SIGNATURE }, kind.parts.map { images.getValue(it.field) }) { e ->
                        errors = e.fieldErrors.mapKeys { (k, _) -> k.removePrefix("submission.") }
                            .ifEmpty { mapOf(kind.parts.last().field to e.message.orEmpty()) }
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = OnboardingBrand, contentColor = Color.White),
        ) {
            Icon(Icons.Filled.CloudUpload, contentDescription = null, Modifier.size(18.dp))
            Text(if (busy) "Uploading…" else "${if (uploaded != null) "Replace" else "Upload"} ${kind.label}",
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
        }
    } }
}

/** One of the three documents in the checklist: its icon, name and a tick once it is uploaded. */
@Composable
private fun DocumentTile(icon: ImageVector, label: String, done: Boolean, modifier: Modifier) = Column(
    modifier.clip(RoundedCornerShape(14.dp))
        .background(if (done) OnboardingSuccess.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        .padding(vertical = 12.dp).semantics(mergeDescendants = true) {},
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Icon(if (done) Icons.Filled.CheckCircle else icon, contentDescription = if (done) "uploaded" else "needed",
        tint = if (done) OnboardingSuccess else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
    Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
}

/** Where the review stands: a large icon in its colour, a title and what it means. */
@Composable
private fun ReviewStatus(icon: ImageVector, color: Color, title: String, text: String) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.08f)),
    border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
fun BankAccountsScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, openVerification: () -> Unit, finish: () -> Unit) {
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
        // Onboarding's last step until a first account is added.
        val onboarding = accounts.isEmpty()
        item {
            OnboardingHeader(
                step = if (onboarding) 4 else null,
                title = if (onboarding) "Add your bank account" else "Bank accounts",
                subtitle = "Where your withdrawals are paid. It must be an account in your own name.",
            )
        }
        if (identitySubmitted(kycStatus) && kycStatus != "APPROVED") {
            item {
                ReviewStatus(Icons.Filled.HourglassTop, Color(0xFFB7791F), "Verified after your identity",
                    "You can add your account now. We verify it once your identity verification is approved.")
            }
        }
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
            FormSection(Icons.Filled.AccountBalance, a.bankName ?: "Bank account") {
                BankCardFace(a.bankName, a.accountNumber ?: a.accountNumberMasked.orEmpty(), a.accountHolderName, a.ifsc)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (a.primary) StatusChip("Primary", Tone.SUCCESS)
                    StatusChip(if (isPendingChange) "Change requested" else humanize(a.status), toneFor(a.status))
                }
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
                OutlinedButton(onClick = { adding = true }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(18.dp))
                    Text("Add another bank account", modifier = Modifier.padding(start = 8.dp))
                }
                return@item
            }
            if (identitySubmitted(kycStatus)) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // The first account ends onboarding: "Finish" adds it and goes home.
                    AddBankAccountForm(api, view.profile.fullName, loader.busy, if (onboarding) "Finish" else "Add bank account") { request, proofType, proof, onDone, onError ->
                        loader.act(if (onboarding) "You're all set. Your bank account will be verified by our finance team."
                            else "Bank account added. It will be verified by our finance team.",
                            { api.addBankAccount(request, proofType, proof.upload) },
                            onDone = { onDone(); adding = false; if (onboarding) finish() }, onError = onError)
                    }
                    if (accounts.isNotEmpty()) {
                        TextButton(onClick = { adding = false }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                    }
                }
            } else {
                FormSection(Icons.Filled.Badge, "Verify your identity first", "Your bank account is checked against your verified name") {
                    OnboardingButton("Continue to identity verification", onClick = openVerification)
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
    submitLabel: String,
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

    FormSection(Icons.Filled.AccountBalance, "Account details", "The bank's name is filled in from the IFSC code") {
    InfoLine(Icons.Filled.Person, "Account holder: $holderName")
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
                lookup?.status == "UNAVAILABLE" -> "We can't look up the bank right now. You can still add the account; our team checks it."
                lookup != null -> "We could not find the bank for this code. Check it, or add the account anyway; our team checks it."
                else -> "The bank's name is filled in from the code"
            })
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth(),
    )
    FormField(account, { account = it.filter(Char::isDigit).take(15); errors = errors - "accountNumber" }, "Account number",
        error = errors["accountNumber"], keyboard = KeyboardType.Number, supporting = "8 to 15 digits")
    }
    FormSection(Icons.Filled.Description, "Proof of account", "Showing your name, the account number and the IFSC (for a passbook, its first page)") {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PROOF_TYPES.forEach { (value, label) ->
            ProofTile(PROOF_ICONS.getValue(value), label, selected = proofType == value, Modifier.weight(1f)) {
                proofType = value; errors = errors - "proofType"
            }
        }
    }
    errors["proofType"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    ImageField("Bank statement, cancelled cheque or passbook", proof, errors["proof"], allowPdf = true,
        onPicked = { proof = it; errors = errors - "proof" }, onError = { errors = errors + ("proof" to it) })
    }
    InfoLine(Icons.Filled.Lock, "The account must be in your own name. Verified accounts cannot be edited: to have payouts sent elsewhere, add the new account and make it primary once it is verified. Numbers and documents are stored encrypted.")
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
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = OnboardingBrand, contentColor = Color.White),
    ) { Text(if (busy) "Sending…" else submitLabel, fontWeight = FontWeight.SemiBold) }
}

private val PROOF_ICONS = mapOf(
    "BANK_STATEMENT" to Icons.Filled.Description,
    "CANCELLED_CHEQUE" to Icons.Filled.ReceiptLong,
    "PASSBOOK" to Icons.Filled.MenuBook,
)

/** One kind of proof to choose: an icon and its name, outlined in the brand's blue once chosen. */
@Composable
private fun ProofTile(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(14.dp))
        .background(if (selected) OnboardingBrand.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        .border(if (selected) 2.dp else 1.dp, if (selected) OnboardingBrand else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
        .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
        .padding(vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Icon(icon, contentDescription = null, tint = if (selected) OnboardingBrand else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
    Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = if (selected) OnboardingBrand else MaterialTheme.colorScheme.onSurface)
}

/** A bank account drawn as a card: bank, number in groups, holder and IFSC on the brand's gradient. */
@Composable
private fun BankCardFace(bank: String?, number: String, holder: String?, ifsc: String?) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))).padding(18.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.AccountBalance, contentDescription = null, tint = OnboardingAccent, modifier = Modifier.size(20.dp))
        Text(bank ?: "Bank account", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White,
            modifier = Modifier.padding(start = 8.dp))
    }
    Text(number.chunked(4).joinToString(" "), style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace, color = Color.White)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text("HOLDER", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
            Text(holder.orEmpty(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Color.White)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("IFSC", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
            Text(ifsc.orEmpty(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Color.White)
        }
    }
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
