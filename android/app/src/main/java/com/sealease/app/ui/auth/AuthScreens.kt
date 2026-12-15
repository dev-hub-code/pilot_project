package com.sealease.app.ui.auth

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.sealease.app.data.ApiException
import com.sealease.app.data.Session
import com.sealease.app.data.SessionState
import kotlinx.coroutines.launch

/** Runs one sign-in step at a time and turns its failure into a message. */
private class Step {
    var running by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

@Composable
internal fun AuthFrame(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        if (onBack != null) TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("‹ Back to sign in") }
        Wordmark()
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** The brand wordmark, spaced out as in the web app's logo. */
@Composable
private fun Wordmark() {
    Text("SEALEASE", style = MaterialTheme.typography.titleMedium, letterSpacing = 4.sp,
        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
}

/** Where the sign-in screen leads: the other signed-out screens. */
class SignInLinks(val forgot: () -> Unit, val register: () -> Unit, val invitation: () -> Unit)

@Composable
fun SignInScreen(session: Session, notice: String?, links: SignInLinks, done: String? = null) {
    val scope = rememberCoroutineScope()
    val step = remember { Step() }
    var email by rememberSaveable { mutableStateOf("") }
    val password = rememberTextFieldState()

    fun submit() {
        if (step.running || email.isBlank() || password.text.isEmpty()) return
        scope.launch {
            step.running = true
            step.error = null
            try {
                session.signIn(email, password.text.toString())
            } catch (e: ApiException) {
                step.error = authMessage(e) ?: if (e.status == 401) "That email and password don't match an account." else e.message
            } finally {
                step.running = false
            }
        }
    }

    AuthFrame("Sign in", "Investors and SeaLease staff sign in here.") {
        if (done != null) Text(done, color = MaterialTheme.colorScheme.primary)
        if (notice != null) Text(notice, color = MaterialTheme.colorScheme.error)
        OutlinedTextField(
            value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedSecureTextField(
            state = password, label = { Text("Password") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            onKeyboardAction = { submit() },
            modifier = Modifier.fillMaxWidth(),
        )
        step.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = ::submit, enabled = !step.running && email.isNotBlank() && password.text.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text(if (step.running) "Signing in…" else "Sign in")
        }
        TextButton(onClick = links.forgot) { Text("Forgot your password?") }
        OutlinedButton(onClick = links.register, modifier = Modifier.fillMaxWidth()) { Text("Create an account") }
        TextButton(onClick = links.invitation) { Text("Invited by SeaLease? Open your account") }
    }
}

@Composable
fun CodeScreen(session: Session, state: SessionState.NeedsCode) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val step = remember { Step() }
    var code by rememberSaveable { mutableStateOf("") }
    val challenge = state.challenge

    fun submit() {
        if (step.running || code.isBlank()) return
        scope.launch {
            step.running = true
            step.error = null
            try {
                session.verifyCode(code)
            } catch (e: ApiException) {
                step.error = when (e.status) {
                    400, 401 -> "That code didn't work. Codes change every 30 seconds: try the current one."
                    else -> e.message
                }
            } finally {
                step.running = false
            }
        }
    }

    AuthFrame(
        "Two-step sign-in",
        if (challenge.enrollmentRequired) "Your account needs a code from an authenticator app. Set it up once, then enter the code it shows."
        else "Enter the 6-digit code from your authenticator app, or one of your recovery codes.",
    ) {
        if (challenge.enrollmentRequired) {
            challenge.otpauthUri?.let { uri ->
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri.toUri()))
                        } catch (_: ActivityNotFoundException) {
                            step.error = "No authenticator app found. Install one (for example Google Authenticator), or type the key below into it."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add to authenticator app") }
            }
            challenge.secret?.let { secret ->
                Text("Or type this key into the app:", style = MaterialTheme.typography.bodySmall)
                SelectionContainer {
                    Text(secret.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        OutlinedTextField(
            value = code, onValueChange = { code = it.take(20) }, label = { Text("Code") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        step.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = ::submit, enabled = !step.running && code.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(if (step.running) "Checking…" else "Continue")
        }
        TextButton(onClick = session::backToSignIn) { Text("Use a different account") }
    }
}

@Composable
fun RecoveryCodesScreen(session: Session, state: SessionState.ShowRecoveryCodes) {
    AuthFrame(
        "Save your recovery codes",
        "If you lose this phone, each code signs you in once instead of the authenticator app. Write them down or keep " +
            "them in a password manager: they are not shown again.",
    ) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.codes.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium) }
            }
        }
        Button(onClick = session::continueToApp, modifier = Modifier.fillMaxWidth()) { Text("I've saved them") }
    }
}

@Composable
fun UnreachableScreen(onRetry: () -> Unit, onSignOut: () -> Unit) {
    AuthFrame("Can't reach SeaLease", "Check your connection and try again. You are still signed in.") {
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
        TextButton(onClick = onSignOut) { Text("Sign out") }
    }
}
