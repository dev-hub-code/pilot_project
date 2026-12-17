package com.sealease.app.ui.account

import com.sealease.app.data.Address
import com.sealease.app.data.KycDocument
import com.sealease.app.data.KycSubmission
import com.sealease.app.data.Profile
import com.sealease.app.ui.investor.walletLabel
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountHelpersTest {

    @Test
    fun `a stored phone number shows without its dial code`() {
        assertEquals("9876543210", nationalNumber("+919876543210", "+91"))
        assertEquals("", nationalNumber(null, "+91"))
        assertEquals("447700900123", nationalNumber("+447700900123", "+91"))
    }

    @Test
    fun `an Aadhaar number is grouped as on the card`() {
        assertEquals("2345 6789 0124", formatAadhaar("234567890124"))
        assertEquals("2345 67", formatAadhaar("234567"))
    }

    @Test
    fun `the Aadhaar card is in only with its number and both sides`() {
        fun draft(number: String?, vararg purposes: String) = KycSubmission("k", "u", "DRAFT", "A", "B", aadhaarNumber = number,
            documents = purposes.mapIndexed { i, p -> KycDocument("d$i", p) })
        assertTrue(hasAadhaarCard(draft("234567890124", "KYC_AADHAAR_FRONT", "KYC_AADHAAR_BACK", "KYC_PAN_CARD")))
        assertFalse(hasAadhaarCard(draft("234567890124", "KYC_AADHAAR_CARD"))) // one image, from before
        assertFalse(hasAadhaarCard(draft("234567890124", "KYC_AADHAAR_FRONT")))
        assertFalse(hasAadhaarCard(draft(null, "KYC_SIGNATURE")))
        assertFalse(hasAadhaarCard(null))
    }

    @Test
    fun `the Aadhaar field keeps the cursor on the right digit across the spaces`() {
        val shown = AadhaarGrouping.filter(AnnotatedString("234567890124"))
        assertEquals("2345 6789 0124", shown.text.text)
        val map = shown.offsetMapping
        assertEquals(listOf(0, 1, 2, 3, 4, 6, 7, 8, 9, 11, 12, 13, 14), (0..12).map(map::originalToTransformed))
        (0..12).forEach { assertEquals(it, map.transformedToOriginal(map.originalToTransformed(it))) }
        assertEquals(4, map.transformedToOriginal(5)) // a tap just after a space
        val partial = AadhaarGrouping.filter(AnnotatedString("23456"))
        assertEquals("2345 6", partial.text.text)
        assertEquals(6, partial.offsetMapping.originalToTransformed(5))
    }

    @Test
    fun `personal details still needed match the backend's check`() {
        val blank = Profile(id = "u", email = "a@b.c")
        assertEquals(listOf("mobile phone", "date of birth", "nationality", "address"), blank.missingPersonalDetails)
        val done = blank.copy(phone = "+919876543210", dateOfBirth = "1990-01-01", nationality = "IN",
            address = Address("1 Street", null, "Mumbai", "Maharashtra", "400001", "IN"))
        assertEquals(emptyList<String>(), done.missingPersonalDetails)
    }

    @Test
    fun `wallets are named as on the website`() {
        assertEquals("Returns wallet", walletLabel("RENT_BANK"))
        assertEquals("Referral wallet", walletLabel("REFERRAL"))
    }
}
