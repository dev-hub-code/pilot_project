package com.sealease.app.ui.auth

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.sealease.app.data.IncomingLinks
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session

private object AuthRoutes {
    const val SIGN_IN = "sign-in"
    const val REGISTER = "register?ref={ref}"
    const val VERIFY = "verify-email?email={email}&token={token}"
    const val FORGOT = "forgot-password"
    const val RESET = "reset-password?email={email}"
    const val PASTE_INVITATION = "invitation"
    const val INVITATION = "invitation/{token}"
}

private fun enc(value: String?) = value?.let(Uri::encode).orEmpty()

/** The signed-out screens: sign in, create an account, confirm the email address, a forgotten password, an invitation. */
@Composable
fun AuthFlow(api: SeaLeaseApi, session: Session, notice: String?) {
    val nav = rememberNavController()
    // What the sign-in screen says after a step that ends there ("Your email address is confirmed").
    var done by rememberSaveable { mutableStateOf<String?>(null) }
    fun toSignIn(message: String?) {
        done = message
        nav.navigate(AuthRoutes.SIGN_IN) { popUpTo(AuthRoutes.SIGN_IN) { inclusive = true } }
    }
    val back: () -> Unit = { if (!nav.popBackStack()) toSignIn(null) }

    // A link from an email opens its screen, now or whenever it arrives.
    val pending by IncomingLinks.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pending) {
        if (pending != null) nav.open(IncomingLinks.take() ?: return@LaunchedEffect)
    }

    NavHost(nav, startDestination = AuthRoutes.SIGN_IN) {
        composable(AuthRoutes.SIGN_IN) {
            SignInScreen(api, session, notice, SignInLinks(
                forgot = { done = null; nav.navigate(AuthRoutes.FORGOT) },
                register = { done = null; nav.navigate("register?ref=") },
                invitation = { done = null; nav.navigate(AuthRoutes.PASTE_INVITATION) },
            ), done)
        }
        composable(AuthRoutes.REGISTER) {
            RegisterScreen(api, session, it.arguments?.getString("ref")?.ifEmpty { null }, back,
                confirmEmail = { email -> nav.navigate("verify-email?email=${enc(email)}&token=") { popUpTo(AuthRoutes.SIGN_IN) } })
        }
        composable(AuthRoutes.VERIFY) {
            VerifyEmailScreen(api, it.arguments?.getString("email")?.ifEmpty { null }, it.arguments?.getString("token")?.ifEmpty { null },
                back, confirmed = { toSignIn("Your email address is confirmed. Sign in to get started.") })
        }
        composable(AuthRoutes.FORGOT) {
            ForgotPasswordScreen(api, back, codeSent = { email -> nav.navigate("reset-password?email=${enc(email)}") })
        }
        composable(AuthRoutes.RESET) {
            ResetPasswordScreen(api, it.arguments?.getString("email")?.ifEmpty { null }, back,
                done = { toSignIn("Your password was changed. Sign in with your new password.") })
        }
        composable(AuthRoutes.PASTE_INVITATION) {
            PasteInvitationScreen(back, open = { token -> nav.navigate("invitation/${enc(token)}") })
        }
        composable(AuthRoutes.INVITATION) {
            InvitationScreen(api, session, it.arguments?.getString("token").orEmpty(), back)
        }
    }
}

private fun NavHostController.open(link: IncomingLinks.Link) {
    val route = when (link) {
        is IncomingLinks.Link.Alert -> return // Signed out since: nothing to open before signing in.
        is IncomingLinks.Link.Invitation -> "invitation/${enc(link.token)}"
        is IncomingLinks.Link.VerifyEmail -> "verify-email?email=${enc(link.email)}&token=${enc(link.token)}"
        is IncomingLinks.Link.ResetPassword -> "reset-password?email=${enc(link.email)}"
        is IncomingLinks.Link.Register -> "register?ref=${enc(link.referralCode)}"
    }
    navigate(route)
}
