package com.nestfinder.voice

import com.nestfinder.voice.actions.PhoneNumbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneSafetyTest {
    @Test fun emergency_numbers_are_blocked_in_every_common_format() {
        listOf("112", "100", "101", "102", "108", "911", "999", "000", "1098", "1091",
            "+91 112", "+91-100", "0112", "00112", "+1 911", "+44 999", "(112)", "1 1 2", "tel:112")
            .forEach { assertTrue("$it must be treated as emergency", PhoneNumbers.isEmergency(PhoneNumbers.sanitize(it) ?: it)) }
    }

    @Test fun any_short_service_code_is_blocked() {
        assertTrue(PhoneNumbers.isEmergency("123"))
        assertTrue(PhoneNumbers.isEmergency("55"))
        assertTrue(PhoneNumbers.isEmergency(""))
    }

    @Test fun ordinary_numbers_are_allowed() {
        listOf("9876543210", "+919876543210", "044 2345 6789", "+1 202 555 0143", "+44 20 7946 0958")
            .forEach { assertFalse("$it should be allowed", PhoneNumbers.isEmergency(it)) }
    }

    @Test fun spoken_digits_are_normalised_so_dictated_emergency_numbers_cannot_slip_through() {
        assertEquals("112", PhoneNumbers.sanitize("one one two"))
        assertEquals("100", PhoneNumbers.sanitize("ஒன்று பூஜ்யம் பூஜ்யம்"))
        assertEquals("108", PhoneNumbers.sanitize("௧௦௮"))
        assertTrue(PhoneNumbers.isEmergency(PhoneNumbers.sanitize("nine one one")!!))
    }

    @Test fun sanitize_rejects_ussd_letters_and_bad_lengths() {
        assertNull(PhoneNumbers.sanitize("*123#"))
        assertNull(PhoneNumbers.sanitize("#31#9876543210"))
        assertNull(PhoneNumbers.sanitize("98765abc10"))
        assertNull(PhoneNumbers.sanitize("1234567890123456"))
        assertNull(PhoneNumbers.sanitize(null))
        assertNull(PhoneNumbers.sanitize("  "))
        assertEquals("+919876543210", PhoneNumbers.sanitize("+91 98765-43210"))
    }

    @Test fun emergency_names_are_blocked() {
        listOf("police", "Police station", "ambulance", "emergency", "fire brigade", "போலீஸ்", "ஆம்புலன்ஸ்", "காவல் துறை")
            .forEach { assertTrue("$it", PhoneNumbers.isEmergencyName(it)) }
        listOf("Ravi", "Firefly Cafe", "Amma", null, "").forEach { assertFalse("$it", PhoneNumbers.isEmergencyName(it)) }
    }

    @Test fun masking_and_readback() {
        assertEquals("••••3210", PhoneNumbers.mask("98765 43210"))
        assertEquals("••••", PhoneNumbers.mask("123"))
        assertEquals("3 2 1 0", PhoneNumbers.speakable("3210"))
        assertTrue(PhoneNumbers.sameNumber("+91 98765 43210", "09876543210"))
    }
}
