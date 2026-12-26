package com.nestfinder.voice

import com.nestfinder.voice.actions.ContactEntry
import com.nestfinder.voice.actions.ContactMatcher
import com.nestfinder.voice.actions.ContactResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatcherTest {
    private fun e(id: Long, name: String, number: String, type: String? = "Mobile") = ContactEntry(id, name, number, type)

    private val book = listOf(
        e(1, "Ravi Kumar", "+91 98765 43210"),
        e(2, "Ravi Shankar", "+91 91234 56789"),
        e(3, "Priya", "98400 11111"),
        e(3, "Priya", "044 2222 3333", "Home"),
        e(4, "Amma", "99400 22222"),
        e(5, "அம்மா", "99400 33333"),
        e(6, "Suresh Babu", "90000 12345"),
    )

    @Test fun exact_single_match() {
        val r = ContactMatcher.resolve(listOf("Amma"), book) as ContactResolution.Single
        assertEquals("Amma", r.candidate.name)
    }

    @Test fun same_first_name_is_ambiguous_and_lists_both() {
        val r = ContactMatcher.resolve(listOf("Ravi"), book) as ContactResolution.Multiple
        assertEquals(setOf("Ravi Kumar", "Ravi Shankar"), r.candidates.map { it.name }.toSet())
    }

    @Test fun full_name_disambiguates() {
        val r = ContactMatcher.resolve(listOf("Ravi Shankar"), book) as ContactResolution.Single
        assertEquals("Ravi Shankar", r.candidate.name)
    }

    @Test fun contact_with_two_numbers_asks_which_number() {
        val r = ContactMatcher.resolve(listOf("Priya"), book) as ContactResolution.Multiple
        assertEquals(listOf("Mobile", "Home"), r.candidates.map { it.typeLabel })
    }

    @Test fun duplicate_number_in_different_formats_is_not_ambiguous() {
        val dup = listOf(e(1, "Meena", "+91 98765 43210"), e(1, "Meena", "098765 43210"))
        assertTrue(ContactMatcher.resolve(listOf("Meena"), dup) is ContactResolution.Single)
    }

    @Test fun speech_recognition_typos_still_match_fuzzy() {
        val r = ContactMatcher.resolve(listOf("Suresh Babo"), book) as ContactResolution.Single
        assertEquals("Suresh Babu", r.candidate.name)
        assertTrue(ContactMatcher.resolve(listOf("Preya"), book) is ContactResolution.Multiple) // Priya, two numbers
    }

    @Test fun word_order_does_not_matter() {
        val r = ContactMatcher.resolve(listOf("Kumar Ravi"), book) as ContactResolution.Single
        assertEquals("Ravi Kumar", r.candidate.name)
    }

    @Test fun tamil_name_and_latin_alternative() {
        assertEquals("அம்மா", (ContactMatcher.resolve(listOf("அம்மா"), book) as ContactResolution.Single).candidate.name)
        // Spoken in Tamil but saved in Latin: the model's transliteration is tried too and the best score wins.
        assertEquals("Amma", (ContactMatcher.resolve(listOf("அம்மா", "amma"), listOf(e(4, "Amma", "99400 22222"))) as ContactResolution.Single).candidate.name)
    }

    @Test fun unknown_or_blank_names_are_not_found() {
        assertEquals(ContactResolution.NotFound, ContactMatcher.resolve(listOf("Zebediah"), book))
        assertEquals(ContactResolution.NotFound, ContactMatcher.resolve(listOf("  "), book))
        assertEquals(ContactResolution.NotFound, ContactMatcher.resolve(emptyList(), book))
        assertEquals(ContactResolution.NotFound, ContactMatcher.resolve(listOf("Ravi"), emptyList()))
    }

    @Test fun never_returns_more_than_five_candidates() {
        val many = (1..9).map { e(it.toLong(), "Sam $it", "9000000000$it") }
        val r = ContactMatcher.resolve(listOf("Sam"), many) as ContactResolution.Multiple
        assertEquals(5, r.candidates.size)
    }
}
