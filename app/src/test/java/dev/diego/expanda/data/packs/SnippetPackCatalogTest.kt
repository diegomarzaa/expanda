package dev.diego.expanda.data.packs

import dev.diego.expanda.data.CompatibilitySeverity
import dev.diego.expanda.data.EspansoYamlCodec
import dev.diego.expanda.data.MatchJsonCodec
import dev.diego.expanda.data.SourceEditMode
import dev.diego.expanda.data.EspansoSourceText
import dev.diego.expanda.plugin.BuiltInPlugins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SnippetPackCatalogTest {
    private val assets = File("src/main/assets")
    private val resources = File("src/main/res")
    private val library = SnippetPackLibrary { path -> File(assets, path).readText(Charsets.UTF_8) }
    private val locales = listOf("values", "values-es", "values-fr", "values-de", "values-pt-rBR")

    private fun yamlOf(pack: SnippetPack): String = library.yaml(pack, captureTargetId = "inbox")

    @Test
    fun `every bundled asset belongs to a catalog pack and every pack has its asset`() {
        val onDisk = File(assets, "packs").list().orEmpty().toSet()
        assertEquals(SnippetPackCatalog.packs.map { it.assetPath.removePrefix("packs/") }.toSet(), onDisk)
    }

    @Test
    fun `every pack parses as Espanso YAML without errors and stays visually editable`() {
        SnippetPackCatalog.packs.forEach { pack ->
            val yaml = yamlOf(pack)
            val result = EspansoYamlCodec.decode(yaml, pack.id, importsResolved = true)
            val errors = result.issues.filter { it.severity == CompatibilitySeverity.ERROR }
            assertTrue("${pack.id} has errors: $errors", errors.isEmpty())
            assertTrue("${pack.id} has no snippets", result.matches.isNotEmpty())
            result.matches.indices.forEach { index ->
                assertEquals(
                    "${pack.id} snippet #${index + 1} must be editable visually",
                    SourceEditMode.VISUAL,
                    EspansoSourceText.visualEditMode(yaml, index),
                )
            }
        }
    }

    @Test
    fun `triggers are unique inside each pack and across the whole catalog`() {
        val all = mutableListOf<String>()
        SnippetPackCatalog.packs.forEach { pack ->
            val triggers = library.summary(pack).triggers.map(SnippetPackPlanner::normalize)
            assertEquals("${pack.id} repeats a trigger", triggers.size, triggers.toSet().size)
            all += triggers
        }
        assertEquals("triggers repeat across packs", all.size, all.toSet().size)
    }

    @Test
    fun `every pack has localised title and description in all five locales`() {
        assertEquals(SnippetPackCatalog.packs.size, SnippetPackCatalog.packs.map { it.id }.toSet().size)
        val strings = locales.associateWith { File(resources, "$it/strings_snippets.xml").readText(Charsets.UTF_8) }
        val keys = SnippetPackCatalog.packs.flatMap { pack ->
            listOf("snp_pack_${pack.id}_title", "snp_pack_${pack.id}_desc")
        } + SnippetPackCategory.entries.map { category ->
            "snp_cat_" + when (category) {
                SnippetPackCategory.GETTING_STARTED -> "start"
                SnippetPackCategory.REPLIES -> "replies"
                SnippetPackCategory.DATES -> "dates"
                SnippetPackCategory.WORK -> "work"
                SnippetPackCategory.DEVELOPMENT -> "dev"
                SnippetPackCategory.PERSONAL -> "personal"
                SnippetPackCategory.INTEGRATIONS -> "integration"
            }
        }
        keys.forEach { key ->
            locales.forEach { locale ->
                assertTrue("$key missing in $locale", strings.getValue(locale).contains("name=\"$key\""))
            }
        }
    }

    @Test
    fun `every category has at least one pack`() {
        SnippetPackCategory.entries.forEach { category ->
            assertTrue("$category has no pack", SnippetPackCatalog.packs.any { it.category == category })
        }
    }

    @Test
    fun `capture pack writes the chosen destination into every snippet and needs one`() {
        val capture = SnippetPackCatalog.byId("quick_capture_notes")!!
        assertEquals(BuiltInPlugins.QUICK_CAPTURE, capture.requiresPluginId)

        val yaml = library.yaml(capture, captureTargetId = "inbox")
        assertFalse(yaml.contains(SnippetPackCatalog.CAPTURE_TARGET_PLACEHOLDER))
        val matches = EspansoYamlCodec.decode(yaml, importsResolved = true).matches
        assertTrue(matches.isNotEmpty())
        assertTrue(matches.all { it.captureTargetId == "inbox" && it.captureOnly })
        val rewritten = EspansoYamlCodec.decode(EspansoYamlCodec.encode(matches).yaml, importsResolved = true).matches
        assertEquals(matches.map { it.captureOnly }, rewritten.map { it.captureOnly })
        assertTrue(matches.all { MatchJsonCodec.decode(MatchJsonCodec.encode(it)).captureOnly })

        assertTrue(runCatching { library.yaml(capture, captureTargetId = null) }.isFailure)
        assertTrue(runCatching { library.yaml(capture, captureTargetId = "bad id!") }.isFailure)

        SnippetPackCatalog.packs.filter { it.requiresPluginId == null }.forEach { pack ->
            val plain = EspansoYamlCodec.decode(library.yaml(pack), importsResolved = true).matches
            assertTrue("${pack.id} must not carry a capture hook", plain.all { it.captureTargetId == null })
        }
    }

    @Test
    fun `capture pack is listed only with an active plugin and a destination`() {
        fun listed(active: Set<String>, target: String?) = buildSnippetPackCatalogState(
            library = library,
            snippets = emptyList(),
            sourceFiles = emptyList(),
            activePluginIds = active,
            captureTargetName = target,
        ).entries.any { it.pack.id == "quick_capture_notes" }

        assertFalse(listed(emptySet(), "Inbox"))
        assertFalse(listed(setOf(BuiltInPlugins.QUICK_CAPTURE), null))
        assertTrue(listed(setOf(BuiltInPlugins.QUICK_CAPTURE), "Inbox"))
    }

    @Test
    fun `a pack is installed only when all of its triggers already exist`() {
        val dates = SnippetPackCatalog.byId("dates_times")!!
        val triggers = library.summary(dates).triggers

        fun entryFor(owned: List<OwnedTriggers>) = buildSnippetPackCatalogState(
            library, owned, emptyList(), emptySet(), null,
        ).entries.first { it.pack.id == dates.id }

        val complete = entryFor(listOf(OwnedTriggers(triggers, "base.yml")))
        assertTrue(complete.installed)
        assertFalse("snippets the user wrote are not removable by the pack", complete.removable)

        val partial = entryFor(listOf(OwnedTriggers(triggers.take(1), "base.yml")))
        assertFalse(partial.installed)
    }

    @Test
    fun `removable only when a snippet came from the pack file`() {
        val dates = SnippetPackCatalog.byId("dates_times")!!
        val triggers = library.summary(dates).triggers
        val entry = buildSnippetPackCatalogState(
            library,
            listOf(OwnedTriggers(triggers, dates.sourcePath)),
            emptyList(),
            emptySet(),
            null,
        ).entries.first { it.pack.id == dates.id }
        assertTrue(entry.installed)
        assertTrue(entry.removable)
    }

    @Test
    fun `legacy examples file is reported so it can be removed`() {
        val state = buildSnippetPackCatalogState(library, emptyList(), listOf("_examples.yml"), emptySet(), null)
        assertTrue(state.legacyExamplesPresent)
        assertFalse(buildSnippetPackCatalogState(library, emptyList(), listOf("base.yml"), emptySet(), null).legacyExamplesPresent)
    }
}
