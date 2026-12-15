package com.sealease.app.ui.auth

import com.sealease.app.data.IncomingLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignUpRulesTest {

    @Test
    fun `new passwords follow the backend's policy`() {
        assertNull(passwordProblem("Sea-Lease1"))
        assertEquals("Use at least 6 characters", passwordProblem("Ab1!"))
        assertEquals("Use at most 18 characters", passwordProblem("Abcdefghijklmnop1!x"))
        assertEquals("Include at least one uppercase letter", passwordProblem("sealease1!"))
        assertEquals("Include at least one number", passwordProblem("SeaLease!"))
        assertTrue(passwordProblem("SeaLease1")!!.startsWith("Include at least one special character"))
        // A space is not a special character.
        assertTrue(passwordProblem("Sea Lease1")!!.startsWith("Include at least one special character"))
        assertEquals(listOf(true, true, true, false), passwordChecks("SeaLease1").map { it.second })
    }

    @Test
    fun `emails and referral codes`() {
        assertNull(emailProblem("investor@example.com"))
        assertEquals("Enter a valid email address", emailProblem("investor@example"))
        assertTrue(REFERRAL_CODE.matches("AB23CD45"))
        // No 0, 1, I or O: they are easily misread.
        assertTrue(!REFERRAL_CODE.matches("AB01CD45"))
    }

    @Test
    fun `links from emails open their screens`() {
        val params = mapOf("token" to "tok-123", "email" to "a@b.co", "ref" to "ab23cd45xyz")
        assertEquals(IncomingLinks.Link.Invitation("tok-123"), IncomingLinks.parse("/invitation", params::get))
        assertEquals(IncomingLinks.Link.VerifyEmail("tok-123", "a@b.co"), IncomingLinks.parse("/verify-email/", params::get))
        assertEquals(IncomingLinks.Link.ResetPassword("a@b.co"), IncomingLinks.parse("/reset-password", params::get))
        assertEquals(IncomingLinks.Link.Register("AB23CD45"), IncomingLinks.parse("/register", params::get))
        assertNull(IncomingLinks.parse("/invitation", emptyMap<String, String>()::get))
        assertNull(IncomingLinks.parse("/withdrawals", params::get))
    }

    @Test
    fun `an invitation token from a pasted link`() {
        assertEquals("Zx9_abcdEFGH-12345", IncomingLinks.invitationToken("Open: https://www.sealease.in/invitation?token=Zx9_abcdEFGH-12345 today"))
        assertEquals("Zx9_abcdEFGH-12345", IncomingLinks.invitationToken("  Zx9_abcdEFGH-12345 "))
        assertNull(IncomingLinks.invitationToken("hello"))
    }
}
