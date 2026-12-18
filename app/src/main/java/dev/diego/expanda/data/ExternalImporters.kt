package dev.diego.expanda.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

enum class ExternalImportFormat(val label: String) {
    TEXPAND("Texpand"),
    TYPING_HERO("Typing Hero"),
    ESPANSO_HUB("Espanso Hub Package"),
}

data class ExternalImportResult(
    val format: ExternalImportFormat,
    val matches: List<TextMatch>,
    val sourceFiles: List<EspansoSourceFile> = emptyList(),
    val globalVariables: List<TemplateVariable> = emptyList(),
    val warnings: List<String> = emptyList(),
    val sourceName: String,
)

/** Zero-dependency offline importers for Texpand, Typing Hero, and Espanso Hub packs. */
object ExternalImporters {
    fun importBytes(fileName: String, bytes: ByteArray): ExternalImportResult {
        val lower = fileName.lowercase(Locale.ROOT)
        if (lower.endsWith(".zip") || looksLikeZip(bytes)) {
            return importZipArchive(fileName, bytes)
        }
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val trimmed = text.trimStart()
        return when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> {
                if (looksLikeTypingHeroJson(trimmed)) {
                    TypingHeroImporter.parseJson(trimmed, fileName)
                } else {
                    TexpandImporter.parseJson(trimmed, fileName)
                }
            }
            looksLikeTypingHeroCsv(trimmed) -> TypingHeroImporter.parseCsv(trimmed, fileName)
            else -> TexpandImporter.parseCsv(trimmed, fileName)
        }
    }

    private fun importZipArchive(fileName: String, bytes: ByteArray): ExternalImportResult {
        val entries = linkedMapOf<String, ByteArray>()
        var totalSize = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                if (!entry.isDirectory &&
                    !name.startsWith("/") &&
                    !name.split('/').any { it == ".." || it.isBlank() }
                ) {
                    val data = zis.readBytesBounded(MAX_ARCHIVE_ENTRY_BYTES)
                    totalSize += data.size
                    require(totalSize <= MAX_ARCHIVE_TOTAL_BYTES) { "Archive is too large to import safely" }
                    entries[name] = data
                }
                zis.closeEntry()
            }
        }
        require(entries.isNotEmpty()) { "Zip archive is empty" }
        val yamlEntries = entries.filterKeys {
            it.endsWith(".yml", true) || it.endsWith(".yaml", true)
        }
        val hasEspansoManifest = entries.keys.any {
            val base = it.substringAfterLast('/').lowercase(Locale.ROOT)
            base == "package.yml" || base == "_manifest.yml"
        } || yamlEntries.values.any { data ->
            Regex("(?m)^\\s*(matches|global_vars)\\s*:").containsMatchIn(data.toString(Charsets.UTF_8))
        }
        if (yamlEntries.isNotEmpty() && hasEspansoManifest) {
            return EspansoHubPackImporter.parseZipEntries(fileName, entries)
        }
        return TexpandImporter.parseZipEntries(fileName, entries)
    }

    private fun ZipInputStream.readBytesBounded(limit: Int): ByteArray {
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val read = read(buffer)
            if (read <= 0) break
            out.write(buffer, 0, read)
            require(out.size() <= limit) { "Archive entry exceeds safe size limit" }
        }
        return out.toByteArray()
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

    private fun looksLikeTypingHeroJson(trimmed: String): Boolean {
        val sample = trimmed.take(4_000).lowercase(Locale.ROOT)
        return "\"keyword\"" in sample || "\"snippets\"" in sample && "\"texpand" !in sample
    }

    private fun looksLikeTypingHeroCsv(trimmed: String): Boolean {
        val header = trimmed.lineSequence().firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
        return "keyword" in header && ("snippet" in header || "text" in header || "phrase" in header)
    }

    private const val MAX_ARCHIVE_ENTRY_BYTES = 4 * 1024 * 1024
    private const val MAX_ARCHIVE_TOTAL_BYTES = 16 * 1024 * 1024
}

