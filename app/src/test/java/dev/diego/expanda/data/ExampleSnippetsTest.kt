package dev.diego.expanda.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleSnippetsTest {
    @Test
    fun `examples file contains portable matches with blank lines between them`() {
        val yaml = ExampleSnippets.file.content
        val matches = EspansoYamlCodec.decode(yaml, importsResolved = true).matches

        assertTrue(matches.size >= 30)
        assertTrue(matches.all(TextMatch::runsOnAndroid))
        assertTrue(matches.all(TextMatch::canEditVisually))
        assertTrue(yaml.contains("\n\n  - "))
    }

    @Test
    fun `base import helper adds examples import once`() {
        val updated = ExampleSnippets.baseWithImport(ExampleSnippets.emptyBaseContent())

        assertTrue(updated.contains("imports:"))
        assertTrue(updated.contains(ExampleSnippets.IMPORT_PATH))
        assertEquals(updated, ExampleSnippets.baseWithImport(updated))
    }

    @Test
    fun `tutorial expands the actual bundled greeting at the cursor`() {
        val example = EspansoYamlCodec.decode(ExampleSnippets.file.content, importsResolved = true)
            .matches.single { it.trigger == ExampleSnippets.TRIAL_TRIGGER }
        assertEquals("Hi " + example.replace, ExampleSnippets.expandTrial("Hi " + example.trigger))
        assertEquals(";hell", ExampleSnippets.expandTrial(";hell"))
    }

    @Test
    fun `an existing empty imports list never creates a duplicate key`() {
        val updated = ExampleSnippets.baseWithImport("imports: []\nmatches: []\n")
        assertEquals(1, updated.lineSequence().count { it.startsWith("imports:") })
        assertEquals(listOf(ExampleSnippets.IMPORT_PATH), EspansoYamlCodec.importPaths(updated))
    }
}
