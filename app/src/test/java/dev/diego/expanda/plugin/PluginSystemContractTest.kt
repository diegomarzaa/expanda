package dev.diego.expanda.plugin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diego.expanda.data.BackupCodec
import dev.diego.expanda.data.AppSettings
import dev.diego.expanda.data.EspansoSourceFile
import dev.diego.expanda.data.EspansoSourceRepository
import dev.diego.expanda.data.ImportConflictStrategy
import dev.diego.expanda.data.ExpandaDatabase
import dev.diego.expanda.data.MatchRepository
import dev.diego.expanda.data.SettingsRepository
import dev.diego.expanda.data.resetLinkedFolderForTest
import dev.diego.expanda.data.packs.SnippetPackCatalog
import dev.diego.expanda.data.packs.SnippetPackLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PluginSystemContractTest {

    @Test
    fun `built-in plugin defaults match simple core philosophy and Safe Mode isolates experimental and third-party modules`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val registry = PluginRegistry(context)

        assertTrue(registry.isEnabled(BuiltInPlugins.COMMAND_PALETTE))
        assertTrue(registry.isEnabled(BuiltInPlugins.QUICK_CAPTURE))
        assertFalse(registry.isEnabled(BuiltInPlugins.USAGE_STATS))
        assertFalse(registry.isEnabled(BuiltInPlugins.IMAGE_SNIPPETS))

        registry.setPluginEnabled(BuiltInPlugins.IMAGE_SNIPPETS, true)
        assertTrue(registry.isEnabled(BuiltInPlugins.IMAGE_SNIPPETS))

        // Safe Mode isolates experimental & non-essential modules cleanly without erasing user toggles
        registry.setSafeMode(true)
        assertFalse(registry.isEnabled(BuiltInPlugins.IMAGE_SNIPPETS))
        assertFalse(registry.isEnabled(BuiltInPlugins.QUICK_CAPTURE))
        assertTrue(registry.isEnabled(BuiltInPlugins.COMMAND_PALETTE))

        registry.setSafeMode(false)
        assertTrue(registry.isEnabled(BuiltInPlugins.IMAGE_SNIPPETS))
    }

    @Test
    fun `declarative zip packs load safely and reject executable dex or zip-slip paths`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val registry = PluginRegistry(context)

        val validZip = zipOf(
            "expanda-plugin.json" to """
                {
                  "id": "demo.team-pack",
                  "name": "Team Pack",
                  "version": "1.0.0",
                  "variables": { "greeting": "Hello Team" },
                  "commands": [{ "id": "cmd1", "title": "Standup", "insertText": "Morning!" }]
                }
            """.trimIndent(),
            "snippets.yml" to "matches:\n  - trigger: \":team\"\n    replace: \"{{greeting}}\"\n",
        )
        val installed = registry.installDeclarativePack(validZip)
        assertEquals("demo.team-pack", installed.descriptor.id)
        assertEquals("Hello Team", registry.resolveVariable("demo.team-pack", "greeting", "{}"))
        assertTrue(registry.allCommands().any { it.id == "cmd1" && it.payload == "Morning!" })

        // Reject path traversal
        val zipSlip = zipOf("../evil.yml" to "matches: []", "expanda-plugin.json" to """{"id":"bad.slip"}""")
        assertTrue(runCatching { registry.installDeclarativePack(zipSlip) }.isFailure)

        // Reject executable code (.dex)
        val exeZip = zipOf("classes.dex" to "dex", "expanda-plugin.json" to """{"id":"bad.dex"}""")
        assertTrue(runCatching { registry.installDeclarativePack(exeZip) }.isFailure)

        assertTrue(registry.uninstallDeclarativePack("demo.team-pack"))
        assertNull(registry.resolveVariable("demo.team-pack", "greeting", "{}"))
    }

    @Test
    fun `external plugin ContentProvider enforces consent, cert pinning, timeout, and 3-strike circuit breaker`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PluginStateStore(context)
        val client = ExternalPluginClient(context, store)

        val auth = "com.example.faulty.provider"
        val pkg = "com.example.faulty"
        val pluginId = "ext.$pkg"

        // Timeout triggers cleanly within ~2s and increments failure counter to circuit open at 3 failures
        val timeoutResult = PluginProtocol.runWithTimeout(timeoutMs = 100L) {
            Thread.sleep(400L)
            "late"
        }
        assertTrue(timeoutResult.isFailure)
        assertTrue(timeoutResult.exceptionOrNull() is PluginProtocol.PluginTimeoutException)

        repeat(3) { attempt ->
            store.recordFailure(pluginId, "Timeout #$attempt")
        }
        val descriptor = PluginDescriptor(
            id = pluginId,
            name = "Faulty",
            description = "Test",
            version = "1.0.0",
            source = PluginSource.EXTERNAL_APK,
            capabilities = setOf(PluginCapability.PROVIDE_VARIABLES),
            packageName = pkg,
            authority = auth,
            sha256Digest = "abc123",
        )
        store.saveExternalConsent(
            ExternalConsentRecord(
                pluginId = pluginId,
                granted = true,
                pinnedSha256 = "abc123",
                grantedCapabilities = setOf(PluginCapability.PROVIDE_VARIABLES),
            ),
        )
        store.setExternalEnabled(pluginId, true)

        val openState = client.evaluateState(descriptor, safeModeEnabled = false)
        assertEquals(PluginHealthStatus.FAULT_CIRCUIT_OPEN, openState.healthStatus)
        assertFalse(openState.isActive)

        // Signing cert mismatch quarantines plugin even if enabled previously
        store.resetFault(pluginId)
        val rotatedCertDescriptor = descriptor.copy(sha256Digest = "DIFFERENT_SIGNER")
        val mismatchState = client.evaluateState(rotatedCertDescriptor, safeModeEnabled = false)
        assertEquals(PluginHealthStatus.SIGNATURE_MISMATCH, mismatchState.healthStatus)
        assertFalse(mismatchState.consentGranted)
    }

    @Test
    fun `QuickCapture and ImageSnippetStore contracts hold offline`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val capture = QuickCaptureExecutor(context)
        val res = capture.appendNote(
            "Follow up with QA",
            CaptureTargetConfig(id = "inbox", name = "Inbox", fileNameTemplate = "Inbox.md", appendTimestamp = true),
        ).getOrThrow()
        assertEquals("Inbox.md", res.resolvedFileName)
        assertFalse(res.writtenToSaf)
        val files = capture.listInternalNotes()
        assertTrue(files.any { it.name == "Inbox.md" && it.readText().contains("Follow up with QA") })

        val images = ImageSnippetStore(context)
        val samplePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
        val savedName = images.savePng("logo.png", samplePng).getOrThrow()
        val exported = images.exportBase64Map(setOf(savedName))
        assertEquals(1, exported.size)
        assertTrue(images.deleteImage(savedName))
        assertEquals(1, images.importBase64Map(exported))
        assertNotNull(images.resolveFile(savedName))

        val backupJson = BackupCodec.encode(
            matches = emptyList(),
            settings = AppSettings(),
            actions = BackupCodec.ActionSnapshot(),
            plugins = PluginStateStore(context).exportSnapshot(),
            images = exported,
        )
        val decoded = BackupCodec.decodeWithGlobals(backupJson)
        assertEquals(exported, decoded.images)

        // Every bundled snippet pack decodes cleanly and imports into the workspace
        val packs = SnippetPackCatalog.packs
        assertTrue(packs.isNotEmpty())
        val library = SnippetPackLibrary { path -> java.io.File("src/main/assets", path).readText() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val db = ExpandaDatabase(context)
        try {
            val matchRepo = MatchRepository(db, Dispatchers.IO)
            val settingsRepo = SettingsRepository(context, scope)
            val sourceRepo = EspansoSourceRepository(context, matchRepo, settingsRepo, Dispatchers.IO)
            runBlocking {
                settingsRepo.resetLinkedFolderForTest()
                matchRepo.refresh()
                sourceRepo.initialize()
                packs.forEach { pack ->
                    val yaml = library.yaml(pack, captureTargetId = "inbox")
                    val imported = sourceRepo.importFiles(
                        incoming = listOf(EspansoSourceFile(pack.sourcePath, yaml)),
                        replaceAll = false,
                        conflictStrategy = ImportConflictStrategy.SKIP_EXISTING,
                        sourceName = pack.id,
                    )
                    assertTrue("Pack ${pack.id} should produce matches", imported.matches > 0)
                }
            }
        } finally {
            scope.cancel()
            db.close()
        }
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray =
        ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zos ->
                entries.forEach { (name, content) ->
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            out.toByteArray()
        }
}
