package com.sealease.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sealease.app.data.AcceptInvitationRequest
import com.sealease.app.data.ApiException
import com.sealease.app.data.Country
import com.sealease.app.data.InvitationDetails
import com.sealease.app.data.RegisterRequest
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.ui.common.PickerField
import com.sealease.app.ui.invest.TERMS_URL
import com.sealease.app.ui.investor.SITE_URL
import kotlinx.coroutines.launch

// ------------------------------------------------------------------------------------------------- rules and messages

/** Mirrors the backend's PasswordPolicy for new passwords; the backend still checks. */
const val PASSWORD_MIN = 6
const val PASSWORD_MAX = 18

/** The new-password rules, each with whether [password] meets it, for the checklist under the field. */
internal fun passwordChecks(password: String): List<Pair<String, Boolean>> = listOf(
    "$PASSWORD_MIN to $PASSWORD_MAX characters" to (password.length in PASSWORD_MIN..PASSWORD_MAX),
    "One uppercase letter" to password.any { Character.isUpperCase(it) },
    "One number" to password.any { Character.getType(it) == Character.DECIMAL_DIGIT_NUMBER.toInt() },
    "One special character (! @ # \$ -)" to password.any { !Character.isLetterOrDigit(it) && !Character.isWhitespace(it) },
)

/** The first rule a new password breaks, as the web's validator words it; null when it meets them all. */
internal fun passwordProblem(password: String): String? = when {
    password.length < PASSWORD_MIN -> "Use at least $PASSWORD_MIN characters"
    password.length > PASSWORD_MAX -> "Use at most $PASSWORD_MAX characters"
    password.none { Character.isUpperCase(it) } -> "Include at least one uppercase letter"
    password.none { Character.getType(it) == Character.DECIMAL_DIGIT_NUMBER.toInt() } -> "Include at least one number"
    password.none { !Character.isLetterOrDigit(it) && !Character.isWhitespace(it) } -> "Include at least one special character, such as ! @ # \$ -"
    else -> null
}

private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
internal val REFERRAL_CODE = Regex("^[2-9A-HJ-NP-Z]{8}$")

internal fun emailProblem(email: String): String? =
    if (email.length > 254 || !EMAIL.matches(email.trim())) "Enter a valid email address" else null

/** Messages for the backend's sign-in and sign-up error codes, as on the website; null for anything else. */
internal fun authMessage(e: ApiException): String? = when (e.error?.code) {
    "INVALID_CREDENTIALS" -> "Invalid email or password."
    "ACCOUNT_LOCKED" -> "Too many failed attempts. Your account is temporarily locked; try again later."
    "ACCOUNT_DISABLED" -> "This account is not active. Please contact support."
    "TEMPORARY_PASSWORD_EXPIRED" -> "Your temporary password has expired. Ask an administrator for a new one."
    "EMAIL_ALREADY_REGISTERED" -> "An account with this email already exists."
    "TOO_MANY_REQUESTS" -> "Too many attempts. Please wait a moment and try again."
    "EMAIL_NOT_VERIFIED" -> e.message
    "MFA_CODE_INVALID" -> "That code is not right. Enter the newest code from your authenticator app."
    "MFA_CHALLENGE_EXPIRED" -> "This sign-in expired or had too many wrong codes. Please sign in again."
    else -> null
}

/** The backend's field errors, plus a phone number already in use, which it reports as a message. */
private fun formErrors(e: ApiException): Map<String, String> {
    val fields = e.fieldErrors.toMutableMap()
    if (e.message?.contains("mobile number is already registered") == true) fields["phone"] = e.message!!
    return fields
}

// ------------------------------------------------------------------------------------------------- shared fields

@Composable
private fun ErrorText(text: String?) {
    if (text != null) Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    error: String?,
    keyboard: KeyboardType = KeyboardType.Text,
    caps: KeyboardCapitalization = KeyboardCapitalization.None,
    modifier: Modifier = Modifier.fillMaxWidth(),
    supporting: String? = null,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, enabled = enabled,
        isError = error != null, supportingText = (error ?: supporting)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = caps),
        modifier = modifier,
    )
}