object TexpandImporter {
    fun parseZipEntries(fileName: String, entries: Map<String, ByteArray>): ExternalImportResult {
        val warnings = mutableListOf<String>()
        val collected = mutableListOf<TextMatch>()
        entries.entries.sortedBy { it.key }.forEach { (path, data) ->
            val lower = path.lowercase(Locale.ROOT)
            val text = data.toString(Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
            when {
                lower.endsWith(".json") || text.startsWith("{") || text.startsWith("[") -> {
                    val res = runCatching { parseJson(text, path) }.getOrNull()
                    if (res != null) {
                        collected += res.matches
                        warnings += res.warnings
                    }
                }
                lower.endsWith(".csv") || lower.endsWith(".txt") -> {
                    val res = runCatching { parseCsv(text, path) }.getOrNull()
                    if (res != null) {
                        collected += res.matches
                        warnings += res.warnings
                    }
                }
            }
        }
        require(collected.isNotEmpty()) { "No Texpand snippets found inside '$fileName'" }
        return ExternalImportResult(
            format = ExternalImportFormat.TEXPAND,
            matches = collected.distinctBy { it.trigger to it.replace },
            warnings = warnings.distinct(),
            sourceName = fileName,
        )
    }

    fun parseJson(json: String, sourceName: String): ExternalImportResult {
        val warnings = mutableListOf<String>()
        val trimmed = json.trimStart()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            else -> {
                val root = JSONObject(trimmed)
                root.optJSONArray("phrases")
                    ?: root.optJSONArray("shortcuts")
                    ?: root.optJSONArray("snippets")
                    ?: root.optJSONArray("items")
                    ?: throw IllegalArgumentException("Unrecognized Texpand JSON structure")
            }
        }
        val matches = buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val trigger = obj.optString("shortcut")
                    .ifBlank { obj.optString("trigger") }
                    .ifBlank { obj.optString("abbreviation") }
                    .trim()
                val rawReplace = obj.optString("phrase")
                    .ifEmpty { obj.optString("phraseText") }
                    .ifEmpty { obj.optString("replace") }
                    .ifEmpty { obj.optString("text") }
                if (trigger.isBlank()) continue
                val label = obj.optString("description").ifBlank { obj.optString("label") }
                val immediate = obj.optBoolean("expandImmediately", obj.optBoolean("instant", true))
                val caseSensitive = obj.optBoolean("caseSensitive", false)
                val converted = convertDynamicTokens(rawReplace, warnings)
                add(
                    TextMatch(
                        triggers = listOf(MatchTrigger(trigger)),
                        replacements = listOf(converted.first),
                        label = label,
                        tags = setOf("texpand-import"),
                        vars = converted.second,
                        options = MatchOptions(
                            caseSensitive = caseSensitive,
                            activation = if (immediate) TriggerActivation.IMMEDIATE else TriggerActivation.DELIMITER,
                        ),
                    ),
                )
            }
        }
        require(matches.isNotEmpty()) { "No snippets found in '$sourceName'" }
        return ExternalImportResult(
            format = ExternalImportFormat.TEXPAND,
            matches = matches,
            warnings = warnings.distinct(),
            sourceName = sourceName,
        )
    }

    fun parseCsv(csv: String, sourceName: String): ExternalImportResult {
        val warnings = mutableListOf<String>()
        val rows = CsvHelper.parseSimpleCsv(csv)
        require(rows.size >= 2) { "No rows found in '$sourceName'" }
        val headers = rows.first().mapIndexed { idx, col -> col.trim().lowercase(Locale.ROOT) to idx }.toMap()
        val trigCol = headers["shortcut"] ?: headers["trigger"] ?: headers["abbreviation"] ?: 0
        val repCol = headers["phrase"] ?: headers["replace"] ?: headers["text"] ?: headers["expansion"] ?: 1
        val labelCol = headers["description"] ?: headers["label"] ?: headers["note"]
        val matches = rows.drop(1).mapNotNull { row ->
            val trig = row.getOrNull(trigCol)?.trim().orEmpty()
            val rawRep = row.getOrNull(repCol).orEmpty()
            if (trig.isBlank()) return@mapNotNull null
            val converted = convertDynamicTokens(rawRep, warnings)
            TextMatch(
                triggers = listOf(MatchTrigger(trig)),
                replacements = listOf(converted.first),
                label = labelCol?.let { row.getOrNull(it)?.trim() }.orEmpty(),
                tags = setOf("texpand-import"),
                vars = converted.second,
                options = MatchOptions(caseSensitive = true, activation = TriggerActivation.IMMEDIATE),
            )
        }
        require(matches.isNotEmpty()) { "No valid Texpand CSV rows found in '$sourceName'" }
        return ExternalImportResult(
            format = ExternalImportFormat.TEXPAND,
            matches = matches,
            warnings = warnings.distinct(),
            sourceName = sourceName,
        )
    }

    internal fun convertDynamicTokens(raw: String, warnings: MutableList<String>): Pair<String, List<TemplateVariable>> {
        val vars = linkedMapOf<String, TemplateVariable>()
        var text = raw
        if ("%clip" in text.lowercase(Locale.ROOT) || "<clipboard>" in text.lowercase(Locale.ROOT)) {
            vars["clipboard"] = TemplateVariable("clipboard", "clipboard")
            text = text
                .replace("%clipboard%", "{{clipboard}}", ignoreCase = true)
                .replace("%clip%", "{{clipboard}}", ignoreCase = true)
                .replace("<clipboard>", "{{clipboard}}", ignoreCase = true)
        }
        if ("%d" in text || "<date>" in text.lowercase(Locale.ROOT)) {
            vars["date"] = TemplateVariable("date", "date", """{"format":"%Y-%m-%d"}""")
            text = text
                .replace("%d", "{{date}}")
                .replace("<date>", "{{date}}", ignoreCase = true)
        }
        if ("%t" in text || "<time>" in text.lowercase(Locale.ROOT)) {
            vars["time"] = TemplateVariable("time", "date", """{"format":"%H:%M"}""")
            text = text
                .replace("%t", "{{time}}")
                .replace("<time>", "{{time}}", ignoreCase = true)
        }
        text = text
            .replace("%cursor%", "$|$", ignoreCase = true)
            .replace("%c", "$|$")
            .replace("<cursor>", "$|$", ignoreCase = true)
        if (Regex("""%[a-zA-Z]|<fill:""").containsMatchIn(text)) {
            warnings += "Some dynamic Texpand variables may require manual review after import."
        }
        return text to vars.values.toList()
    }
}

