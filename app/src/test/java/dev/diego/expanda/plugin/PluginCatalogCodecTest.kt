package dev.diego.expanda.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginCatalogCodecTest {

    @Test
    fun `valid catalog yields entries with defaults applied`() {
        val entries = PluginCatalogCodec.parse(
            """
            {
              "schemaVersion": 1,
              "entries": [
                {"id": "acme.notes", "name": "Acme notes", "description": "Notes", "kind": "Pack", "docsUrl": "https://example.org/docs"},
                {"id": "acme.minimal", "name": "Minimal"}
              ]
            }
            """.trimIndent(),
        )

        assertEquals(2, entries.size)
        assertEquals("https://example.org/docs", entries[0].docsUrl)
        assertEquals(1, entries[1].minProtocolVersion)
        assertEquals("", entries[1].kind)
        assertNull(entries[1].docsUrl)
        assertTrue(entries[1].isCompatible)
    }

    @Test
    fun `entries without id or name are skipped and non-https links are dropped`() {
        val entries = PluginCatalogCodec.parse(
            """
            {"schemaVersion":1,"entries":[
              {"id":"","name":"No id"},
              {"id":"no.name","name":"  "},
              {"id":"http.docs","name":"Plain http","docsUrl":"http://example.org"}
            ]}
            """.trimIndent(),
        )

        assertEquals(listOf("http.docs"), entries.map { it.id })
        assertNull(entries.single().docsUrl)
    }

    @Test
    fun `entries needing a newer protocol are listed but flagged as incompatible`() {
        val entries = PluginCatalogCodec.parse(
            """{"schemaVersion":1,"entries":[{"id":"future","name":"Future","minProtocolVersion":99}]}""",
        )

        assertFalse(entries.single().isCompatible)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unknown schema version is rejected`() {
        PluginCatalogCodec.parse("""{"schemaVersion":2,"entries":[]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non json input is rejected`() {
        PluginCatalogCodec.parse("<html>not a catalog</html>")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `document without entries array is rejected`() {
        PluginCatalogCodec.parse("""{"schemaVersion":1}""")
    }
}
