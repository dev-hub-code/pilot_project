package com.sealease.app.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.sealease.app.data.ApiException
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.ui.common.FormField
import kotlinx.coroutines.launch

/**
 * The second step of a sign-in with two-step sign-in on: a code from the authenticator app or a recovery code. Someone
 * without either asks for an emailed code, which turns two-step sign-in off and signs them in. [back] returns to the
 * password, with a message when the step expired.
 */
@Composable
internal fun MfaStepScreen(session: Session, api: SeaLeaseApi, token: String, email: String, back: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    var emailed by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    BackHandler { back(null) }

    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        note = null
        scope.launch {
            try {
                action()
            } catch (e: ApiException) {
                if (e.error?.code == "MFA_CHALLENGE_EXPIRED") back(authMessage(e)) else error = authMessage(e) ?: e.message
            } finally {
                busy = false
            }
        }
    }
    fun sendEmail() = run {
        api.requestMfaReset(token)
        emailed = true
        code = ""
        note = "A code is on its way. Check your inbox and spam folder."
    }

    AuthFrame(
        if (emailed) "Reset two-step sign-in" else "Enter your sign-in code",
        if (emailed) "Enter the 6-digit code we emailed to $email. Two-step sign-in is then turned off and you are signed in; you can set it up again in Account › Security."
        else "Open your authenticator app and enter the 6-digit code for SeaLease. No phone? Enter one of your recovery codes instead.",
        onBack = { back(null) },
    ) {
        note?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        FormField(code, { code = if (emailed) it.filter(Char::isDigit).take(6) else it.take(20); error = null },
            if (emailed) "Code from the email" else "Authentication code", error = error,
            // A recovery code has letters, so the app's code gets the full keyboard.
            keyboard = if (emailed) KeyboardType.Number else KeyboardType.Ascii)
        Button(
            onClick = { run { if (emailed) session.resetMfa(token, code) else session.completeMfa(token, code) } },
            enabled = !busy && code.trim().length >= 6,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Checking…" else if (emailed) "Reset and sign in" else "Verify") }
        if (emailed) {
            TextButton(onClick = ::sendEmail, enabled = !busy) { Text("Send a new code") }
            TextButton(onClick = { emailed = false; code = ""; error = null; note = null }, enabled = !busy) { Text("Use my app instead") }
        } else {
            OutlinedButton(onClick = ::sendEmail, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Lost both? Email me a reset code") }
        }
    }
}
