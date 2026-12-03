package es.sebas1705.main

import es.sebas1705.models.AppLanguage
import java.util.Locale

/**
 * Decides which language tag has to be handed to AppCompat so the app follows the language chosen in
 * settings.
 *
 * The answer only depends on what the platform reports as applied, never on what was requested before:
 * a remembered "already applied" value can outlive the locale it describes (rotation, process death).
 *
 * @param desired [AppLanguage]: language stored in settings, or `null` while they are still being read
 * @param appliedTags [String]: comma separated tags of the current application locales, empty when the
 *   app follows the system language
 *
 * @return [String]?: the tag to apply, or `null` when nothing has to change
 *
 * @since 1.5.1
 * @author Sebas1705 02/12/2026
 */
internal fun languageTagToApply(desired: AppLanguage?, appliedTags: String): String? {
    if (desired == null) return null
    val appliedLanguage = Locale.forLanguageTag(appliedTags.substringBefore(',').trim()).language
    return desired.code.takeUnless { it.equals(appliedLanguage, ignoreCase = true) }
}
