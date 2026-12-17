package com.sealease.app.ui.account

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.sealease.app.data.ApiException
import com.sealease.app.data.MfaSetup
import com.sealease.app.data.MfaStatus
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.CopyField
import com.sealease.app.ui.common.FormField
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Loader
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.rememberLoader

/** Two-step sign-in, as the website's Settings › Security: optional, turned on and off here. */
@Composable
fun SecurityScreen(api: SeaLeaseApi, snackbar: SnackbarHostState) {
    val loader = rememberLoader("security") { api.mfaStatus() }
    var setup by remember { mutableStateOf<MfaSetup?>(null) }
    // Kept over a rotation: they are shown only once.
    var recoveryCodes by rememberSaveable { mutableStateOf<String?>(null) }
    LoadedList(loader, snackbar) { status ->
        item {
            val codes = recoveryCodes
            val pending = setup
            when {
                codes != null -> RecoveryCodes(codes) { recoveryCodes = null; loader.refresh() }
                status.enabled -> TurnOff(status, loader, api)
                pending != null -> Confirm(pending, loader, api, cancel = { setup = null }) { setup = null; recoveryCodes = it }
                else -> TurnOn(loader, api) { setup = it }
            }
        }
    }
}

@Composable
private fun TurnOn(loader: Loader<MfaStatus>, api: SeaLeaseApi, started: (MfaSetup) -> Unit) {
    val password = rememberTextFieldState()
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    SectionCard("Two-step sign-in is off") {
        Hint("Optional, and recommended: with a code from an authenticator app (Google Authenticator, Microsoft Authenticator, Authy), someone who learns your password still can't sign in. Enter your password to set it up.")
        PasswordField(password, errors["password"])
        errors[""]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                errors = emptyMap()
                loader.act(null, { api.startMfaSetup(password.text.toString()) }, onDone = started, onError = { errors = mfaErrors(it) }, reload = false)
            },
            enabled = !loader.busy && password.text.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (loader.busy) "Checking…" else "Set up two-step sign-in") }
    }
}

@Composable
private fun Confirm(setup: MfaSetup, loader: Loader<MfaStatus>, api: SeaLeaseApi, cancel: () -> Unit, done: (String) -> Unit) {
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    SectionCard("Add SeaLease to your authenticator app") {
        Hint("Open it in the app on this phone, or type the setup key into the app (choose a time-based key). Then enter the 6-digit code it shows.")
        OutlinedButton(onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(setup.otpauthUri)))
            } catch (_: ActivityNotFoundException) {
                errors = mapOf("" to "No authenticator app found on this phone. Install one, or type the setup key into the app you use.")
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Open authenticator app") }
        CopyField("Setup key", setup.secret)
        FormField(code, { code = it.filter(Char::isDigit).take(6) }, "Code from the app", error = errors["code"], keyboard = KeyboardType.Number)
        errors[""]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                errors = emptyMap()
                loader.act(null, { api.confirmMfaSetup(setup.mfaToken, code) }, onDone = { done(it.recoveryCodes.joinToString("\n")) },
                    onError = {
                        errors = mfaErrors(it)
                        // The setup expired or ran out of attempts: it starts again from the password.
                        if (it.status == 422) { loader.message = it.message; cancel() }
                    }, reload = false)
            },
            enabled = !loader.busy && code.length == 6,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (loader.busy) "Checking…" else "Turn on") }
        TextButton(onClick = cancel, enabled = !loader.busy) { Text("Cancel") }
    }
}

@Composable
private fun RecoveryCodes(codes: String, saved: () -> Unit) {
    SectionCard("Two-step sign-in is on") {
        Text("Save your recovery codes")
        Hint("If you lose your phone, each of these codes signs you in once instead of the app. Keep them somewhere safe, not only on this phone. They are shown only now.")
        CopyField("Recovery codes", codes)
        Button(onClick = saved, modifier = Modifier.fillMaxWidth()) { Text("I have saved them") }
    }
}

@Composable
private fun TurnOff(status: MfaStatus, loader: Loader<MfaStatus>, api: SeaLeaseApi) {
    val password = rememberTextFieldState()
    var code by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    SectionCard("Two-step sign-in is on") {
        Hint(listOfNotNull(status.enrolledAt?.let { "Turned on ${formatDate(it)}" }, "${status.recoveryCodesLeft} of 10 recovery codes left").joinToString(" · "))
        Hint("To turn it off, or to move to a new phone and set it up again, enter your password and a code from your app or one of your recovery codes.")
        PasswordField(password, errors["password"])
        FormField(code, { code = it.take(20) }, "Code", error = errors["code"], keyboard = KeyboardType.Ascii)
        errors[""]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                errors = emptyMap()
                loader.act("Two-step sign-in is off.", { api.disableMfa(password.text.toString(), code) },
                    onDone = { password.clearText(); code = "" }, onError = { errors = mfaErrors(it) })
            },
            enabled = !loader.busy && password.text.isNotEmpty() && code.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (loader.busy) "Please wait…" else "Turn off") }
        OutlinedButton(
            onClick = {
                errors = emptyMap()
                loader.act("A code is on its way to your email.", { api.emailMfaCode() }, onError = { errors = mfaErrors(it) }, reload = false)
            },
            enabled = !loader.busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Lost your phone? Email me a code") }
    }
}

@Composable
private fun PasswordField(state: TextFieldState, error: String?) {
    OutlinedSecureTextField(
        state = state, label = { Text("Password") }, isError = error != null,
        supportingText = error?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth(),
    )
}

/** Where a failure is shown: under the password, under the code, or ("") below both. */
internal fun mfaErrors(e: ApiException): Map<String, String> = when {
    e.fieldErrors.isNotEmpty() -> e.fieldErrors
    e.error?.code == "VALIDATION_FAILED" -> mapOf("password" to "${e.message}.")
    e.error?.code == "INVALID_VERIFICATION_CODE" -> mapOf("code" to "${e.message}.")
    // A server that does not have this yet.
    e.status == 404 -> mapOf("" to "Two-step sign-in is not available yet. Please try again later.")
    e.error?.code == "TOO_MANY_REQUESTS" -> mapOf("" to "Too many attempts. Please wait a while and try again.")
    else -> mapOf("" to e.message.orEmpty())
}
