package com.sealease.app.ui.account

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import com.sealease.app.data.MfaSetup
import com.sealease.app.data.MfaStatus
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.ui.auth.ChangePasswordForm
import com.sealease.app.ui.common.CopyField
import com.sealease.app.ui.common.FormField
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Loader
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.rememberLoader

/** As the website's Settings › Security: the password, and two-step sign-in (optional, turned on and off here). */
@Composable
fun SecurityScreen(api: SeaLeaseApi, session: Session, snackbar: SnackbarHostState) {
    val loader = rememberLoader("security") {
        // Null on a server that does not have two-step sign-in yet: the password can still be changed.
        try { api.mfaStatus() } catch (e: ApiException) { if (e.status == 404) null else throw e }
    }
    var setup by remember { mutableStateOf<MfaSetup?>(null) }
    // Kept over a rotation: they are shown only once.
    var recoveryCodes by rememberSaveable { mutableStateOf<String?>(null) }
    LoadedList(loader, snackbar) { status ->
        item {
            val codes = recoveryCodes
            val pending = setup
            when {
                codes != null -> RecoveryCodes(codes) { recoveryCodes = null; loader.refresh() }
                pending != null && status?.enabled == false -> Confirm(pending, loader, api, cancel = { setup = null }) { setup = null; recoveryCodes = it }
                // One item, so that scrolling never takes a form away while it is being saved.
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PasswordCard(api, session) { loader.message = "Password changed. You were signed out on your other devices." }
                    if (status != null) TwoStepCard(status, loader, api) { setup = it }
                }
            }
        }
    }
}

@Composable
private fun PasswordCard(api: SeaLeaseApi, session: Session, changed: () -> Unit) {
    var changes by remember { mutableIntStateOf(0) }
    SectionCard("Change your password") {
        // A new form after each change: what was typed is cleared.
        key(changes) { ChangePasswordForm(api, session, forced = false, done = { changes++; changed() }) }
    }
}

/** The switch, on or off. Turning it either way asks for the password first. */
@Composable
private fun TwoStepCard(status: MfaStatus, loader: Loader<*>, api: SeaLeaseApi, started: (MfaSetup) -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(
            Modifier.fillMaxWidth().toggleable(status.enabled, enabled = !loader.busy, role = Role.Switch) { asking = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Two-step sign-in", fontWeight = FontWeight.Medium)
                Hint(if (status.enabled) "On" else "Off")
            }
            Switch(checked = status.enabled, onCheckedChange = null, enabled = !loader.busy)
        }
        if (status.enabled) {
            Hint(listOfNotNull(status.enrolledAt?.let { "Turned on ${formatDate(it)}" }, "${status.recoveryCodesLeft} of 10 recovery codes left").joinToString(" · "))
            Hint("New phone? Turn it off, then on again with the new one.")
        } else {
            Hint("Optional, and recommended: with a code from an authenticator app (Google Authenticator, Microsoft Authenticator, Authy), someone who learns your password still can't sign in.")
        }
    }
    if (asking) PasswordDialog(status.enabled, loader, api, dismiss = { asking = false }, started)
}

@Composable
private fun PasswordDialog(enabled: Boolean, loader: Loader<*>, api: SeaLeaseApi, dismiss: () -> Unit, started: (MfaSetup) -> Unit) {
    val password = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!loader.busy) dismiss() },
        title = { Text(if (enabled) "Turn off two-step sign-in?" else "Turn on two-step sign-in") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (enabled) "You will sign in with your password alone. Enter your password to confirm." else "Enter your password to set it up.")
                OutlinedSecureTextField(
                    state = password, label = { Text("Password") }, isError = error != null,
                    supportingText = error?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    error = null
                    val failed: (ApiException) -> Unit = { error = mfaErrors(it).values.joinToString("\n") }
                    val typed = password.text.toString()
                    if (enabled) loader.act("Two-step sign-in is off.", { api.disableMfa(typed) }, onDone = { dismiss() }, onError = failed)
                    else loader.act(null, { api.startMfaSetup(typed) }, onDone = { dismiss(); started(it) }, onError = failed, reload = false)
                },
                enabled = !loader.busy && password.text.isNotEmpty(),
            ) { Text(if (loader.busy) "Please wait…" else if (enabled) "Turn off" else "Continue") }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !loader.busy) { Text("Cancel") } },
    )
}

@Composable
private fun Confirm(setup: MfaSetup, loader: Loader<*>, api: SeaLeaseApi, cancel: () -> Unit, done: (String) -> Unit) {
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
