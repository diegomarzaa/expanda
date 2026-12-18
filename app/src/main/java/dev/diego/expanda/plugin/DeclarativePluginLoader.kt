package dev.diego.expanda.plugin

import android.content.Context
import dev.diego.expanda.data.EspansoSourceFile
import dev.diego.expanda.data.EspansoYamlCodec
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

data class LoadedDeclarativePack(
    val descriptor: PluginDescriptor,
    val sourceFiles: List<EspansoSourceFile>,
    val commands: List<PluginCommand>,
    val variables: Map<String, String>,
    val installDir: File,
)

/**
 * Loads safe, code-free declarative `.zip` plugin packs containing `expanda-plugin.json`,
 * Espanso YAML snippet files, static variables, and Command Palette macros.
 *
 * Executable binaries (.dex, .jar, .so, .apk) and path-traversal entries are strictly rejected.
 */
class DeclarativePluginLoader(private val context: Context) {
    private val rootDir = File(context.filesDir, "plugins")

    fun listInstalled(): List<LoadedDeclarativePack> {
        if (!rootDir.exists()) return emptyList()
        return rootDir.listFiles()
            ?.filter(File::isDirectory)
            ?.sortedBy(File::getName)
            ?.mapNotNull { dir -> runCatching { loadDirectory(dir) }.getOrNull() }
            .orEmpty()
    }

    /**
     * Snippet YAML files of a declarative `.zip` imported from Snippet packs. Nothing is installed as a
     * plugin; paths are `packs/<manifest id>/<file>` so they never collide with user files.
     */
    fun readSnippetFiles(archiveBytes: ByteArray): List<EspansoSourceFile> {
        val entries = readArchiveEntries(archiveBytes)
        val manifestEntry = entries.entries.firstOrNull {
            it.key == MANIFEST_FILE || it.key.endsWith("/$MANIFEST_FILE")
        } ?: throw IllegalArgumentException("Missing $MANIFEST_FILE inside plugin pack")
        val manifestPrefix = manifestEntry.key.removeSuffix(MANIFEST_FILE)
        val id = JSONObject(manifestEntry.value.toString(Charsets.UTF_8)).getString("id").trim()
        require(VALID_ID.matches(id)) { "Invalid pack id '$id'" }
        val files = entries.mapNotNull { (rawPath, content) ->
            if (!rawPath.startsWith(manifestPrefix)) return@mapNotNull null
            val rel = rawPath.removePrefix(manifestPrefix)
            val lower = rel.lowercase(Locale.ROOT)
            if (!lower.endsWith(".yml") && !lower.endsWith(".yaml")) return@mapNotNull null
            val text = content.toString(Charsets.UTF_8)
            EspansoYamlCodec.decode(text, rel, importsResolved = true)
            EspansoSourceFile("packs/$id/$rel", text)
        }.sortedBy(EspansoSourceFile::relativePath)
        require(files.isNotEmpty()) { "The pack has no Espanso YAML files" }
        return files
    }