/** A new password and its confirmation, with the rules ticked off while typing. */
@Composable
internal fun NewPasswordFields(password: TextFieldState, confirm: TextFieldState, errors: Map<String, String>, passwordKey: String = "password") {
    OutlinedSecureTextField(
        state = password, label = { Text("New password") }, isError = errors[passwordKey] != null,
        supportingText = errors[passwordKey]?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedSecureTextField(
        state = confirm, label = { Text("Confirm password") }, isError = errors["confirmPassword"] != null,
        supportingText = errors["confirmPassword"]?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth(),
    )
    val typed = password.text.toString()
    val checks = passwordChecks(typed) + ("Both passwords match" to (typed.isNotEmpty() && typed == confirm.text.toString()))
    Column(Modifier.clearAndSetSemantics {
        contentDescription = "${checks.count { it.second }} of ${checks.size} password requirements met"
    }) {
        checks.forEach { (label, met) ->
            Text(
                (if (met) "✓ " else "○ ") + label,
                style = MaterialTheme.typography.bodySmall,
                color = if (met) (if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xFF6FD39A) else Color(0xFF14653A)) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Checks a new password and its confirmation; adds problems under [passwordKey] and "confirmPassword". */
internal fun MutableMap<String, String>.checkNewPassword(password: String, confirm: String, passwordKey: String = "password") {
    passwordProblem(password)?.let { put(passwordKey, it) }
    if (password != confirm) put("confirmPassword", "Passwords do not match")
}

/** Country code and mobile number; the backend checks the number against the country. */
@Composable
private fun PhoneInput(countries: List<Country>, country: String, onCountry: (String) -> Unit, phone: String, onPhone: (String) -> Unit, error: String?) {
    fun dial(c: Country?) = c?.phoneCode?.let { if (it.startsWith("+")) it else "+$it" }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        PickerField("Code", dial(countries.firstOrNull { it.code == country }) ?: country, countries,
            { "${it.name} (${dial(it).orEmpty()})" }, { onCountry(it.code) }, modifier = Modifier.weight(0.36f))
        TextInput(phone, { onPhone(it.filter { c -> c.isDigit() || c == ' ' }.take(20)) }, "Mobile number", error,
            keyboard = KeyboardType.Phone, modifier = Modifier.weight(0.64f))
    }
}

/** The terms box and, once a privacy notice is published, its own separate box (never ticked in advance). */
@Composable
private fun Agreements(
    terms: Boolean, onTerms: (Boolean) -> Unit, privacyVersion: Int?, privacy: Boolean, onPrivacy: (Boolean) -> Unit,
    errors: Map<String, String>,
) {
    val uri = LocalUriHandler.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(terms, onTerms)
        Text("I accept the terms and conditions", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { uri.openUri(TERMS_URL) }) { Text("Read") }
    }
    ErrorText(errors["acceptTerms"])
    if (privacyVersion != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(privacy, onPrivacy)
            Text("I agree to SeaLease using my personal data to open and run my account, as described in the privacy notice",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { uri.openUri("$SITE_URL/privacy") }) { Text("Read") }
        }
        ErrorText(errors["agreePrivacy"] ?: errors["privacyNoticeVersion"])
    }
}

/** Countries for the phone field and the privacy notice in force, loaded once per form. */
private data class SignUpSetup(val countries: List<Country>, val privacyVersion: Int?)

@Composable
private fun rememberSignUpSetup(api: SeaLeaseApi): SignUpSetup? = produceState<SignUpSetup?>(null) {
    val countries = runCatching { api.publicCountries() }.getOrDefault(emptyList())
    val notice = runCatching { api.privacyNotice() }.getOrNull()
    value = SignUpSetup(countries, notice?.version)
}.value

// ------------------------------------------------------------------------------------------------- register

/**
 * Opens an online investor account. With a referral link the code is filled in. Most accounts must then confirm their
 * email address ([confirmEmail]); otherwise the session starts at once.
 */
@Composable
fun RegisterScreen(api: SeaLeaseApi, session: Session, referralCode: String?, back: () -> Unit, confirmEmail: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val setup = rememberSignUpSetup(api)
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phoneCountry by rememberSaveable { mutableStateOf("IN") }
    var phone by rememberSaveable { mutableStateOf("") }
    var referral by rememberSaveable { mutableStateOf(referralCode.orEmpty()) }
    var terms by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    val password = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AuthFrame("Create your account", "Start investing with SeaLease.", onBack = back) {
        if (setup == null) {
            CircularProgressIndicator()
            return@AuthFrame
        }
        TextInput(first, { first = it.take(100) }, "First name", errors["firstName"], caps = KeyboardCapitalization.Words)
        TextInput(last, { last = it.take(100) }, "Last name", errors["lastName"], caps = KeyboardCapitalization.Words)
        TextInput(email, { email = it.trim().take(254) }, "Email", errors["email"], keyboard = KeyboardType.Email)
        PhoneInput(setup.countries, phoneCountry, { phoneCountry = it }, phone, { phone = it }, errors["phone"])
        NewPasswordFields(password, confirm, errors)
        TextInput(referral, { referral = it.filter(Char::isLetterOrDigit).uppercase().take(8) }, "Referral code (optional)",
            errors["referralCode"], caps = KeyboardCapitalization.Characters)
        Agreements(terms, { terms = it }, setup.privacyVersion, privacy, { privacy = it }, errors)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                val pw = password.text.toString()
                val problems = buildMap {
                    if (first.isBlank()) put("firstName", "Enter your first name")
                    if (last.isBlank()) put("lastName", "Enter your last name")
                    emailProblem(email)?.let { put("email", it) }
                    if (phone.isBlank()) put("phone", "Enter your mobile number")
                    checkNewPassword(pw, confirm.text.toString())
                    if (referral.isNotEmpty() && !REFERRAL_CODE.matches(referral)) put("referralCode", "Referral codes are 8 capital letters and digits")
                    if (!terms) put("acceptTerms", "Accept the terms and conditions to create an account")
                    if (setup.privacyVersion != null && !privacy) put("agreePrivacy", "Read and agree to the privacy notice to continue")
                }
                errors = problems
                error = null
                if (problems.isNotEmpty()) return@Button
                busy = true
                scope.launch {
                    try {
                        val pending = session.register(RegisterRequest(
                            email = email.trim(), password = pw, firstName = first.trim(), lastName = last.trim(),
                            phone = phone.filter(Char::isDigit), phoneCountry = phoneCountry,
                            referralCode = referral.ifEmpty { null }, acceptTerms = true, privacyNoticeVersion = setup.privacyVersion,
                        ))
                        if (pending != null) confirmEmail(pending)
                    } catch (e: ApiException) {
                        errors = formErrors(e)
                        if (errors.isEmpty()) error = authMessage(e) ?: e.message
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Creating account…" else "Create account") }
    }
}

// ------------------------------------------------------------------------------------------------- email confirmation

/**
 * After sign-up: the 6-digit code from the email confirms the address. Opened from the email's link ([token]), it
 * confirms it directly. Either way the user then signs in.
 */
@Composable
fun VerifyEmailScreen(api: SeaLeaseApi, email: String?, token: String?, back: () -> Unit, confirmed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(email.orEmpty()) }
    var code by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // The link's token, tried once: a link that no longer works falls back to asking for a new email.
    var linkProblem by rememberSaveable { mutableStateOf<String?>(null) }
    var checkingLink by rememberSaveable { mutableStateOf(token != null) }
    LaunchedEffect(token) {
        if (token == null || !checkingLink) return@LaunchedEffect
        try {
            api.verifyEmailToken(token)
            confirmed()
        } catch (e: ApiException) {
            linkProblem = if (e.status == 400) "This link is invalid or has expired. Request a new one below." else e.message
        } finally {
            checkingLink = false
        }
    }

    AuthFrame(
        if (linkProblem != null) "Link not valid" else "Check your inbox",
        if (linkProblem != null) "Enter your email address and we will send you a new code and link."
        else (if (email != null) "We sent a 6-digit code and a confirmation link to $email." else "We sent a 6-digit code and a confirmation link to your email address.") +
            " Enter the code below or open the link to activate your account. Both work for 24 hours.",
        onBack = back,
    ) {
        if (checkingLink) {
            CircularProgressIndicator()
            return@AuthFrame
        }
        linkProblem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextInput(address, { address = it.trim().take(254) }, "Email", errors["email"], keyboard = KeyboardType.Email)
        if (linkProblem == null) {
            TextInput(code, { code = it.filter(Char::isDigit).take(6) }, "6-digit code", errors["code"], keyboard = KeyboardType.NumberPassword)
            Button(
                onClick = {
                    errors = buildMap {
                        emailProblem(address)?.let { put("email", it) }
                        if (code.length != 6) put("code", "Enter the 6-digit code from the email")
                    }
                    if (errors.isNotEmpty()) return@Button
                    busy = true
                    scope.launch {
                        try {
                            api.verifyEmailCode(address, code)
                            confirmed()
                        } catch (e: ApiException) {
                            errors = if (e.error?.code == "INVALID_VERIFICATION_CODE") mapOf("code" to "${e.message}.")
                                else mapOf("code" to (authMessage(e) ?: e.message.orEmpty()))
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (busy) "Confirming…" else "Confirm email") }
        }
        note?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        OutlinedButton(
            onClick = {
                emailProblem(address)?.let { errors = mapOf("email" to it); return@OutlinedButton }
                busy = true
                scope.launch {
                    note = try {
                        api.resendVerification(address)
                        "If that address belongs to an account waiting for confirmation, a new code and link are on their way. Check your inbox and spam folder."
                    } catch (e: ApiException) {
                        authMessage(e) ?: e.message
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Send a new code") }
    }
}

// ------------------------------------------------------------------------------------------------- forgotten password

/** Forgot password, step 1: emails a reset code, then on to entering it. */
@Composable
fun ForgotPasswordScreen(api: SeaLeaseApi, back: () -> Unit, codeSent: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AuthFrame("Forgot your password?", "Enter your email address and we will send you a 6-digit code to choose a new one.", onBack = back) {
        TextInput(email, { email = it.trim().take(254); error = null }, "Email", error, keyboard = KeyboardType.Email)
        Button(
            onClick = {
                emailProblem(email)?.let { error = it; return@Button }
                busy = true
                scope.launch {
                    try {
                        api.requestPasswordReset(email)
                        codeSent(email.trim())
                    } catch (e: ApiException) {
                        error = if (e.error?.code == "EMAIL_NOT_REGISTERED") "No account uses this email address. Check it, or create an account."
                            else authMessage(e) ?: e.message
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Sending…" else "Send code") }
    }
}

/** Forgot password, step 2: the emailed code and a new password; then the user signs in with it. */
@Composable
fun ResetPasswordScreen(api: SeaLeaseApi, email: String?, back: () -> Unit, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(email.orEmpty()) }
    var code by rememberSaveable { mutableStateOf("") }
    val password = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AuthFrame("Choose a new password", if (email != null) "We sent a 6-digit code to $email. It works for a limited time." else null, onBack = back) {
        TextInput(address, { address = it.trim().take(254) }, "Email", errors["email"], keyboard = KeyboardType.Email, enabled = email == null)
        TextInput(code, { code = it.filter(Char::isDigit).take(6) }, "6-digit code", errors["code"], keyboard = KeyboardType.NumberPassword)
        NewPasswordFields(password, confirm, errors, passwordKey = "newPassword")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                val pw = password.text.toString()
                errors = buildMap {
                    emailProblem(address)?.let { put("email", it) }
                    if (code.length != 6) put("code", "Enter the 6-digit code from the email")
                    checkNewPassword(pw, confirm.text.toString(), "newPassword")
                }
                error = null
                if (errors.isNotEmpty()) return@Button
                busy = true
                scope.launch {
                    try {
                        api.resetPassword(address, code, pw)
                        done()
                    } catch (e: ApiException) {
                        when {
                            e.error?.code == "INVALID_RESET_CODE" -> errors = mapOf("code" to "${e.message}.")
                            e.fieldErrors.isNotEmpty() -> errors = e.fieldErrors
                            e.error?.code == "VALIDATION_FAILED" -> errors = mapOf("newPassword" to e.message.orEmpty())
                            else -> error = authMessage(e) ?: e.message
                        }
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Saving…" else "Set new password") }
        note?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        TextButton(onClick = {
            emailProblem(address)?.let { errors = mapOf("email" to it); return@TextButton }
            scope.launch {
                note = try {
                    api.requestPasswordReset(address)
                    "A new code is on its way. Check your inbox and spam folder."
                } catch (e: ApiException) {
                    authMessage(e) ?: e.message
                }
            }
        }) { Text("Send a new code") }
    }
}

// ------------------------------------------------------------------------------------------------- invitations

/** For an invitation opened from its email but not in the app: the link is pasted in. */
@Composable
fun PasteInvitationScreen(back: () -> Unit, open: (String) -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AuthFrame("Open your account", "SeaLease emailed you an invitation. Copy the link from the email (long-press it, then Copy link) and paste it here.", onBack = back) {
        OutlinedTextField(
            value = link, onValueChange = { link = it.take(600); error = null }, label = { Text("Invitation link") },
            isError = error != null, supportingText = error?.let { { Text(it) } }, minLines = 2, modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                val token = com.sealease.app.data.IncomingLinks.invitationToken(link)
                if (token == null) error = "That is not an invitation link. Copy the whole link from the email." else open(token)
            },
            enabled = link.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Continue") }
    }
}

/**
 * The client opens the network investor account they were invited to: the email address is the invitation's, the
 * name is filled in from it, and the session starts once it is open.
 */
@Composable
fun InvitationScreen(api: SeaLeaseApi, session: Session, token: String, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val lookup = produceState<Result<InvitationDetails>?>(null, token) {
        value = try {
            Result.success(api.invitation(token))
        } catch (e: ApiException) {
            Result.failure(IllegalStateException(
                if (e.status == 400) "This invitation link is invalid, has expired or has already been used. Ask SeaLease for a new one."
                else e.message ?: "Could not check the invitation.",
            ))
        }
    }.value
    val setup = rememberSignUpSetup(api)
    val invitation = lookup?.getOrNull()

    if (lookup == null || setup == null) {
        AuthFrame("Open your account", onBack = back) { CircularProgressIndicator() }
        return
    }
    if (invitation == null) {
        AuthFrame("Invitation not valid", onBack = back) {
            Text(lookup.exceptionOrNull()?.message.orEmpty(), color = MaterialTheme.colorScheme.error)
            Button(onClick = back, modifier = Modifier.fillMaxWidth()) { Text("Sign in") }
        }
        return
    }

    var first by rememberSaveable { mutableStateOf(invitation.firstName) }
    var last by rememberSaveable { mutableStateOf(invitation.lastName) }
    var phoneCountry by rememberSaveable { mutableStateOf("IN") }
    var phone by rememberSaveable { mutableStateOf("") }
    var terms by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    val password = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AuthFrame("Open your account",
        "${invitation.invitedBy} at SeaLease invited you to open a network investor account. Enter your details and choose a password.",
        onBack = back) {
        TextInput(invitation.email, {}, "Email", null, enabled = false)
        TextInput(first, { first = it.take(100) }, "First name", errors["firstName"], caps = KeyboardCapitalization.Words)
        TextInput(last, { last = it.take(100) }, "Last name", errors["lastName"], caps = KeyboardCapitalization.Words)
        PhoneInput(setup.countries, phoneCountry, { phoneCountry = it }, phone, { phone = it }, errors["phone"])
        NewPasswordFields(password, confirm, errors)
        Agreements(terms, { terms = it }, setup.privacyVersion, privacy, { privacy = it }, errors)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                val pw = password.text.toString()
                errors = buildMap {
                    if (first.isBlank()) put("firstName", "Enter your first name")
                    if (last.isBlank()) put("lastName", "Enter your last name")
                    if (phone.isBlank()) put("phone", "Enter your mobile number")
                    checkNewPassword(pw, confirm.text.toString())
                    if (!terms) put("acceptTerms", "Accept the terms and conditions to create an account")
                    if (setup.privacyVersion != null && !privacy) put("agreePrivacy", "Read and agree to the privacy notice to continue")
                }
                error = null
                if (errors.isNotEmpty()) return@Button
                busy = true
                scope.launch {
                    try {
                        session.acceptInvitation(AcceptInvitationRequest(
                            token = token, password = pw, firstName = first.trim(), lastName = last.trim(),
                            phone = phone.filter(Char::isDigit), phoneCountry = phoneCountry, acceptTerms = true, privacyNoticeVersion = setup.privacyVersion,
                        ))
                    } catch (e: ApiException) {
                        errors = formErrors(e)
                        if (errors.isEmpty()) error = authMessage(e) ?: e.message
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Opening your account…" else "Open my account") }
    }
}

// ------------------------------------------------------------------------------------------------- change password

/**
 * Replaces the password: a temporary one given by SeaLease ([forced]), or any time from Settings. The account's other
 * sessions are signed out; this one carries on.
 */
@Composable
fun ChangePasswordForm(api: SeaLeaseApi, session: Session, forced: Boolean, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    val current = rememberTextFieldState()
    val password = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedSecureTextField(
            state = current, label = { Text(if (forced) "Temporary password" else "Current password") },
            isError = errors["currentPassword"] != null, supportingText = errors["currentPassword"]?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
        )
        NewPasswordFields(password, confirm, errors, passwordKey = "newPassword")
        Text("Changing your password signs you out on your other devices.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                val old = current.text.toString()
                val pw = password.text.toString()
                errors = buildMap {
                    if (old.isEmpty()) put("currentPassword", "Enter your current password")
                    checkNewPassword(pw, confirm.text.toString(), "newPassword")
                    if (pw.isNotEmpty() && pw == old) put("newPassword", "Choose a different password")
                }
                error = null
                if (errors.isNotEmpty()) return@Button
                busy = true
                scope.launch {
                    try {
                        api.changePassword(old, pw)
                        session.passwordChanged()
                        done()
                    } catch (e: ApiException) {
                        when {
                            e.error?.code == "INVALID_CREDENTIALS" -> errors = mapOf("currentPassword" to "Current password is incorrect")
                            e.fieldErrors.isNotEmpty() -> errors = e.fieldErrors
                            else -> error = e.message
                        }
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Saving…" else "Change password") }
    }
}

/** Signed in with a temporary password: a new one is chosen before anything else. */
@Composable
fun TemporaryPasswordScreen(api: SeaLeaseApi, session: Session) {
    val scope = rememberCoroutineScope()
    AuthFrame("Choose your password", "You signed in with a temporary password from SeaLease. Choose your own to continue.") {
        ChangePasswordForm(api, session, forced = true, done = {})
        TextButton(onClick = { scope.launch { session.signOut() } }) { Text("Sign out") }
    }
}