object TypingHeroImporter {
    fun parseJson(json: String, sourceName: String): ExternalImportResult {
        val warnings = mutableListOf<String>()
        val trimmed = json.trimStart()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            else -> {
                val root = JSONObject(trimmed)
                root.optJSONArray("snippets")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONArray("data")
                    ?: throw IllegalArgumentException("Unrecognized Typing Hero JSON format")
            }
        }
        val matches = buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val trigger = obj.optString("keyword")
                    .ifBlank { obj.optString("trigger") }
                    .ifBlank { obj.optString("shortcut") }
                    .trim()
                val text = obj.optString("text")
                    .ifEmpty { obj.optString("snippet") }
                    .ifEmpty { obj.optString("phrase") }
                    .ifEmpty { obj.optString("replace") }
                if (trigger.isBlank()) continue
                val label = obj.optString("label").ifBlank { obj.optString("description") }
                val converted = TexpandImporter.convertDynamicTokens(text, warnings)
                add(
                    TextMatch(
                        triggers = listOf(MatchTrigger(trigger)),
                        replacements = listOf(converted.first),
                        label = label,
                        tags = setOf("typing-hero-import"),
                        vars = converted.second,
                        options = MatchOptions(caseSensitive = true, activation = TriggerActivation.IMMEDIATE),
                    ),
                )
            }
        }
        require(matches.isNotEmpty()) { "No Typing Hero snippets found in '$sourceName'" }
        return ExternalImportResult(
            format = ExternalImportFormat.TYPING_HERO,
            matches = matches,
            warnings = warnings.distinct(),
            sourceName = sourceName,
        )
    }

    fun parseCsv(csv: String, sourceName: String): ExternalImportResult {
        val warnings = mutableListOf<String>()
        val rows = CsvHelper.parseSimpleCsv(csv)
        require(rows.size >= 2) { "No rows found in '$sourceName'" }
        val headers = rows.first().mapIndexed { idx, col -> col.trim().lowercase(Locale.ROOT) to idx }.toMap()
        val trigCol = headers["keyword"] ?: headers["trigger"] ?: headers["shortcut"] ?: 0
        val repCol = headers["text"] ?: headers["snippet"] ?: headers["phrase"] ?: headers["replace"] ?: 1
        val labelCol = headers["label"] ?: headers["description"]
        val matches = rows.drop(1).mapNotNull { row ->
            val trig = row.getOrNull(trigCol)?.trim().orEmpty()
            val rawRep = row.getOrNull(repCol).orEmpty()
            if (trig.isBlank()) return@mapNotNull null
            val converted = TexpandImporter.convertDynamicTokens(rawRep, warnings)
            TextMatch(
                triggers = listOf(MatchTrigger(trig)),
                replacements = listOf(converted.first),
                label = labelCol?.let { row.getOrNull(it)?.trim() }.orEmpty(),
                tags = setOf("typing-hero-import"),
                vars = converted.second,
                options = MatchOptions(caseSensitive = true, activation = TriggerActivation.IMMEDIATE),
            )
        }
        require(matches.isNotEmpty()) { "No valid Typing Hero CSV rows found in '$sourceName'" }
        return ExternalImportResult(
            format = ExternalImportFormat.TYPING_HERO,
            matches = matches,
            warnings = warnings.distinct(),
            sourceName = sourceName,
        )
    }
}