    private fun readArchiveEntries(archiveBytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        var totalSize = 0L
        ZipInputStream(ByteArrayInputStream(archiveBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val cleanName = entry.name.replace('\\', '/').trimStart('/')
                if (!entry.isDirectory && cleanName.isNotBlank()) {
                    val segments = cleanName.split('/')
                    require(segments.none { it == ".." || it.isBlank() }) {
                        "Invalid archive path: $cleanName"
                    }
                    val lower = cleanName.lowercase(Locale.ROOT)
                    require(FORBIDDEN_EXTENSIONS.none { lower.endsWith(it) }) {
                        "Executable files ($cleanName) are not permitted inside declarative plugin packs"
                    }
                    val buffer = ByteArray(8192)
                    val baos = java.io.ByteArrayOutputStream()
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        baos.write(buffer, 0, read)
                        totalSize += read
                        require(baos.size() <= MAX_ENTRY_BYTES && totalSize <= MAX_ARCHIVE_BYTES) {
                            "Plugin archive exceeds maximum allowed size"
                        }
                    }
                    entries[cleanName] = baos.toByteArray()
                }
                zis.closeEntry()
            }
        }
        return entries
    }

    fun installZip(archiveBytes: ByteArray): LoadedDeclarativePack {
        val entries = readArchiveEntries(archiveBytes)
        val manifestEntry = entries.entries.firstOrNull {
            it.key == MANIFEST_FILE || it.key.endsWith("/$MANIFEST_FILE")
        } ?: throw IllegalArgumentException("Missing $MANIFEST_FILE inside plugin pack")

        val manifestPrefix = manifestEntry.key.removeSuffix(MANIFEST_FILE)
        val manifestJson = JSONObject(manifestEntry.value.toString(Charsets.UTF_8))
        val id = manifestJson.getString("id").trim()
        require(VALID_ID.matches(id)) { "Invalid plugin id '$id'" }

        val targetDir = File(rootDir, id)
        val staging = File(rootDir, "$id.staging")
        staging.deleteRecursively()
        staging.mkdirs()

        entries.forEach { (rawPath, content) ->
            if (!rawPath.startsWith(manifestPrefix)) return@forEach
            val rel = rawPath.removePrefix(manifestPrefix).ifBlank { return@forEach }
            val outFile = File(staging, rel)
            outFile.parentFile?.mkdirs()
            outFile.writeBytes(content)
        }
        val loaded = loadDirectory(staging)
        targetDir.deleteRecursively()
        check(staging.renameTo(targetDir)) { "Could not commit installed plugin pack '$id'" }
        return loaded.copy(installDir = targetDir)
    }

    fun uninstall(pluginId: String): Boolean {
        val safeId = pluginId.trim()
        if (!VALID_ID.matches(safeId)) return false
        return File(rootDir, safeId).deleteRecursively()
    }

    private fun loadDirectory(dir: File): LoadedDeclarativePack {
        val manifestFile = File(dir, MANIFEST_FILE)
        require(manifestFile.isFile) { "Missing $MANIFEST_FILE" }
        val json = JSONObject(manifestFile.readText(Charsets.UTF_8))
        val id = json.getString("id").trim()
        val name = json.optString("name", id)
        val description = json.optString("description")
        val version = json.optString("version", "1.0.0")
        val caps = PluginProtocol.parseCapabilities(
            buildList {
                val arr = json.optJSONArray("capabilities") ?: JSONArray()
                for (i in 0 until arr.length()) add(arr.optString(i))
            },
        ).toMutableSet()

        val yamlFiles = dir.walkTopDown()
            .filter(File::isFile)
            .filter { it.extension.equals("yml", true) || it.extension.equals("yaml", true) }
            .map { file ->
                val rel = "plugins/$id/${file.relativeTo(dir).invariantSeparatorsPath}"
                val content = file.readText(Charsets.UTF_8)
                EspansoYamlCodec.decode(content, rel, importsResolved = true)
                EspansoSourceFile(rel, content)
            }
            .sortedBy(EspansoSourceFile::relativePath)
            .toList()
        if (yamlFiles.isNotEmpty()) caps += PluginCapability.PROVIDE_SNIPPET_PACKS

        val varsObj = json.optJSONObject("variables")
        val varsMap = buildMap {
            varsObj?.keys()?.forEach { key -> put(key, varsObj.optString(key)) }
        }
        if (varsMap.isNotEmpty()) caps += PluginCapability.PROVIDE_VARIABLES

        val cmdsJson = json.optJSONArray("commands")
        val commands = buildList {
            if (cmdsJson != null) {
                for (i in 0 until cmdsJson.length()) {
                    val obj = cmdsJson.optJSONObject(i) ?: continue
                    val cmdId = obj.optString("id").ifBlank { "$id:cmd:$i" }
                    add(
                        PluginCommand(
                            id = cmdId,
                            pluginId = id,
                            title = obj.getString("title"),
                            subtitle = obj.optString("subtitle"),
                            shortcut = obj.optString("shortcut"),
                            capability = PluginCapability.PROVIDE_COMMANDS,
                            payload = obj.optString("insertText", obj.optString("payload")),
                        ),
                    )
                }
            }
        }
        if (commands.isNotEmpty()) caps += PluginCapability.PROVIDE_COMMANDS

        val descriptor = PluginDescriptor(
            id = id,
            name = name,
            description = description,
            version = version,
            source = PluginSource.DECLARATIVE_PACK,
            isExperimental = json.optBoolean("experimental", false),
            defaultEnabled = json.optBoolean("defaultEnabled", true),
            capabilities = caps,
        )
        return LoadedDeclarativePack(
            descriptor = descriptor,
            sourceFiles = yamlFiles,
            commands = commands,
            variables = varsMap,
            installDir = dir,
        )
    }

    companion object {
        const val MANIFEST_FILE = "expanda-plugin.json"
        private val VALID_ID = Regex("^[a-z0-9][a-z0-9._-]{1,62}$")
        private val FORBIDDEN_EXTENSIONS = setOf(".dex", ".jar", ".apk", ".so", ".exe", ".sh", ".class")
        private const val MAX_ENTRY_BYTES = 1 * 1024 * 1024
        private const val MAX_ARCHIVE_BYTES = 4 * 1024 * 1024
    }
}
