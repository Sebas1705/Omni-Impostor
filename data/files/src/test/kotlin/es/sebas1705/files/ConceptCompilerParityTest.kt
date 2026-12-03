package es.sebas1705.files

import es.sebas1705.files.graph.ConceptCompiler
import es.sebas1705.files.graph.ConceptLink
import es.sebas1705.files.graph.ConceptMap
import es.sebas1705.files.graph.ConceptMapParser
import es.sebas1705.files.json.WordsJson
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The Kotlin compiler (used by the app) and `scripts/words/lib.mjs` (used to author and report) must produce the same
 * words from the same map. `scripts/words/fixtures/graph` holds a small map that exercises every rule (hubs, aliases,
 * proper names, clue-only topics, language-restricted links, ratings, drafts, unknown link types) and the lists Node
 * compiles it to; `node scripts/words/compile.mjs --check` keeps those lists current.
 */
class ConceptCompilerParityTest {

    private val dir: File = listOf("../../scripts/words/fixtures/graph", "scripts/words/fixtures/graph")
        .map(::File).first { it.isDirectory }

    private val json = Json { ignoreUnknownKeys = true }

    private val map by lazy {
        ConceptMapParser.parse(
            File(dir, "concepts.jsonl").inputStream(),
            File(dir, "links.jsonl").inputStream(),
            File(dir, "ratings.jsonl").inputStream()
        )
    }

    private fun expected(lang: String) =
        json.decodeFromString<WordsJson>(File(dir, "expected_$lang.json").readText().removePrefix("\uFEFF")).words

    @Test
    fun `spanish words equal the node compile`() = assertEquals(expected("es"), ConceptCompiler.compile(map, "es"))

    @Test
    fun `difficulty is carried by rated words only and unknown levels are dropped`() {
        val levels = ConceptCompiler.compile(map, "es").associate { it.conceptId to it.difficulty }
        assertEquals(1, levels.getValue("lion"))
        assertEquals(3, levels.getValue("tiger"))
        assertEquals(null, levels.getValue("cat"))
        assertEquals(null, levels.getValue("only-es"))
    }

    @Test
    fun `english words equal the node compile`() = assertEquals(expected("en"), ConceptCompiler.compile(map, "en"))

    @Test
    fun `similar words are listed best first in both directions`() {
        val spanish = ConceptCompiler.compile(map, "es").associate { it.conceptId to it.similar }
        val english = ConceptCompiler.compile(map, "en").associate { it.conceptId to it.similar }
        // the lion chose the tiger, the zoo and the cat (Spanish only) before the thin one; others chose it too
        assertEquals(listOf("Tigre", "El zoo", "Gato"), spanish.getValue("lion"))
        assertEquals(listOf("Tiger", "The zoo", "Thin"), english.getValue("lion"))
        assertEquals(listOf("Lion"), english.getValue("cat"))
        assertEquals(emptyList<String>(), spanish.getValue("only-es"))
    }

    @Test
    fun `similar links never change the clues`() {
        val without = ConceptMap(map.concepts, map.links.filter { it.type != ConceptCompiler.SIMILAR }, map.ratings)
        // far more incoming links than the eight after which a clue counts as a hub: they must not count
        val piled = ConceptMap(
            map.concepts,
            map.links + List(PILE) { ConceptLink("tiger", "lion", ConceptCompiler.SIMILAR) },
            map.ratings
        )
        ConceptCompiler.LANGUAGES.forEach { lang ->
            val plain = ConceptCompiler.compile(without, lang)
            assertEquals(plain, ConceptCompiler.compile(map, lang).map { it.copy(similar = emptyList()) })
            assertEquals(plain, ConceptCompiler.compile(piled, lang).map { it.copy(similar = emptyList()) })
        }
    }

    private companion object {
        const val PILE = 50
    }
}
