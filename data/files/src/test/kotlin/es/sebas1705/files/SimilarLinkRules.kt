package es.sebas1705.files

import es.sebas1705.files.graph.ConceptCompiler
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The rules of a `similar` link in the sources (spec section 7), as `similarRules` in `scripts/words/lib.mjs` applies
 * them: two different words (not clue-only) of one category, labelled in the language of the link, that are not
 * synonyms (no synonym clue between them, either way round, and not written the same).
 */
object SimilarLinkRules {

    const val TYPE = ConceptCompiler.SIMILAR

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.content
    private fun JsonObject.strings(key: String) = this[key]?.jsonArray?.map { it.jsonPrimitive.content }
    private fun JsonObject.obj(key: String) = this[key]?.jsonObject ?: JsonObject(emptyMap())

    private fun label(concept: JsonObject, lang: String): JsonObject? {
        val labels = concept.obj("labels")
        labels[lang]?.let { return it.jsonObject }
        if (concept["translatable"] != JsonPrimitive(false)) return null
        return (labels["es"] ?: labels["en"] ?: labels.values.firstOrNull())?.jsonObject
    }

    private fun texts(concept: JsonObject, lang: String): List<String> {
        val label = label(concept, lang) ?: return emptyList()
        return (label.strings("aliases").orEmpty() + label.str("text").orEmpty()).map(ConceptCompiler::norm)
    }

    private fun hintsSynonym(concept: JsonObject, lang: String, texts: List<String>) =
        concept.obj("hints")[lang]?.jsonArray.orEmpty().map { it.jsonObject }
            .any { it.str("type") == "synonym" && ConceptCompiler.norm(it.str("t").orEmpty()) in texts }

    private fun synonymTexts(a: JsonObject, b: JsonObject) = ConceptCompiler.LANGUAGES.any { lang ->
        val ofA = texts(a, lang)
        val ofB = texts(b, lang)
        ofA.any { it in ofB } || hintsSynonym(a, lang, ofB) || hintsSynonym(b, lang, ofA)
    }

    private fun labelled(a: JsonObject, b: JsonObject, langs: List<String>?): Boolean {
        val both = { lang: String -> label(a, lang) != null && label(b, lang) != null }
        return if (langs == null) ConceptCompiler.LANGUAGES.any(both) else langs.isNotEmpty() && langs.all(both)
    }

    private fun reason(a: JsonObject, b: JsonObject, langs: List<String>?, synonymLinks: Set<Set<String?>>): String? {
        val categories = b.strings("categories").orEmpty()
        return when {
            a.str("id") == b.str("id") -> "a concept is not similar to itself"
            listOf(a, b).any { it.str("clueOnly") == "true" } -> "a clue-only concept is never a secret word"
            !labelled(a, b, langs) -> "both concepts need a label in the language of the link"
            a.strings("categories").orEmpty().none { it in categories } -> "similar words must share a category"
            setOf(a.str("id"), b.str("id")) in synonymLinks || synonymTexts(a, b) -> "synonyms cannot be similar words"
            else -> null
        }
    }

    /** One line per broken rule; empty when every `similar` link and hint is fine. */
    fun offenders(concepts: List<JsonObject>, links: List<JsonObject>): List<String> {
        val byId = concepts.associateBy { it.str("id") }
        val synonymLinks = links.filter { it.str("type") == "synonym" }.map { setOf(it.str("from"), it.str("to")) }.toSet()
        val badLinks = links.filter { it.str("type") == TYPE }.mapNotNull { link ->
            val a = byId[link.str("from")]
            val b = byId[link.str("to")]
            val reason = if (a == null || b == null) "unknown concept" else reason(a, b, link.strings("langs"), synonymLinks)
            reason?.let { "${link.str("from")} ~ ${link.str("to")}: $it" }
        }
        val badHints = concepts.filter { c ->
            c.obj("hints").values.any { hints -> hints.jsonArray.any { it.jsonObject.str("type") == TYPE } }
        }.map { "${it.str("id")}: similar is a link type, not a clue type" }
        return badLinks + badHints
    }
}
