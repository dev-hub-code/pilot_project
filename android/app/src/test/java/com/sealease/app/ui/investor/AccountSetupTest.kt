package com.sealease.app.ui.investor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountSetupTest {

    @Test
    fun `a new account has its email confirmed and three steps left`() {
        assertEquals(AccountSetup(1, "Add your personal details", SetupState.IN_PROGRESS),
            accountSetup(emailVerified = true, personalDone = false, kycStatus = "NOT_SUBMITTED", bankAdded = false))
    }

    @Test
    fun `an unconfirmed email comes first`() {
        assertEquals(AccountSetup(0, "Confirm your email", SetupState.CONFIRM_EMAIL),
            accountSetup(emailVerified = false, personalDone = false, kycStatus = "NOT_SUBMITTED", bankAdded = false))
    }

    @Test
    fun `documents under review with nothing else to do leave no next step`() {
        assertEquals(AccountSetup(4, null, SetupState.UNDER_REVIEW),
            accountSetup(emailVerified = true, personalDone = true, kycStatus = "PENDING", bankAdded = true))
        assertEquals(AccountSetup(3, "Add a bank account", SetupState.IN_PROGRESS),
            accountSetup(emailVerified = true, personalDone = true, kycStatus = "PENDING", bankAdded = false))
    }

    @Test
    fun `rejected documents ask for the identity step again`() {
        assertEquals(AccountSetup(3, "Verify your identity", SetupState.REJECTED),
            accountSetup(emailVerified = true, personalDone = true, kycStatus = "REJECTED", bankAdded = true))
    }

    @Test
    fun `a finished account, or one whose details could not be read, shows no card`() {
        assertNull(accountSetup(emailVerified = true, personalDone = true, kycStatus = "APPROVED", bankAdded = true))
        assertNull(accountSetup(emailVerified = true, personalDone = null, kycStatus = null, bankAdded = null))
    }
}
