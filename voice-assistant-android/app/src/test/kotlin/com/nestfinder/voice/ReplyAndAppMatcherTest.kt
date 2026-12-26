package com.nestfinder.voice

import com.nestfinder.voice.actions.AppMatcher
import com.nestfinder.voice.actions.ContactCandidate
import com.nestfinder.voice.actions.InstalledApp
import com.nestfinder.voice.actions.ReplyParser
import com.nestfinder.voice.actions.YesNo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplyParserTest {
    @Test fun english_yes_no() {
        listOf("yes", "Yeah sure", "okay go ahead", "confirm").forEach { assertEquals(it, YesNo.YES, ReplyParser.yesNo(it)) }
        listOf("no", "nope", "cancel", "don't", "never mind").forEach { assertEquals(it, YesNo.NO, ReplyParser.yesNo(it)) }
    }

    @Test fun tamil_yes_no() {
        listOf("ஆம்", "சரி", "ஆமாம்").forEach { assertEquals(YesNo.YES, ReplyParser.yesNo(it)) }
        listOf("இல்லை", "வேண்டாம்", "ரத்து").forEach { assertEquals(YesNo.NO, ReplyParser.yesNo(it)) }
    }

    @Test fun negative_always_wins_so_calls_are_never_placed_on_a_mixed_answer() {
        assertEquals(YesNo.NO, ReplyParser.yesNo("no, don't call, okay?"))
        assertEquals(YesNo.NO, ReplyParser.yesNo("yes... actually no"))
        assertEquals(YesNo.NO, ReplyParser.yesNo("சரி வேண்டாம்"))
    }

    @Test fun unclear_or_empty_is_unknown_not_yes() {
        assertEquals(YesNo.UNKNOWN, ReplyParser.yesNo("banana"))
        assertEquals(YesNo.UNKNOWN, ReplyParser.yesNo("   "))
        assertEquals(YesNo.UNKNOWN, ReplyParser.yesNo("what time is it"))
    }

    private val cands = listOf(
        ContactCandidate(1, "Ravi Kumar", "9876543210", "Mobile"),
        ContactCandidate(2, "Ravi Shankar", "9123456789", "Mobile"),
        ContactCandidate(2, "Ravi Shankar", "0442222333", "Work"),
    )

    @Test fun choose_by_ordinal() {
        assertEquals(0, ReplyParser.choiceIndex("the first one", cands))
        assertEquals(1, ReplyParser.choiceIndex("2", cands))
        assertEquals(2, ReplyParser.choiceIndex("number three", cands))
        assertEquals(1, ReplyParser.choiceIndex("இரண்டாவது", cands))
        assertNull(ReplyParser.choiceIndex("fourth", cands))
    }

    @Test fun choose_by_name_or_type_only_when_unique() {
        assertEquals(0, ReplyParser.choiceIndex("Kumar", cands))
        assertEquals(2, ReplyParser.choiceIndex("Shankar work", cands))
        assertNull(ReplyParser.choiceIndex("Ravi", cands))
        assertNull(ReplyParser.choiceIndex("hmm", cands))
    }
}

class AppMatcherTest {
    private val apps = listOf(
        InstalledApp("WhatsApp", "com.whatsapp"),
        InstalledApp("Google Maps", "com.google.android.apps.maps"),
        InstalledApp("YouTube", "com.google.android.youtube"),
        InstalledApp("YouTube Music", "com.google.android.apps.youtube.music"),
        InstalledApp("Chrome", "com.android.chrome"),
        InstalledApp("Clock", "com.google.android.deskclock"),
        InstalledApp("Nestfinder Voice", "com.nestfinder.voice"),
    )

    @Test fun exact_and_case_insensitive() {
        assertEquals("com.whatsapp", AppMatcher.best("whatsapp", apps)?.packageName)
        assertEquals("com.google.android.youtube", AppMatcher.best("YouTube", apps)?.packageName)
    }

    @Test fun aliases_and_partial_names() {
        assertEquals("com.google.android.apps.maps", AppMatcher.best("maps", apps)?.packageName)
        assertEquals("com.android.chrome", AppMatcher.best("browser", apps)?.packageName)
        assertEquals("com.google.android.apps.youtube.music", AppMatcher.best("youtube music", apps)?.packageName)
    }

    @Test fun tolerates_small_recognition_errors() {
        assertEquals("com.whatsapp", AppMatcher.best("whats app", apps)?.packageName)
        assertEquals("com.google.android.deskclock", AppMatcher.best("clok", apps)?.packageName)
    }

    @Test fun unknown_app_returns_null_and_never_opens_itself() {
        assertNull(AppMatcher.best("Photoshop Express", apps))
        assertNull(AppMatcher.best("", apps))
        assertNull(AppMatcher.best("nestfinder voice", apps, excludePackage = "com.nestfinder.voice"))
    }
}
