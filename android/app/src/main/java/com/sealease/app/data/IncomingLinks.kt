package com.sealease.app.data

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A website link the app was opened with, from an email: an invitation, an email confirmation, a password reset or a
 * referral sign-up. Held until a screen takes it, so a link that arrives during sign-in is not lost.
 */
object IncomingLinks {

    /** What a link asks for; only these website pages open in the app. */
    sealed interface Link {
        data class Invitation(val token: String) : Link
        data class VerifyEmail(val token: String?, val email: String?) : Link
        data class ResetPassword(val email: String?) : Link
        data class Register(val referralCode: String?) : Link
        /** A tapped phone notification: the alert, and the website page it points at. */
        data class Alert(val id: String, val link: String?) : Link
    }

    private val _pending = MutableStateFlow<Link?>(null)
    val pending: StateFlow<Link?> = _pending.asStateFlow()

    fun receive(uri: Uri?) {
        parse(uri?.path, uri?.let { u -> { name: String -> u.getQueryParameter(name) } })?.let { _pending.value = it }
    }

    fun receiveAlert(id: String, link: String?) {
        _pending.value = Link.Alert(id, link)
    }

    /** The link, once a screen has acted on it. */
    fun take(): Link? = _pending.value.also { _pending.value = null }

    /** A path and its query parameters as one of the links above; null for anything else. */
    fun parse(path: String?, param: ((String) -> String?)?): Link? {
        if (path == null || param == null) return null
        fun clean(name: String, max: Int) = param(name)?.trim()?.take(max)?.ifEmpty { null }
        return when (path.trimEnd('/')) {
            "/invitation" -> clean("token", 100)?.let { Link.Invitation(it) }
            "/verify-email" -> Link.VerifyEmail(clean("token", 100), clean("email", 254))
            "/reset-password" -> Link.ResetPassword(clean("email", 254))
            "/register" -> Link.Register(clean("ref", 8)?.uppercase())
            else -> null
        }
    }

    /** The token in a pasted invitation link ("https://…/invitation?token=…"), or the pasted text if it is a bare token. */
    fun invitationToken(pasted: String): String? {
        val text = pasted.trim()
        val fromLink = Regex("[?&]token=([^&#\\s]+)").find(text)?.groupValues?.get(1)
        return (fromLink ?: text.takeIf { Regex("^[A-Za-z0-9_-]{16,100}$").matches(it) })?.take(100)
    }
}
