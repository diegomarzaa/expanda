package dev.diego.expanda.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageTest {
    @Test
    fun missingOrUnknownStoredTagFallsBackToSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStoredTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStoredTag("xx-unknown"))
    }

    @Test
    fun everyOfferedLanguageRoundTripsThroughItsStoredTag() {
        AppLanguage.entries.filter { it != AppLanguage.SYSTEM }.forEach { language ->
            assertEquals(language, AppLanguage.fromStoredTag(language.tag))
        }
    }

    @Test
    fun systemLocalesMapToTheClosestOfferedLanguage() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLocaleTag("en-US"))
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromLocaleTag("de_DE"))
        assertEquals(AppLanguage.PORTUGUESE_BRAZIL, AppLanguage.fromLocaleTag("pt-BR"))
    }

    @Test
    fun unofferedRegionsAndBlankTagsFollowTheSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLocaleTag("pt-PT"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLocaleTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLocaleTag(null))
    }

    @Test
    fun nativeNamesAreNonBlankForEveryConcreteLanguage() {
        assertTrue(AppLanguage.entries.filter { it != AppLanguage.SYSTEM }.all { it.nativeName.isNotBlank() })
    }
}
