package com.sealease.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SessionState {
    /** Reading the saved session at launch. */
    data object Starting : SessionState
    /** A saved session, but the server could not be reached to check it. */
    data object Unreachable : SessionState
    data class SignedOut(val notice: String? = null) : SessionState
    /** Signed in with a password; the account needs a code from an authenticator app (staff always do). */
    data class NeedsCode(val challenge: LoginResponse, val email: String) : SessionState
    /** Just set up two-step sign-in: the one-time recovery codes are shown once before going on. */
    data class ShowRecoveryCodes(val codes: List<String>, val user: CurrentUser) : SessionState
    data class SignedIn(val user: CurrentUser) : SessionState
}

/** The app's one session: who is signed in, and the steps of signing in and out. */
class Session(private val api: SeaLeaseApi, private val client: ApiClient) {

    private val _state = MutableStateFlow<SessionState>(SessionState.Starting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** At launch (and on "Try again"): back to the saved session if there is one that still works. */
    suspend fun restore() {
        _state.value = SessionState.Starting
        if (!client.restore()) {
            _state.value = SessionState.SignedOut()
            return
        }
        _state.value = try {
            SessionState.SignedIn(api.me())
        } catch (e: ApiException) {
            when {
                // Offline or the server is down: keep the saved session and offer to try again.
                e.status == 0 || e.status >= 500 -> SessionState.Unreachable
                // The session could not be renewed; ApiClient has already cleared it.
                else -> SessionState.SignedOut().also { client.endSession() }
            }
        }
    }

    /** Reads the signed-in user again, after something about them changed (their email address was confirmed). */
    suspend fun refreshUser() {
        if (_state.value !is SessionState.SignedIn) return
        try {
            _state.value = SessionState.SignedIn(api.me())
        } catch (_: ApiException) {
            // Keep what is shown; the next launch reads it again.
        }
    }

    suspend fun signIn(email: String, password: String) {
        val answer = api.login(email, password)
        if (answer.mfaRequired) {
            _state.value = SessionState.NeedsCode(answer, email.trim())
        } else {
            finish(answer)
        }
    }

    suspend fun verifyCode(code: String) {
        val challenge = (_state.value as? SessionState.NeedsCode)?.challenge ?: return
        finish(api.verifyMfa(challenge.mfaToken.orEmpty(), code))
    }

    /** After the recovery codes have been seen. */
    fun continueToApp() {
        val shown = _state.value as? SessionState.ShowRecoveryCodes ?: return
        _state.value = SessionState.SignedIn(shown.user)
    }

    /**
     * Opens an account. Returns the address to confirm when the account must confirm it before signing in (online
     * sign-ups); null when it is signed in already.
     */
    suspend fun register(request: RegisterRequest): String? {
        val answer = api.register(request)
        if (answer.emailVerificationRequired || answer.accessToken == null) return answer.email ?: request.email
        finish(answer)
        return null
    }

    /** Opens the invited network investor account and signs in to it. */
    suspend fun acceptInvitation(request: AcceptInvitationRequest) {
        finish(api.acceptInvitation(request))
    }

    /**
     * After the password was changed: the backend signed out the account's other sessions, and this session's token
     * still says a new password is needed, so it is renewed. If it cannot be, the user signs in again.
     */
    suspend fun passwordChanged() {
        if (client.renewSession()) {
            refreshUser()
        } else {
            signOut("Your password was changed. Sign in with your new password.")
        }
    }

    fun backToSignIn() {
        _state.value = SessionState.SignedOut()
    }

    suspend fun signOut(notice: String? = null) {
        client.endSession()
        _state.value = SessionState.SignedOut(notice)
    }

    /** The server ended the session (signed out on another device, refresh token expired). */
    fun sessionEnded() {
        _state.value = SessionState.SignedOut("Your session has ended. Please sign in again.")
    }

    private suspend fun finish(tokens: LoginResponse) {
        val access = tokens.accessToken
        val refresh = tokens.refreshToken
        if (access == null || refresh == null) throw ApiException(500)
        client.startSession(Tokens(access, refresh))
        val user = api.me()
        _state.value = if (!tokens.recoveryCodes.isNullOrEmpty()) {
            SessionState.ShowRecoveryCodes(tokens.recoveryCodes, user)
        } else {
            SessionState.SignedIn(user)
        }
    }
}
