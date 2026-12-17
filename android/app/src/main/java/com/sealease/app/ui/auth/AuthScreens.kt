package com.sealease.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sealease.app.data.ApiException
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.ui.common.LogoMark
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

/** The logo: the mark and the spaced-out name, as on the website. */
@Composable
private fun Wordmark() {
    Row(Modifier.clearAndSetSemantics { contentDescription = "SeaLease" },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        LogoMark(Modifier.size(width = 55.dp, height = 44.dp))
        Text("SEALEASE", style = MaterialTheme.typography.titleLarge, letterSpacing = 5.sp,
            color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Where the sign-in screen leads: the other signed-out screens. */
class SignInLinks(val forgot: () -> Unit, val register: () -> Unit, val invitation: () -> Unit)

@Composable
fun SignInScreen(api: SeaLeaseApi, session: Session, notice: String?, links: SignInLinks, done: String? = null) {
    val scope = rememberCoroutineScope()
    val step = remember { Step() }
    var email by rememberSaveable { mutableStateOf("") }
    val password = rememberTextFieldState()
    // Set once the password was right and the account has two-step sign-in on.
    var mfaToken by rememberSaveable { mutableStateOf<String?>(null) }

    mfaToken?.let { token ->
        MfaStepScreen(session, api, token, email.trim(), back = { message ->
            mfaToken = null
            step.error = message
        })
        return
    }

    fun submit() {
        if (step.running || email.isBlank() || password.text.isEmpty()) return
        scope.launch {
            step.running = true
            step.error = null
            try {
                mfaToken = session.signIn(email, password.text.toString())
                if (mfaToken != null) password.clearText()
            } catch (e: ApiException) {
                step.error = authMessage(e) ?: if (e.status == 401) "That email and password don't match an account." else e.message
            } finally {
                step.running = false
            }
        }
    }

    AuthFrame("Sign in", "Sign in to your investor account.") {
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
fun UnreachableScreen(onRetry: () -> Unit, onSignOut: () -> Unit) {
    AuthFrame("Can't reach SeaLease", "Check your connection and try again. You are still signed in.") {
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
        TextButton(onClick = onSignOut) { Text("Sign out") }
    }
}