object EspansoHubPackImporter {
    fun parseZipEntries(fileName: String, entries: Map<String, ByteArray>): ExternalImportResult {
        val slug = fileName.substringAfterLast('/').substringBeforeLast('.')
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-', '_')
            .ifBlank { "pack" }
        val sourceFiles = entries.entries
            .filter { (path, _) ->
                val base = path.substringAfterLast('/').lowercase(Locale.ROOT)
                (path.endsWith(".yml", true) || path.endsWith(".yaml", true)) &&
                    base != "_manifest.yml" &&
                    base != "manifest.yml"
            }
            .map { (path, bytes) ->
                val cleaned = path.removePrefix("./").trimStart('/')
                val relative = if (cleaned == "package.yml" || cleaned == "package.yaml") {
                    "packs/$slug/package.yml"
                } else {
                    "packs/$slug/$cleaned"
                }
                EspansoSourceFile(relative, bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
            }
        require(sourceFiles.isNotEmpty()) { "Espanso package archive contains no YAML match files" }
        val allMatches = mutableListOf<TextMatch>()
        val allGlobals = mutableListOf<TemplateVariable>()
        val warnings = mutableListOf<String>()
        sourceFiles.forEach { file ->
            runCatching {
                EspansoYamlCodec.decode(file.content, file.relativePath, importsResolved = true)
            }.onSuccess { decoded ->
                allMatches += decoded.matches
                allGlobals += decoded.globalVariables
                decoded.issues.filter { it.severity != CompatibilitySeverity.INFO }.forEach {
                    warnings += "${it.source}: ${it.message}"
                }
            }.onFailure { err ->
                warnings += "${file.relativePath}: ${err.message}"
            }
        }
        require(allMatches.isNotEmpty() || allGlobals.isNotEmpty()) {
            "No valid Espanso matches found in '$fileName'"
        }
        return ExternalImportResult(
            format = ExternalImportFormat.ESPANSO_HUB,
            matches = allMatches,
            sourceFiles = sourceFiles,
            globalVariables = allGlobals.distinctBy(TemplateVariable::name),
            warnings = warnings.distinct(),
            sourceName = fileName,
        )
    }
}

private object CsvHelper {
    fun parseSimpleCsv(csv: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < csv.length) {
            val ch = csv[index]
            when {
                quoted && ch == '"' && csv.getOrNull(index + 1) == '"' -> {
                    field.append('"')
                    index++
                }
                quoted && ch == '"' -> quoted = false
                !quoted && ch == '"' && field.isEmpty() -> quoted = true
                !quoted && ch == ',' -> {
                    row += field.toString()
                    field.clear()
                }
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && csv.getOrNull(index + 1) == '\n') index++
                    row += field.toString()
                    field.clear()
                    rows += row
                    row = mutableListOf()
                }
                else -> field.append(ch)
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            rows += row
        }
        return rows.filter { line -> line.any(String::isNotBlank) }
    }
}
