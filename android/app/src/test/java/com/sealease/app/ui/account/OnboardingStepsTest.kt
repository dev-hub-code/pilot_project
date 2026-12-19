package com.sealease.app.ui.account

import org.junit.Assert.assertEquals
import org.junit.Test

class OnboardingStepsTest {

    private fun statuses(emailVerified: Boolean, personalDone: Boolean, kycStatus: String?, bankAdded: Boolean) =
        onboardingSteps(emailVerified, personalDone, kycStatus, bankAdded).map { it.status }

    @Test
    fun `a new account has its details up next and the rest later`() {
        assertEquals(listOf(StepStatus.DONE, StepStatus.UP_NEXT, StepStatus.LATER, StepStatus.LATER),
            statuses(true, false, "NOT_SUBMITTED", false))
    }

    @Test
    fun `documents under review count as done, so the bank account is up next`() {
        assertEquals(listOf(StepStatus.DONE, StepStatus.DONE, StepStatus.UNDER_REVIEW, StepStatus.UP_NEXT),
            statuses(true, true, "PENDING", false))
    }

    @Test
    fun `rejected documents are to do again`() {
        assertEquals(listOf(StepStatus.DONE, StepStatus.DONE, StepStatus.NOT_APPROVED, StepStatus.LATER),
            statuses(true, true, "REJECTED", false))
    }

    @Test
    fun `a finished account has every step done`() {
        assertEquals(List(4) { StepStatus.DONE }, statuses(true, true, "APPROVED", true))
    }
}
