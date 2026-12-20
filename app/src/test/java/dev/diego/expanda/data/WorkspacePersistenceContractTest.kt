package dev.diego.expanda.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * End-to-end persistence and migration contract tests using real Android SQLite + DataStore +
 * filesystem directories via Robolectric (no mocked repositories).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class WorkspacePersistenceContractTest {

    private fun withWorkspace(block: suspend (Context, ExpandaDatabase, MatchRepository, SettingsRepository, EspansoSourceRepository) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val db = ExpandaDatabase(context)
        val matchRepo = MatchRepository(db, Dispatchers.IO)
        val settingsRepo = SettingsRepository(context, scope)
        val sourceRepo = EspansoSourceRepository(context, matchRepo, settingsRepo, Dispatchers.IO)
        try {
            runBlocking {
                settingsRepo.resetLinkedFolderForTest()
                block(context, db, matchRepo, settingsRepo, sourceRepo)
            }
        } finally {
            scope.cancel()
            db.close()
        }
    }

    @Test
    fun `issue 18 full lifecycle imports 100 snippets, edits, restarts, rebuilds, exports, and reimports losslessly`() {
        val csvRows = buildString {
            appendLine("trigger,replacement,activation")
            for (i in 1..100) {
                val act = if (i % 2 == 0) "DELIMITER" else "IMMEDIATE"
                appendLine("\":item$i\",\"Replacement value #$i line1\",$act")
            }
        }
        val parsed = CsvCodec.decode(csvRows)
        assertEquals(100, parsed.size)

        lateinit var exportedYaml: String
        var filesDirPath = ""
        withWorkspace { context, _, matchRepo, _, sourceRepo ->
            filesDirPath = context.filesDir.absolutePath
            matchRepo.refresh()
            sourceRepo.initialize()

            sourceRepo.importMatchesAsSourceFile(parsed, baseName = "bulk-100.csv")
            assertEquals(100, matchRepo.matches.value.size)

            val edited = matchRepo.matches.value.first { it.trigger == ":item42" }.copy(
                replacements = listOf("Edited replacement #42!"),
                tags = setOf("edited", "ops"),
                includedPackages = setOf("com.notes.app"),
            )
            sourceRepo.saveMatch(edited)
            assertEquals("Edited replacement #42!", matchRepo.matches.value.first { it.trigger == ":item42" }.replace)

            // Simulate app restart & SQLite projection rebuild from source files
            sourceRepo.reconcileSources()
            val afterRebuild = matchRepo.matches.value
            assertEquals(100, afterRebuild.size)
            val preserved42 = afterRebuild.first { it.trigger == ":item42" }
            assertEquals("Edited replacement #42!", preserved42.replace)
            assertEquals(setOf("edited", "ops"), preserved42.tags)
            assertEquals(setOf("com.notes.app"), preserved42.includedPackages)

            // Export, reset everything, and re-import
            exportedYaml = sourceRepo.exportAll(strictEspanso = false).yaml
            assertTrue(exportedYaml.isNotBlank())

            sourceRepo.reset()
            matchRepo.replace(emptyList())
            assertEquals(0, matchRepo.matches.value.size)

            val reDecoded = EspansoYamlCodec.decode(exportedYaml, "reimport.yml", true)
            assertEquals(100, reDecoded.matches.size)
            sourceRepo.importFiles(
                listOf(EspansoSourceFile("base.yml", exportedYaml)),
                replaceAll = true,
            )
            assertEquals(100, matchRepo.matches.value.size)
            assertEquals("Edited replacement #42!", matchRepo.matches.value.first { it.trigger == ":item42" }.replace)
            assertTrue(File(filesDirPath, "espanso-match").exists())
        }
    }

    @Test
    fun `upgrading from 0_3_2 v5 database preserves literal foo placeholders and migrates DATE safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("expanda.db")
        dbFile.parentFile?.mkdirs()

        // Create a realistic v5 database (pre-0.4.0 schema lacking v6 columns and counter_state).
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            """
            CREATE TABLE matches (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                payload TEXT NOT NULL,
                usage_count INTEGER NOT NULL DEFAULT 0,
                template_index INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        rawDb.execSQL(
            """
            CREATE TABLE expansion_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                match_id INTEGER NOT NULL,
                package_name TEXT NOT NULL,
                expanded_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        rawDb.execSQL(
            """
            CREATE TABLE clipboard_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                pinned INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        val matchWithTokens = TextMatch(
            id = 1L,
            triggers = listOf(MatchTrigger(":legacy")),
            replacements = listOf("Date={DATE} JSON={foo} Clip={CLIPBOARD}"),
        )
        rawDb.execSQL(
            "INSERT INTO matches(id, payload, usage_count, template_index, created_at, updated_at) VALUES(1, ?, 7, 0, 1000, 1000)",
            arrayOf(MatchJsonCodec.encode(matchWithTokens)),
        )
        // Orphan log row & valid log row already present from 0.3.2
        rawDb.execSQL("INSERT INTO expansion_log(match_id, package_name, expanded_at) VALUES(1, 'com.chat', 5000)")
        rawDb.execSQL("INSERT INTO clipboard_history(text, created_at, pinned) VALUES('copied item', 4000, 0)")
        rawDb.version = 5
        rawDb.close()

        withWorkspace { _, _, matchRepo, settingsRepo, sourceRepo ->
            matchRepo.refresh()
            sourceRepo.initialize()

            assertTrue(settingsRepo.currentSettings().legacyMigrationCompleted)
            val migrated = matchRepo.matches.value.firstOrNull { it.trigger == ":legacy" }
            assertNotNull(migrated)
            assertTrue(migrated!!.replace.contains("{foo}"))
            assertFalse(migrated.replace.contains("{DATE}"))
            assertTrue(migrated.replace.contains("{{"))
            val verifyDb = ExpandaDatabase(context)
            try {
                assertEquals("copied item", verifyDb.latestClipboardText())
            } finally {
                verifyDb.close()
            }
        }
    }

    @Test
    fun `import conflict strategies skip, keep_both, overwrite, and undo restore prior workspace`() {
        withWorkspace { _, _, matchRepo, _, sourceRepo ->
            matchRepo.refresh()
            sourceRepo.initialize()
            sourceRepo.saveMatch(TextMatch(triggers = listOf(MatchTrigger(":sig")), replacements = listOf("Original")))
            sourceRepo.saveMatch(TextMatch(triggers = listOf(MatchTrigger(":keep")), replacements = listOf("Stay")))

            val incoming = listOf(
                TextMatch(triggers = listOf(MatchTrigger(":sig")), replacements = listOf("Overwritten")),
                TextMatch(triggers = listOf(MatchTrigger(":new")), replacements = listOf("Brand new")),
            )

            val report = sourceRepo.analyzeImportConflicts(incoming)
            assertEquals(2, report.totalIncoming)
            assertEquals(1, report.newCount)
            assertEquals(listOf(":sig"), report.conflicting.map { it.trigger })

            // 1) SKIP_EXISTING preserves Original and imports only :new
            sourceRepo.importMatchesAsSourceFile(incoming, "pack.csv", ImportConflictStrategy.SKIP_EXISTING)
            assertEquals("Original", matchRepo.matches.value.first { it.trigger == ":sig" }.replace)
            assertEquals("Brand new", matchRepo.matches.value.first { it.trigger == ":new" }.replace)
            assertTrue(sourceRepo.canUndoLastImport.value)

            // Undo restores workspace before SKIP_EXISTING
            sourceRepo.undoLastImport()
            assertFalse(sourceRepo.canUndoLastImport.value)
            assertEquals(2, matchRepo.matches.value.size)
            assertEquals(null, matchRepo.matches.value.firstOrNull { it.trigger == ":new" })

            // 2) KEEP_BOTH imports renamed trigger without clobbering :sig
            sourceRepo.importMatchesAsSourceFile(incoming, "pack2.csv", ImportConflictStrategy.KEEP_BOTH)
            assertEquals("Original", matchRepo.matches.value.first { it.trigger == ":sig" }.replace)
            assertTrue(matchRepo.matches.value.any { it.trigger.startsWith(":sig-import") && it.replace == "Overwritten" })

            sourceRepo.undoLastImport()

            // 3) OVERWRITE_EXISTING replaces :sig cleanly across files, undo reverts everything
            sourceRepo.importMatchesAsSourceFile(incoming, "pack3.csv", ImportConflictStrategy.OVERWRITE_EXISTING)
            assertEquals(1, matchRepo.matches.value.count { it.trigger == ":sig" })
            assertEquals("Overwritten", matchRepo.matches.value.first { it.trigger == ":sig" }.replace)

            sourceRepo.undoLastImport()
            assertEquals("Original", matchRepo.matches.value.first { it.trigger == ":sig" }.replace)
        }
    }

    @Test
    fun `workspace initialization reads persisted settings even when the UI collector is delayed`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Deliberately never run this dispatcher: file persistence must not depend on UI collection.
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher())
        val db = ExpandaDatabase(context)
        val matchRepo = MatchRepository(db, Dispatchers.IO)
        val settingsRepo = SettingsRepository(context, scope)
        val sourceRepo = EspansoSourceRepository(context, matchRepo, settingsRepo, Dispatchers.IO)
        try {
            withTimeout(10_000) {
                settingsRepo.clearAllForTest()
                settingsRepo.markLegacyMigrationCompleted()
                val root = File(context.filesDir, "espanso-match")
                root.deleteRecursively()
                File(context.filesDir, "espanso-match-old").deleteRecursively()
                root.mkdirs()
                File(root, "base.yml").writeText("matches:\n  - trigger: \":safe\"\n    replace: \"Keep me\"\n")
                matchRepo.refresh()

                settingsRepo.setEspansoFolderUri("content://com.android.externalstorage.documents/tree/primary%3ARevoked")
                assertEquals(null, settingsRepo.settings.value.espansoFolderUri)
                sourceRepo.initialize()
                assertTrue(sourceRepo.workspace.value.linked)
                assertEquals("Keep me", matchRepo.matches.value.first { it.trigger == ":safe" }.replace)

                settingsRepo.reset()
                sourceRepo.initialize()
                assertFalse(sourceRepo.workspace.value.linked)
                assertEquals("Keep me", matchRepo.matches.value.first { it.trigger == ":safe" }.replace)
            }
        } finally {
            scope.cancel()
            db.close()
        }
    }

    @Test
    fun `real format fixtures import cleanly while corrupt yaml and SAF permission loss never wipe valid data`() {
        val texpandJson = """
            {"phrases":[{"shortcut":":tx","phraseText":"Hello Texpand","description":"Greeting","expandImmediately":true}]}
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val texpandRes = ExternalImporters.importBytes("texpand.json", texpandJson)
        assertEquals(":tx", texpandRes.matches.single().trigger)

        val typingHeroCsv = "keyword,snippet\n:th,\"Typing Hero snippet\"\n".toByteArray(Charsets.UTF_8)
        val thRes = ExternalImporters.importBytes("typinghero.csv", typingHeroCsv)
        assertEquals(":th", thRes.matches.single().trigger)

        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("package.yml"))
                zos.write("matches:\n  - trigger: \":hub\"\n    replace: \"From Hub\"\n".toByteArray())
                zos.closeEntry()
            }
            out.toByteArray()
        }
        val hubRes = ExternalImporters.importBytes("demo-pack.zip", zipBytes)
        assertEquals(":hub", hubRes.matches.single().trigger)

        // Interrupted snapshot recovery & corrupt sibling YAML resilience
        val context = ApplicationProvider.getApplicationContext<Context>()
        val matchRoot = File(context.filesDir, "espanso-match")
        val oldDir = File(context.filesDir, "espanso-match-old")
        matchRoot.deleteRecursively()
        oldDir.mkdirs()
        File(oldDir, "base.yml").writeText(
            "matches:\n  - trigger: \":safe\"\n    replace: \"Recovered cleanly\"\n",
        )
        // Add a syntactically broken file next to valid base.yml
        File(oldDir, "broken.yml").writeText("matches:\n  - trigger: [unclosed\n")

        withWorkspace { _, _, matchRepo, settingsRepo, sourceRepo ->
            matchRepo.refresh()
            sourceRepo.initialize()
            assertEquals("Recovered cleanly", matchRepo.matches.value.firstOrNull { it.trigger == ":safe" }?.replace)

            // Simulate revoked SAF URI on an otherwise unaccessible folder: internal snapshot stays intact
            settingsRepo.setEspansoFolderUri("content://com.android.externalstorage.documents/tree/primary%3ARevoked")
            sourceRepo.initialize()
            assertEquals("Recovered cleanly", matchRepo.matches.value.firstOrNull { it.trigger == ":safe" }?.replace)
            assertTrue(sourceRepo.workspace.value.linked)
        }
    }

    @Test
    fun `issue 18 recovers SQLite-only imports alongside existing YAML exactly once`() {
        withWorkspace { context, _, matches, settings, sources ->
            matches.refresh()
            sources.initialize()
            sources.saveMatch(TextMatch(triggers = listOf(MatchTrigger(":yaml")), replacements = listOf("Original")))
            val before = sources.files.value.toList()
            // Simulate a 0.3.2 import that never acquired a source path.
            matches.save(TextMatch(triggers = listOf(MatchTrigger(":csv")), replacements = listOf("Literal {foo}")))
            val reopened = EspansoSourceRepository(context, matches, settings, Dispatchers.IO)
            reopened.initialize()
            assertTrue(reopened.files.value.containsAll(before))
            val recovered = matches.matches.value.single { it.trigger == ":csv" }
            assertNotNull(recovered.sourceFile)
            assertEquals("Literal {foo}", recovered.replace)
            reopened.saveMatch(recovered.copy(replacements = listOf("Edited")))
            reopened.initialize()
            reopened.reconcileSources()
            assertEquals(2, matches.matches.value.size)
            assertEquals("Edited", matches.matches.value.single { it.trigger == ":csv" }.replace)
            assertEquals("Original", matches.matches.value.single { it.trigger == ":yaml" }.replace)
        }
    }

    @Test
    fun `changing capitals in bulk is one edit that keeps everything else`() = withWorkspace { _, _, matchRepo, _, sourceRepo ->
        matchRepo.refresh()
        sourceRepo.initialize()
        sourceRepo.replaceSource(
            EspansoSourceFile(
                "base.yml",
                "# mine\nmatches:\n  - trigger: \";one\"\n    replace: \"1\"\n    propagate_case: true\n\n" +
                    "  - trigger: \";two\"\n    replace: \"2\" # note\n\n  - trigger: \";three\"\n    replace: \"3\"\n",
            ),
        )
        val before = matchRepo.matches.value.associate { it.trigger to it.id }
        assertEquals(2 to 1, sourceRepo.updateOptions(before.values.toSet()) { it.withCase(CaseMode.ANY) })

        val after = matchRepo.matches.value.associateBy { it.trigger }
        assertEquals(before, after.mapValues { it.value.id })
        assertEquals(CaseMode.ANY, after.getValue(";one").options.caseMode)
        assertEquals("the one with a comment is left for Source", CaseMode.EXACT, after.getValue(";two").options.caseMode)
        assertEquals(CaseMode.ANY, after.getValue(";three").options.caseMode)
        val yaml = sourceRepo.files.value.single { it.relativePath == "base.yml" }.content
        assertTrue(yaml, "# mine" in yaml && "# note" in yaml)
        assertEquals(0 to 1, sourceRepo.updateOptions(before.values.toSet()) { it.withCase(CaseMode.ANY) })
    }

    @Test
    fun `undo rejects newer edits and incomplete snapshots without touching the workspace`() {
        withWorkspace { context, _, matches, _, sources ->
            matches.refresh()
            sources.initialize()
            sources.importMatchesAsSourceFile(listOf(
                TextMatch(triggers = listOf(MatchTrigger(":a")), replacements = listOf("Imported")),
            ))
            sources.saveMatch(matches.matches.value.single().copy(replacements = listOf("New edit")))
            val afterEdit = sources.files.value.toList()
            assertTrue(runCatching { sources.undoLastImport() }.isFailure)
            assertEquals(afterEdit, sources.files.value)
            File(context.filesDir, "last-import-undo.json").writeText("{}")
            assertTrue(runCatching { sources.undoLastImport() }.isFailure)
            sources.reconcileSources()
            assertEquals("New edit", matches.matches.value.single().replace)
        }
    }
}
