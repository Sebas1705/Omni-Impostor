package es.sebas1705.main

import es.sebas1705.models.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLanguageSyncTest {

    @Test
    fun `nothing changes while the settings are not read yet`() {
        assertNull(languageTagToApply(desired = null, appliedTags = ""))
        assertNull(languageTagToApply(desired = null, appliedTags = "es"))
    }

    @Test
    fun `the chosen language is applied while the app follows the system`() {
        assertEquals("es", languageTagToApply(AppLanguage.Spanish, appliedTags = ""))
        assertEquals("en", languageTagToApply(AppLanguage.English, appliedTags = ""))
    }

    @Test
    fun `changing the language applies the new one`() {
        assertEquals("en", languageTagToApply(AppLanguage.English, appliedTags = "es"))
        assertEquals("es", languageTagToApply(AppLanguage.Spanish, appliedTags = "en"))
    }

    @Test
    fun `an applied language is left alone so the activity is not recreated again`() {
        assertNull(languageTagToApply(AppLanguage.Spanish, appliedTags = "es"))
        assertNull(languageTagToApply(AppLanguage.English, appliedTags = "en"))
    }

    @Test
    fun `region and case of the applied locale do not matter`() {
        assertNull(languageTagToApply(AppLanguage.Spanish, appliedTags = "es-ES"))
        assertNull(languageTagToApply(AppLanguage.English, appliedTags = "EN-us"))
    }

    @Test
    fun `only the preferred applied locale counts`() {
        assertNull(languageTagToApply(AppLanguage.Spanish, appliedTags = "es-ES,en-US"))
        assertEquals("es", languageTagToApply(AppLanguage.Spanish, appliedTags = "en-US,es-ES"))
    }
}
