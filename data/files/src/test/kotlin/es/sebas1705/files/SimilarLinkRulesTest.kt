package es.sebas1705.files

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** The real map has to pass [SimilarLinkRules]; this checks that the rules reject what they should. */
class SimilarLinkRulesTest {

    private fun objects(vararg lines: String): List<JsonObject> = lines.map { Json.parseToJsonElement(it).jsonObject }

    private fun concept(id: String, es: String, extra: String = "", category: String = "animals") =
        """{"id":"$id","labels":{"es":{"text":"$es"}},"categories":["$category"]$extra}"""

    private val concepts = objects(
        concept("tiger", "Tigre"),
        concept("lion", "León"),
        concept("cat", "Gato", ""","hints":{"es":[{"t":"el minino","type":"synonym"}]}"""),
        concept("kitty", "Minino"),
        concept("puma", "Puma"),
        concept("cougar", "El puma"),
        concept("dog", "Perro"),
        concept("hound", "Sabueso"),
        concept("piano", "Piano", category = "music"),
        concept("topic", "Fauna", ""","clueOnly":true"""),
    )

    private fun link(from: String, to: String, extra: String = "", type: String = "similar") =
        """{"from":"$from","to":"$to","type":"$type"$extra}"""

    private fun offenders(vararg links: String) = SimilarLinkRules.offenders(concepts, objects(*links))

    @Test
    fun `two words of a category pass in either direction`() {
        assertEquals(emptyList<String>(), offenders(link("tiger", "lion"), link("lion", "tiger", ""","langs":["es"]""")))
    }

    @Test
    fun `each rule rejects its case`() {
        val cases = listOf(
            link("tiger", "tiger") to "itself",
            link("tiger", "nobody") to "unknown concept",
            link("tiger", "topic") to "clue-only",
            link("tiger", "lion", ""","langs":["en"]""") to "label in the language",
            link("tiger", "lion", ""","langs":[]""") to "label in the language",
            link("tiger", "piano") to "share a category",
            link("cat", "kitty") to "synonyms",
            link("kitty", "cat") to "synonyms",
            link("puma", "cougar") to "synonyms",
        )
        cases.forEach { (line, expected) ->
            val found = offenders(line)
            assertEquals("$line -> $found", 1, found.count { expected in it })
        }
    }

    @Test
    fun `a synonym link either way round excludes the pair`() {
        val found = offenders(link("hound", "dog", type = "synonym"), link("dog", "hound"))
        assertEquals(listOf("dog ~ hound: synonyms cannot be similar words"), found)
    }

    @Test
    fun `similar is not a clue type`() {
        val hinted = objects(concept("fox", "Zorro", ""","hints":{"es":[{"t":"Lobo","type":"similar"}]}"""))
        assertEquals(listOf("fox: similar is a link type, not a clue type"), SimilarLinkRules.offenders(hinted, emptyList()))
    }
}
