package dev.diego.expanda.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class EspansoSourceFile(
    val relativePath: String,
    /** Exact source text, including comments, scalar style and line endings. */
    val content: String,
)

data class EspansoSourceImportResult(
    val matches: Int,
    val issues: List<CompatibilityIssue>,
)

enum class ImportConflictStrategy {
    OVERWRITE_EXISTING,
    SKIP_EXISTING,
    KEEP_BOTH,
}

data class ImportConflictItem(
    val trigger: String,
    val existingReplacement: String,
    val incomingReplacement: String,
    val existingSourceFile: String?,
)

data class ImportConflictReport(
    val totalIncoming: Int,
    val newCount: Int,
    val conflicting: List<ImportConflictItem>,
    val compatibilityIssues: List<CompatibilityIssue> = emptyList(),
)

data class SourceWorkspaceState(
    val linked: Boolean = false,
    val issue: String? = null,
    val lastSyncAt: Long? = null,
    val permissionLost: Boolean = false,
)

/**
 * Source-first Espanso workspace.
 *
 * A linked SAF tree is authoritative. The private directory is a last-known-good
 * snapshot, and SQLite is only a runtime projection plus Android metadata.
 */
class EspansoSourceRepository(
    private val context: Context,
    private val matches: MatchRepository,
    private val settings: SettingsRepository,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val root = File(context.filesDir, "espanso-match")
    private val undoFile = File(context.filesDir, "last-import-undo.json")
    private val mutation = Mutex()
    private val mutableFiles = MutableStateFlow<List<EspansoSourceFile>>(emptyList())
    private val mutableWorkspace = MutableStateFlow(SourceWorkspaceState())
    private val mutableCanUndoLastImport = MutableStateFlow(undoFile.exists())
    val files: StateFlow<List<EspansoSourceFile>> = mutableFiles.asStateFlow()
    val workspace: StateFlow<SourceWorkspaceState> = mutableWorkspace.asStateFlow()
    val canUndoLastImport: StateFlow<Boolean> = mutableCanUndoLastImport.asStateFlow()

    private data class DecodedSourceSet(
        val byPath: Map<String, EspansoImportResult>,
        val activePaths: Set<String>,
        val issues: List<CompatibilityIssue>,
    )

    suspend fun initialize() = withContext(io) {
        mutation.withLock {
            val currentSettings = settings.currentSettings()
            recoverInterruptedSnapshotIfNeeded()
            root.mkdirs()
            mutableCanUndoLastImport.value = undoFile.exists()
            val linked = currentSettings.espansoFolderUri?.let(Uri::parse)
            var sourceFiles = if (linked == null) {
                mutableWorkspace.value = SourceWorkspaceState(linked = false)
                readInternalFiles()
            } else {
                runCatching { EspansoFolderAccess.read(context, linked) }
                    .onSuccess {
                        replaceInternalDirectory(it)
                        mutableWorkspace.value = SourceWorkspaceState(
                            linked = true,
                            lastSyncAt = System.currentTimeMillis(),
                            permissionLost = false,
                        )
                    }
                    .onFailure { error ->
                        val isPermissionError = error is SecurityException
                        mutableWorkspace.value = SourceWorkspaceState(
                            linked = true,
                            issue = if (isPermissionError) {
                                "Folder permission was revoked. Re-link the folder to sync; using local backup copy."
                            } else {
                                error.message ?: "The match folder is unavailable"
                            },
                            permissionLost = isPermissionError,
                        )
                    }
                    .getOrElse { readInternalFiles() }
            }
            val firstMigration = !currentSettings.legacyMigrationCompleted
            if (firstMigration && linked == null) {
                sourceFiles = migrateLegacySyntaxInFiles(sourceFiles, null)
            }
            // v0.3.2 CSV imports can coexist with base.yml, even after legacy migration.
            // Their only copy is still in SQLite. Never rebuild over it on a failed SAF read.
            val unbacked = matches.matches.value.filter { it.sourceFile == null }
            if (unbacked.isNotEmpty()) {
                if (linked != null && mutableWorkspace.value.issue != null) {
                    publish(sourceFiles)
                    return@withLock
                }
                val legacyOnly = firstMigration && sourceFiles.isEmpty()
                val encoded = EspansoYamlCodec.encode(
                    if (legacyOnly) migrateLegacyMatches(unbacked) else splitTriggers(unbacked),
                    currentSettings.globalVariables,
                )
                check(encoded.issues.none { it.severity == CompatibilitySeverity.ERROR }) {
                    "Could not safely migrate all local snippets. SQLite was left intact."
                }
                val key = computeFingerprint(listOf(EspansoSourceFile(MIGRATION_FILE, encoded.yaml))).take(16)
                val path = if (legacyOnly) MIGRATION_FILE else "expanda-recovered-$key.yml"
                val migration = EspansoSourceFile(path, encoded.yaml)
                val existing = sourceFiles.firstOrNull { it.relativePath == path }
                check(existing == null || existing == migration) { "Recovery file already exists: $path" }
                if (existing == null) {
                    if (linked == null) {
                        sourceFiles = merge(sourceFiles, listOf(migration))
                    } else {
                        EspansoFolderAccess.writeSafely(context, linked, migration, expectMissing = true)
                        sourceFiles = normalize(EspansoFolderAccess.read(context, linked))
                        check(migration in sourceFiles) { "Could not verify recovered snippets" }
                    }
                    replaceInternalDirectory(sourceFiles)
                }
                mutableWorkspace.value = mutableWorkspace.value.copy(
                    issue = "Recovered local snippets in '$path'.",
                )
            }
            val ensured = if (mutableWorkspace.value.permissionLost) {
                ensureBaseFileInWorkspace(sourceFiles, null)
            } else {
                ensureBaseFileInWorkspace(sourceFiles, linked)
            }
            sourceFiles = ensured.first
            val createdBase = ensured.second
            val fingerprint = computeFingerprint(sourceFiles)
            val alreadyFresh = unbacked.isEmpty() && !createdBase &&
                fingerprint == currentSettings.lastWorkspaceFingerprint &&
                matches.matches.value.isNotEmpty()
            if (!alreadyFresh) {
                rebuildProjection(sourceFiles)
            }
            if (firstMigration) settings.markLegacyMigrationCompleted()
            publish(sourceFiles)
            runCatching { matches.pruneOldLogs() }
        }
    }

    fun analyzeImportConflicts(
        incoming: List<TextMatch>,
        compatibilityIssues: List<CompatibilityIssue> = emptyList(),
    ): ImportConflictReport {
        val existingByTrigger = linkedMapOf<String, TextMatch>()
        matches.matches.value.forEach { existing ->
            existing.triggers.forEach { trig ->
                val key = trig.pattern.trim().lowercase(java.util.Locale.ROOT)
                if (key.isNotEmpty() && key !in existingByTrigger) {
                    existingByTrigger[key] = existing
                }
            }
        }
        val conflicts = mutableListOf<ImportConflictItem>()
        incoming.forEach { match ->
            val primary = match.trigger.trim()
            val key = primary.lowercase(java.util.Locale.ROOT)
            val existing = existingByTrigger[key]
            if (existing != null) {
                conflicts += ImportConflictItem(
                    trigger = primary,
                    existingReplacement = existing.replace,
                    incomingReplacement = match.replace,
                    existingSourceFile = existing.sourceFile,
                )
            }
        }
        return ImportConflictReport(
            totalIncoming = incoming.size,
            newCount = (incoming.size - conflicts.size).coerceAtLeast(0),
            conflicting = conflicts,
            compatibilityIssues = compatibilityIssues,
        )
    }

    suspend fun importFiles(
        incoming: List<EspansoSourceFile>,
        replaceAll: Boolean,
        conflictStrategy: ImportConflictStrategy = ImportConflictStrategy.OVERWRITE_EXISTING,
        sourceName: String = "espanso-import",
        recordUndo: Boolean = true,
    ): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            val normalized = normalize(incoming)
            require(normalized.isNotEmpty()) { "No Espanso YAML files found" }
            val current = readAuthoritative()
            if (replaceAll) {
                return@withLock commit(
                    current = current,
                    candidate = normalized,
                    undoSource = sourceName.takeIf { recordUndo },
                    changed = normalized,
                    deleted = current.filter { old ->
                        normalized.none { it.relativePath == old.relativePath }
                    },
                )
            }
            val incomingPaths = normalized.map(EspansoSourceFile::relativePath).toSet()
            val existingOutsidePaths = matches.matches.value.filter { it.sourceFile !in incomingPaths }
            val existingTriggers = existingOutsidePaths
                .flatMap { it.triggers.map { trig -> trig.pattern.trim().lowercase(java.util.Locale.ROOT) } }
                .filter(String::isNotBlank)
                .toHashSet()
            val usedTriggers = matches.matches.value
                .flatMap { it.triggers.map { trig -> trig.pattern.trim().lowercase(java.util.Locale.ROOT) } }
                .filter(String::isNotBlank)
                .toMutableSet()

            val extraIssues = mutableListOf<CompatibilityIssue>()
            var adjustedCurrent = current
            val adjustedCurrentChanged = mutableListOf<EspansoSourceFile>()

            val adjustedIncoming = if (existingTriggers.isEmpty()) {
                normalized
            } else {
                val decodedIncoming = normalized.associate { file ->
                    file.relativePath to runCatching {
                        EspansoYamlCodec.decode(file.content.removePrefix("\uFEFF"), file.relativePath, true).matches
                    }.getOrDefault(emptyList())
                }
                val incomingTriggers = decodedIncoming.values.flatten()
                    .flatMap { it.triggers.map { t -> t.pattern.trim().lowercase(java.util.Locale.ROOT) } }
                    .toSet()
                val collidingTriggers = incomingTriggers.intersect(existingTriggers)

                if (collidingTriggers.isEmpty()) {
                    normalized
                } else {
                    when (conflictStrategy) {
                        ImportConflictStrategy.OVERWRITE_EXISTING -> {
                            val cleanup = removeCollidingMatchesLocked(
                                current = adjustedCurrent,
                                collidingTriggers = collidingTriggers,
                                excludedPaths = incomingPaths,
                            )
                            adjustedCurrent = cleanup.updatedFiles
                            adjustedCurrentChanged += cleanup.changedFiles
                            extraIssues += cleanup.issues
                            normalized
                        }
                        ImportConflictStrategy.SKIP_EXISTING -> {
                            normalized.mapNotNull { file ->
                                val parsed = decodedIncoming.getValue(file.relativePath)
                                val hasCollision = parsed.any {
                                    it.trigger.trim().lowercase(java.util.Locale.ROOT) in existingTriggers
                                }
                                if (!hasCollision) {
                                    file
                                } else {
                                    val filtered = parsed.filterNot {
                                        it.trigger.trim().lowercase(java.util.Locale.ROOT) in existingTriggers
                                    }
                                    if (filtered.isEmpty()) {
                                        extraIssues += CompatibilityIssue(
                                            CompatibilitySeverity.INFO,
                                            file.relativePath,
                                            "Skipped '${file.relativePath}' because all triggers already existed.",
                                        )
                                        null
                                    } else {
                                        file.copy(content = EspansoYamlCodec.encodeSpaced(filtered, strictEspanso = false).yaml)
                                    }
                                }
                            }
                        }
                        ImportConflictStrategy.KEEP_BOTH -> {
                            normalized.map { file ->
                                val parsed = decodedIncoming.getValue(file.relativePath)
                                val hasCollision = parsed.any {
                                    it.trigger.trim().lowercase(java.util.Locale.ROOT) in existingTriggers
                                }
                                if (!hasCollision) {
                                    file
                                } else {
                                    val renamed = parsed.map { match ->
                                        renameConflictingMatch(match, usedTriggers)
                                    }
                                    file.copy(content = EspansoYamlCodec.encodeSpaced(renamed, strictEspanso = false).yaml)
                                }
                            }
                        }
                    }
                }
            }

            if (adjustedIncoming.isEmpty()) {
                val decodedCurrent = decodeSourceSet(adjustedCurrent)
                return@withLock EspansoSourceImportResult(
                    matches = decodedCurrent.byPath.values.sumOf { it.matches.size },
                    issues = decodedCurrent.issues + extraIssues,
                )
            }

            val candidate = merge(adjustedCurrent, adjustedIncoming)
            val committed = commit(
                current = current,
                candidate = candidate,
                undoSource = sourceName.takeIf { recordUndo },
                changed = adjustedCurrentChanged + adjustedIncoming,
                deleted = emptyList(),
            )
            committed.copy(issues = committed.issues + extraIssues)
        }
    }

    /** Persists non-YAML imports (CSV, JSON snippet backup, Texpand, Typing Hero) as managed Espanso YAML (#18). */
    suspend fun importMatchesAsSourceFile(
        incoming: List<TextMatch>,
        baseName: String = "imported",
        conflictStrategy: ImportConflictStrategy = ImportConflictStrategy.OVERWRITE_EXISTING,
        recordUndo: Boolean = true,
    ): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            require(incoming.isNotEmpty()) { "No snippets to import" }
            val linked = linkedUri()
            val rawCurrent = readAuthoritative()
            val current = ensureBaseFileInWorkspace(rawCurrent, linked).first
            val slug = baseName.substringAfterLast('/')
                .substringBeforeLast('.')
                .lowercase(java.util.Locale.ROOT)
                .replace(Regex("[^a-z0-9_-]+"), "-")
                .trim('-', '_')
                .ifBlank { "imported" }
            val targetPath = EspansoFolderAccess.safeRelativePath("imported-$slug.yml")
            val usedTriggers = matches.matches.value
                .flatMap { it.triggers.map { trig -> trig.pattern.trim().lowercase(java.util.Locale.ROOT) } }
                .filter(String::isNotBlank)
                .toMutableSet()

            val extraIssues = mutableListOf<CompatibilityIssue>()
            var adjustedCurrent = current
            val adjustedCurrentChanged = mutableListOf<EspansoSourceFile>()

            val resolvedIncoming = when (conflictStrategy) {
                ImportConflictStrategy.SKIP_EXISTING -> {
                    incoming.filterNot { item ->
                        item.trigger.trim().lowercase(java.util.Locale.ROOT) in usedTriggers
                    }.also { kept ->
                        val skippedCount = incoming.size - kept.size
                        if (skippedCount > 0) {
                            extraIssues += CompatibilityIssue(
                                CompatibilitySeverity.INFO,
                                targetPath,
                                "Skipped $skippedCount conflicting snippet(s) already in workspace.",
                            )
                        }
                    }
                }
                ImportConflictStrategy.KEEP_BOTH -> {
                    incoming.map { item -> renameConflictingMatch(item, usedTriggers) }
                }
                ImportConflictStrategy.OVERWRITE_EXISTING -> {
                    val collidingTriggers = incoming
                        .flatMap { it.triggers.map { trig -> trig.pattern.trim().lowercase(java.util.Locale.ROOT) } }
                        .filter { it in usedTriggers }
                        .toSet()
                    if (collidingTriggers.isNotEmpty()) {
                        val cleanup = removeCollidingMatchesLocked(
                            current = adjustedCurrent,
                            collidingTriggers = collidingTriggers,
                            excludedPaths = setOf(targetPath),
                        )
                        adjustedCurrent = cleanup.updatedFiles
                        adjustedCurrentChanged += cleanup.changedFiles
                        extraIssues += cleanup.issues
                    }
                    incoming
                }
            }

            if (resolvedIncoming.isEmpty()) {
                val decodedCurrent = decodeSourceSet(adjustedCurrent)
                return@withLock EspansoSourceImportResult(
                    matches = decodedCurrent.byPath.values.sumOf { it.matches.size },
                    issues = decodedCurrent.issues + extraIssues,
                )
            }

            val existingFile = adjustedCurrent.firstOrNull { it.relativePath == targetPath }
            val sanitizedIncoming = resolvedIncoming.map { match ->
                match.copy(
                    id = 0,
                    sourceFile = targetPath,
                    sourceMatchIndex = null,
                    options = match.options.normalizedCase(),
                )
            }
            val mergedMatches = if (existingFile == null) {
                sanitizedIncoming
            } else {
                val decoded = EspansoYamlCodec.decode(existingFile.content.removePrefix("\uFEFF"), targetPath, true)
                require(decoded.issues.none { it.severity == CompatibilitySeverity.ERROR }) {
                    "Cannot merge into a damaged source file: $targetPath"
                }
                val existingDecoded = decoded.matches.toMutableList()
                sanitizedIncoming.forEach { item ->
                    val replaceIdx = existingDecoded.indexOfFirst {
                        it.trigger.equals(item.trigger, ignoreCase = true)
                    }
                    if (replaceIdx >= 0) existingDecoded[replaceIdx] = item else existingDecoded += item
                }
                existingDecoded
            }
            val encoded = EspansoYamlCodec.encodeSpaced(mergedMatches, strictEspanso = false)
            require(encoded.yaml.isNotBlank()) { "Could not serialize imported snippets as YAML" }
            val targetFile = EspansoSourceFile(targetPath, encoded.yaml)
            val candidate = merge(adjustedCurrent, listOf(targetFile))
            val committed = commit(
                rawCurrent,
                candidate,
                adjustedCurrentChanged + listOf(targetFile),
                emptyList(),
                undoSource = baseName.takeIf { recordUndo },
            )
            committed.copy(issues = committed.issues + extraIssues)
        }
    }

    suspend fun createSourceFile(
        relativePath: String,
        initialContent: String = "matches: []\n",
    ): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            val safePath = EspansoFolderAccess.safeRelativePath(relativePath)
            EspansoYamlCodec.decode(initialContent.removePrefix("\uFEFF"), safePath, true)
            val current = readAuthoritative()
            require(current.none { it.relativePath.equals(safePath, ignoreCase = true) }) {
                "'$safePath' already exists"
            }
            val file = EspansoSourceFile(safePath, initialContent)
            commit(current, merge(current, listOf(file)), listOf(file), emptyList())
        }
    }

    /**
     * Removes the bundled example snippets without touching any user-authored file.
     *
     * We identify example snippets by their dedicated source file
     * ([ExampleSnippets.EXAMPLES_FILE]) rather than by trigger/content matching:
     * that file is created only by [installExampleSnippets], is never edited by
     * the visual UI, and living inside it is a stronger guarantee than any
     * trigger-based heuristic. Any snippet a user has copied into their own
     * file (base.yml or elsewhere) is therefore treated as user-owned and kept.
     */
    suspend fun removeExampleSnippets(): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            val current = readAuthoritative()
            val examplesFile = current.firstOrNull { it.relativePath == ExampleSnippets.EXAMPLES_FILE }
            val baseFile = current.firstOrNull { it.relativePath == BASE_FILE }
            val strippedBase = baseFile?.let { stripExamplesImport(it) }
            val changed = listOfNotNull(strippedBase)
            val deleted = listOfNotNull(examplesFile)
            if (changed.isEmpty() && deleted.isEmpty()) {
                return@withLock result(decodeSourceSet(current))
            }
            val candidate = current
                .filterNot { it.relativePath == ExampleSnippets.EXAMPLES_FILE }
                .map { file -> changed.firstOrNull { it.relativePath == file.relativePath } ?: file }
            commit(current, candidate, changed, deleted)
        }
    }

    private fun stripExamplesImport(base: EspansoSourceFile): EspansoSourceFile? {
        val paths = runCatching { EspansoYamlCodec.importPaths(base.content) }.getOrDefault(emptyList())
        if (paths.none { it.removePrefix("./") == ExampleSnippets.EXAMPLES_FILE }) return null
        // Only rewrite the imports block when it's free of comments / advanced YAML,
        // otherwise we would destroy the user's formatting. In the SOURCE_ONLY case
        // we drop the file and leave the (now dangling) import for the user to clean
        // up manually — that only surfaces as a decode warning, never data loss.
        if (EspansoSourceText.rootSectionVisualEditMode(base.content, "imports") != SourceEditMode.VISUAL) {
            return null
        }
        val remaining = paths.filterNot { it.removePrefix("./") == ExampleSnippets.EXAMPLES_FILE }
        val replacement = if (remaining.isEmpty()) null else buildString {
            appendLine("imports:")
            remaining.forEach { appendLine("  - $it") }
        }.trimEnd('\r', '\n')
        val updated = EspansoSourceText.replaceRootSection(base.content, "imports", replacement)
        return if (updated == base.content) null else base.copy(content = updated)
    }

    fun inspectFiles(incoming: List<EspansoSourceFile>): EspansoImportResult {
        val normalized = normalize(incoming)
        val decoded = decodeSourceSet(normalized)
        val importedMatches = normalized.flatMap { file -> decoded.byPath.getValue(file.relativePath).matches }
        val globals = normalized.asSequence()
            .filter { it.relativePath in decoded.activePaths }
            .flatMap { decoded.byPath.getValue(it.relativePath).globalVariables.asSequence() }
            .distinctBy(TemplateVariable::name)
            .toList()
        return EspansoImportResult(importedMatches, decoded.issues, globals)
    }

    suspend fun replaceSource(file: EspansoSourceFile): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            val normalized = normalize(listOf(file)).single()
            EspansoYamlCodec.decode(normalized.content.removePrefix("\uFEFF"), normalized.relativePath, true)
            val current = readAuthoritativeForEdit(normalized.relativePath)
            commit(current, merge(current, listOf(normalized)), listOf(normalized), emptyList())
        }
    }

    suspend fun saveMatch(match: TextMatch): Long = withContext(io) {
        mutation.withLock {
            val sourcePath = match.sourceFile?.let(EspansoFolderAccess::safeRelativePath) ?: BASE_FILE
            val current = readAuthoritativeForEdit(sourcePath, allowMissing = match.sourceMatchIndex == null)
            val original = current.firstOrNull { it.relativePath == sourcePath }
                ?: EspansoSourceFile(sourcePath, "matches: []\n")
            val rawIndex = match.sourceMatchIndex
            if (rawIndex != null) {
                require(match.sourceEditMode == SourceEditMode.VISUAL) {
                    "This match uses YAML formatting or fields that the visual editor cannot preserve. Open Source to edit it."
                }
                require(EspansoSourceText.visualEditMode(original.content, rawIndex) == SourceEditMode.VISUAL) {
                    "This match contains comments or YAML syntax that must be edited from Source."
                }
            }
            require(match.runtimeCompatibility == RuntimeCompatibility.PORTABLE) {
                "Desktop-only matches must be edited from Source."
            }
            val normalizedOptions = match.options.normalizedCase()
            val preparedMatch = match.copy(options = normalizedOptions)
            val encoded = EspansoYamlCodec.encodeMatchItems(preparedMatch, strictEspanso = false)
            require(encoded.yaml.isNotBlank()) { "Could not encode this match as Espanso YAML" }
            require(encoded.issues.none { it.severity == CompatibilitySeverity.ERROR }) {
                encoded.issues.first { it.severity == CompatibilitySeverity.ERROR }.message
            }
            val updatedText = if (rawIndex != null) {
                EspansoSourceText.replaceMatch(original.content, rawIndex, encoded.yaml)
            } else {
                EspansoSourceText.appendMatches(original.content, encoded.yaml)
            }
            val updated = original.copy(content = updatedText)
            EspansoYamlCodec.decode(updated.content, sourcePath, importsResolved = true)
            val preferredIndex = rawIndex ?: EspansoSourceText.matchSpans(updatedText).lastIndex
            val preferred = preparedMatch.copy(
                sourceFile = sourcePath,
                sourceMatchIndex = preferredIndex,
            )
            val result = commit(current, merge(current, listOf(updated)), listOf(updated), emptyList(), preferred)
            matches.matches.value.firstOrNull {
                it.sourceFile == sourcePath && it.sourceMatchIndex == preferredIndex
            }?.id ?: result.matches.toLong()
        }
    }

    /**
     * Changes the options of many snippets in one write. Snippets that only Source can edit are left
     * alone. Returns how many changed and how many were left.
     */
    suspend fun updateOptions(ids: Set<Long>, transform: (MatchOptions) -> MatchOptions): Pair<Int, Int> = withContext(io) {
        mutation.withLock {
            val selected = matches.matches.value.filter { it.id in ids && transform(it.options) != it.options }
            val paths = selected.mapNotNull { it.sourceFile }.distinct()
            if (paths.isEmpty()) return@withLock 0 to selected.size
            var current = emptyList<EspansoSourceFile>()
            paths.forEach { current = readAuthoritativeForEdit(it) }
            var changed = 0
            val updated = paths.map { path ->
                val original = current.firstOrNull { it.relativePath == path }
                    ?: throw EspansoFolderAccess.SourceConflictException("'$path' was removed. Sync and try again.")
                var content = original.content
                // Replacing an item keeps the position of the others, so the stored indexes stay valid.
                selected.filter { it.sourceFile == path && it.runsOnAndroid && it.canEditVisually }.forEach { match ->
                    val index = match.sourceMatchIndex ?: return@forEach
                    if (EspansoSourceText.visualEditMode(content, index) != SourceEditMode.VISUAL) return@forEach
                    val encoded = EspansoYamlCodec.encodeMatchItems(
                        match.copy(options = transform(match.options).normalizedCase()),
                        strictEspanso = false,
                    )
                    if (encoded.issues.any { it.severity == CompatibilitySeverity.ERROR }) return@forEach
                    content = EspansoSourceText.replaceMatch(content, index, encoded.yaml)
                    changed++
                }
                original.copy(content = content)
            }.filter { file -> current.first { it.relativePath == file.relativePath }.content != file.content }
            if (updated.isNotEmpty()) commit(current, merge(current, updated), updated, emptyList())
            changed to selected.size - changed
        }
    }

    suspend fun deleteMatch(match: TextMatch) = withContext(io) {
        mutation.withLock {
            val path = match.sourceFile ?: return@withLock matches.delete(match.id)
            val index = match.sourceMatchIndex ?: return@withLock matches.delete(match.id)
            val current = readAuthoritativeForEdit(path)
            val original = current.firstOrNull { it.relativePath == path }
                ?: throw EspansoFolderAccess.SourceConflictException("'$path' was removed. Sync and try again.")
            val updated = original.copy(content = EspansoSourceText.deleteMatch(original.content, index))
            EspansoYamlCodec.decode(updated.content, path, importsResolved = true)
            commit(current, merge(current, listOf(updated)), listOf(updated), emptyList())
        }
    }

    suspend fun saveGlobalVariables(updated: List<TemplateVariable>) = withContext(io) {
        mutation.withLock {
            val current = readAuthoritativeForEdit(BASE_FILE, allowMissing = true)
            val base = current.firstOrNull { it.relativePath == BASE_FILE }
                ?: EspansoSourceFile(BASE_FILE, "matches: []\n")
            require(EspansoSourceText.rootSectionVisualEditMode(base.content, "global_vars") == SourceEditMode.VISUAL) {
                "Global variables contain comments or advanced YAML. Edit them from Source."
            }
            require(updated.all { it.type.lowercase() in PORTABLE_VARIABLE_TYPES }) {
                "Desktop-only global variables must be edited from Source."
            }
            val revised = base.copy(
                content = EspansoSourceText.replaceRootSection(
                    base.content,
                    "global_vars",
                    EspansoYamlCodec.encodeGlobalVariablesSection(updated),
                ),
            )
            EspansoYamlCodec.decode(revised.content, BASE_FILE, importsResolved = true)
            commit(current, merge(current, listOf(revised)), listOf(revised), emptyList())
        }
    }

    /**
     * Makes [treeUri] the source folder. With [bringFiles] the current files are copied into it first;
     * otherwise only the folder's own files are used. A previously linked folder is never modified.
     */
    suspend fun linkFolder(
        treeUri: Uri,
        incoming: List<EspansoSourceFile>,
        bringFiles: Boolean,
    ): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            val scanned = normalize(incoming)
            val currentScan = normalize(EspansoFolderAccess.read(context, treeUri))
            require(currentScan == scanned) { "The folder changed while it was being linked. Scan it again." }
            val additions = if (bringFiles) {
                // The old folder may be gone or no longer readable; the local copy is the last good one.
                val mine = runCatching { readAuthoritative() }.getOrElse { readInternalFiles() }
                FolderMove.filesToCopy(mine, scanned)
            } else {
                emptyList()
            }
            val starter = EspansoSourceFile(BASE_FILE, ExampleSnippets.emptyBaseContent())
            additions.ifEmpty { if (scanned.isEmpty()) listOf(starter) else emptyList() }.forEach { file ->
                EspansoFolderAccess.writeSafely(context, treeUri, file, expectMissing = true)
            }
            val authoritative = normalize(EspansoFolderAccess.read(context, treeUri))
            val decoded = decodeSourceSet(authoritative)
            settings.setEspansoFolderUri(treeUri.toString())
            replaceInternalDirectory(authoritative)
            rebuildProjection(authoritative, decoded)
            publish(authoritative)
            mutableWorkspace.value = SourceWorkspaceState(true, lastSyncAt = System.currentTimeMillis())
            result(decoded)
        }
    }

    suspend fun syncLinkedFolder(): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            val uri = linkedUri() ?: throw IllegalStateException("No Espanso folder is linked")
            val authoritative = try {
                normalize(EspansoFolderAccess.read(context, uri))
            } catch (error: SecurityException) {
                mutableWorkspace.value = SourceWorkspaceState(
                    linked = true,
                    issue = "Folder permission was revoked. Re-link the folder to sync; using local backup copy.",
                    permissionLost = true,
                )
                throw error
            }
            val decoded = decodeSourceSet(authoritative)
            replaceInternalDirectory(authoritative)
            rebuildProjection(authoritative, decoded)
            publish(authoritative)
            mutableWorkspace.value = SourceWorkspaceState(
                linked = true,
                lastSyncAt = System.currentTimeMillis(),
                permissionLost = false,
            )
            result(decoded)
        }
    }

    suspend fun recordUndoSnapshot(sourceName: String) = withContext(io) {
        mutation.withLock {
            saveUndoSnapshotLocked(readAuthoritative(), sourceName)
        }
    }

    suspend fun undoLastImport(): EspansoSourceImportResult = withContext(io) {
        mutation.withLock {
            val snapshot = readUndoSnapshotLocked()
                ?: throw IllegalStateException("No import available to undo")
            val restoredFiles = snapshot.files.ifEmpty {
                listOf(EspansoSourceFile(BASE_FILE, ExampleSnippets.emptyBaseContent()))
            }
            check(snapshot.workspace == linkedUri()?.toString().orEmpty()) {
                "Cannot undo an import from a different workspace."
            }
            val normalized = normalize(restoredFiles)
            val current = readAuthoritative()
            check(snapshot.expectedFingerprint == null || snapshot.expectedFingerprint == computeFingerprint(current)) {
                "Snippets changed after import. Undo cancelled to preserve those edits."
            }
            val deleted = current.filter { old -> normalized.none { it.relativePath == old.relativePath } }
            val result = commit(
                current = current,
                candidate = normalized,
                changed = normalized,
                deleted = deleted,
            )
            matches.replaceCounters(snapshot.counters)
            settings.setGlobalVariables(snapshot.globals)
            undoFile.delete()
            mutableCanUndoLastImport.value = false
            result
        }
    }

    suspend fun unlinkFolder() = withContext(io) {
        mutation.withLock {
            linkedUri()?.let { uri ->
                runCatching {
                    val authoritative = normalize(EspansoFolderAccess.read(context, uri))
                    replaceInternalDirectory(authoritative)
                    rebuildProjection(authoritative)
                    publish(authoritative)
                }
            }
            settings.setEspansoFolderUri(null)
            mutableWorkspace.value = SourceWorkspaceState(false)
        }
    }

    suspend fun restoreFiles(restored: List<EspansoSourceFile>) = withContext(io) {
        mutation.withLock {
            if (restored.isEmpty()) return@withLock
            val normalized = normalize(restored)
            val current = readAuthoritative()
            commit(
                current,
                normalized,
                normalized,
                current.filter { old -> normalized.none { it.relativePath == old.relativePath } },
            )
        }
    }

    suspend fun reconcileSources() = withContext(io) {
        mutation.withLock {
            val current = readAuthoritative()
            replaceInternalDirectory(current)
            rebuildProjection(current)
            publish(current)
        }
    }

    suspend fun reset() = withContext(io) {
        mutation.withLock {
            root.deleteRecursively()
            root.mkdirs()
            undoFile.delete()
            mutableCanUndoLastImport.value = false
            settings.setLastWorkspaceFingerprint("")
            mutableFiles.value = emptyList()
            mutableWorkspace.value = SourceWorkspaceState(linked = linkedUri() != null)
        }
    }

    /** One source file as it is, or without the fields that only Expanda understands. */
    fun exportFile(
        file: EspansoSourceFile,
        strictEspanso: Boolean = settings.settings.value.strictEspansoExport,
    ): String = if (strictEspanso) EspansoSourceText.withoutExpandaFields(file.content) else file.content

    fun exportAll(strictEspanso: Boolean = settings.settings.value.strictEspansoExport): EspansoExportResult {
        val current = files.value
        if (current.size == 1) {
            return EspansoExportResult(exportFile(current.single(), strictEspanso), emptyList())
        }
        val portable = matches.matches.value.filter(TextMatch::runsOnAndroid)
        val result = EspansoYamlCodec.encode(
            portable,
            settings.settings.value.globalVariables,
            strictEspanso = strictEspanso,
        )
        return if (current.size <= 1) result else result.copy(
            issues = result.issues + CompatibilityIssue(
                CompatibilitySeverity.INFO,
                "Espanso export",
                "Several source files were combined. Export an exact file or use the linked folder to preserve layout.",
            ),
        )
    }

    private suspend fun readAuthoritative(): List<EspansoSourceFile> = linkedUri()?.let { uri ->
        normalize(EspansoFolderAccess.read(context, uri))
    } ?: readInternalFiles()

    private suspend fun readAuthoritativeForEdit(path: String, allowMissing: Boolean = false): List<EspansoSourceFile> {
        val current = readAuthoritative()
        val baseline = mutableFiles.value.firstOrNull { it.relativePath == path }
        val actual = current.firstOrNull { it.relativePath == path }
        if (baseline == null && actual != null && allowMissing) {
            publishConflict(current)
            throw EspansoFolderAccess.SourceConflictException("'$path' was created outside Expanda. Sync and try again.")
        }
        if (baseline != null && actual?.content != baseline.content) {
            publishConflict(current)
            throw EspansoFolderAccess.SourceConflictException("'$path' changed outside Expanda. Review the new source before saving.")
        }
        if (!allowMissing && actual == null) {
            publishConflict(current)
            throw EspansoFolderAccess.SourceConflictException("'$path' was removed. Sync and try again.")
        }
        return current
    }

    private suspend fun publishConflict(current: List<EspansoSourceFile>) {
        replaceInternalDirectory(current)
        rebuildProjection(current)
        publish(current)
        mutableWorkspace.value = SourceWorkspaceState(
            linked = linkedUri() != null,
            issue = "A source file changed outside Expanda. The latest version was loaded; your edit was not written.",
        )
    }

    private suspend fun commit(
        current: List<EspansoSourceFile>,
        candidate: List<EspansoSourceFile>,
        changed: List<EspansoSourceFile>,
        deleted: List<EspansoSourceFile>,
        preferred: TextMatch? = null,
        undoSource: String? = null,
    ): EspansoSourceImportResult {
        val normalizedCandidate = normalize(candidate)
        val decodedCandidate = decodeSourceSet(normalizedCandidate)
        if (undoSource != null) {
            saveUndoSnapshotLocked(current, undoSource, computeFingerprint(normalizedCandidate))
        }
        val uri = linkedUri()
        val authoritative = if (uri == null) {
            replaceInternalDirectory(normalizedCandidate)
            normalizedCandidate
        } else {
            val currentByPath = current.associateBy(EspansoSourceFile::relativePath)
            changed.forEach { file ->
                val old = currentByPath[file.relativePath]
                EspansoFolderAccess.writeSafely(
                    context,
                    uri,
                    file,
                    expectedContent = old?.content,
                    expectMissing = old == null,
                )
            }
            deleted.forEach { EspansoFolderAccess.deleteSafely(context, uri, it) }
            normalize(EspansoFolderAccess.read(context, uri)).also { actual ->
                changed.forEach { expected ->
                    check(actual.firstOrNull { it.relativePath == expected.relativePath }?.content == expected.content) {
                        "The storage provider did not commit '${expected.relativePath}'"
                    }
                }
                replaceInternalDirectory(actual)
            }
        }
        val decoded = if (authoritative == normalizedCandidate) decodedCandidate else decodeSourceSet(authoritative)
        rebuildProjection(authoritative, decoded, preferred)
        publish(authoritative)
        mutableWorkspace.value = SourceWorkspaceState(
            linked = uri != null,
            lastSyncAt = if (uri != null) System.currentTimeMillis() else null,
        )
        return result(decoded)
    }

    private fun result(decoded: DecodedSourceSet) = EspansoSourceImportResult(
        matches = decoded.byPath.values.sumOf { it.matches.size },
        issues = decoded.issues,
    )

    private fun annotate(file: EspansoSourceFile, decoded: List<TextMatch>): List<TextMatch> = decoded.map { match ->
        val rawIndex = requireNotNull(match.sourceMatchIndex)
        val textMode = EspansoSourceText.visualEditMode(file.content, rawIndex)
        match.copy(
            sourceFile = file.relativePath,
            sourceEditMode = if (
                match.sourceEditMode == SourceEditMode.SOURCE_ONLY || textMode == SourceEditMode.SOURCE_ONLY
            ) SourceEditMode.SOURCE_ONLY else SourceEditMode.VISUAL,
        )
    }

    private fun decodeSourceSet(sourceFiles: List<EspansoSourceFile>): DecodedSourceSet {
        val byFile = sourceFiles.associateBy(EspansoSourceFile::relativePath)
        val active = sourceFiles.asSequence()
            .filterNot { File(it.relativePath).name.startsWith('_') }
            .mapTo(linkedSetOf(), EspansoSourceFile::relativePath)
        val pending = ArrayDeque(active)
        val issues = mutableListOf<CompatibilityIssue>()
        val missingImportOwners = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val ownerPath = pending.removeFirst()
            val owner = byFile[ownerPath] ?: continue
            val imports = runCatching { EspansoYamlCodec.importPaths(owner.content) }.getOrElse { error ->
                issues += CompatibilityIssue(
                    CompatibilitySeverity.ERROR,
                    ownerPath,
                    error.message ?: "Invalid Espanso YAML",
                )
                emptyList()
            }
            imports.forEach { importedPath ->
                val resolved = resolveRelativeImport(ownerPath, importedPath, byFile.keys)
                if (resolved == null) {
                    missingImportOwners += ownerPath
                    issues += CompatibilityIssue(
                        CompatibilitySeverity.WARNING,
                        ownerPath,
                        "Import '$importedPath' is outside the linked folder or was not found on Android.",
                    )
                } else if (active.add(resolved)) {
                    pending.addLast(resolved)
                }
            }
        }
        val decoded = sourceFiles.associate { file ->
            file.relativePath to if (file.relativePath !in active) {
                EspansoImportResult(
                    matches = emptyList(),
                    issues = listOf(
                        CompatibilityIssue(
                            CompatibilitySeverity.INFO,
                            file.relativePath,
                            "Kept inactive because its file name begins with _ and no active file imports it.",
                        ),
                    ),
                )
            } else {
                runCatching {
                    EspansoYamlCodec.decode(
                        file.content.removePrefix("\uFEFF"),
                        file.relativePath,
                        importsResolved = true,
                    )
                }.getOrElse { error ->
                    EspansoImportResult(
                        matches = emptyList(),
                        issues = listOf(
                            CompatibilityIssue(
                                CompatibilitySeverity.ERROR,
                                file.relativePath,
                                error.message ?: "Invalid Espanso YAML",
                            ),
                        ),
                    )
                }.let { result ->
                    if (file.relativePath !in missingImportOwners) result else result.copy(
                        matches = result.matches.map { match ->
                            match.copy(
                                runtimeCompatibility = RuntimeCompatibility.DESKTOP_ONLY,
                                sourceEditMode = SourceEditMode.SOURCE_ONLY,
                                compatibilityWarnings = (
                                    match.compatibilityWarnings +
                                        "One or more imported files are missing, so this match is inactive on Android."
                                    ).distinct(),
                            )
                        },
                    )
                }
            }
        }
        return DecodedSourceSet(
            byPath = decoded,
            activePaths = active,
            issues = issues + decoded.values.flatMap(EspansoImportResult::issues),
        )
    }

    private suspend fun rebuildProjection(
        sourceFiles: List<EspansoSourceFile>,
        decoded: DecodedSourceSet = decodeSourceSet(sourceFiles),
        preferred: TextMatch? = null,
    ) {
        val previous = matches.matches.value
        val usedMetadataIds = mutableSetOf<Long>()
        val annotated = sourceFiles.associate { file ->
            file.relativePath to annotate(file, decoded.byPath.getValue(file.relativePath).matches)
        }
        val globals = sourceFiles.asSequence()
            .filter { it.relativePath in decoded.activePaths }
            .flatMap { decoded.byPath.getValue(it.relativePath).globalVariables.asSequence() }
            .distinctBy(TemplateVariable::name)
            .toList()
        val unsupportedGlobals = globals.filterNot { it.type.lowercase() in PORTABLE_VARIABLE_TYPES }.map { it.name }.toSet()

        val projectedByFile = linkedMapOf<String, List<TextMatch>>()
        sourceFiles.forEach { file ->
            val explicitMetaByIndex = decoded.byPath.getValue(file.relativePath).explicitMetadataByIndex
            val safe = annotated.getValue(file.relativePath).map { parsed ->
                val referencedNames = parsed.replacements
                    .flatMap { replacement -> referencedVariableNames(replacement) }
                    .toSet()
                val unsupportedGlobal = referencedNames.any { it in unsupportedGlobals }
                if (!unsupportedGlobal) parsed else parsed.copy(
                    runtimeCompatibility = RuntimeCompatibility.DESKTOP_ONLY,
                    sourceEditMode = SourceEditMode.SOURCE_ONLY,
                    compatibilityWarnings = (
                        parsed.compatibilityWarnings +
                            "This match depends on a desktop-only global variable."
                    ).distinct(),
                )
            }
            projectedByFile[file.relativePath] = reconcileMetadata(
                parsed = safe,
                previous = previous,
                preferred = preferred?.takeIf { it.sourceFile == file.relativePath },
                explicitMetaByIndex = explicitMetaByIndex,
                used = usedMetadataIds,
            )
        }
        matches.syncWorkspace(projectedByFile, deleteUnreferenced = true)
        settings.setGlobalVariables(globals)
        settings.setLastWorkspaceFingerprint(computeFingerprint(sourceFiles))
    }

    private fun reconcileMetadata(
        parsed: List<TextMatch>,
        previous: List<TextMatch>,
        preferred: TextMatch? = null,
        explicitMetaByIndex: Map<Int, ExplicitMatchMetadata> = emptyMap(),
        used: MutableSet<Long> = mutableSetOf(),
    ): List<TextMatch> = parsed.map { sourceMatch ->
        val exact = previous.firstOrNull {
            it.id !in used && it.sourceFile == sourceMatch.sourceFile &&
                it.sourceMatchIndex == sourceMatch.sourceMatchIndex && it.trigger == sourceMatch.trigger
        }
        val uniqueTrigger = previous.filter {
            it.id !in used && it.sourceFile == sourceMatch.sourceFile && it.trigger == sourceMatch.trigger
        }.singleOrNull()
        val legacyTrigger = previous.filter {
            it.id !in used && it.sourceFile == null && it.trigger == sourceMatch.trigger
        }.singleOrNull()
        val preferredForMatch = preferred?.takeIf {
            it.id !in used && it.sourceMatchIndex == sourceMatch.sourceMatchIndex
        }
        val metadata = preferredForMatch ?: exact ?: uniqueTrigger ?: legacyTrigger
        metadata?.id?.takeIf { it != 0L }?.let(used::add)
        val explicit = sourceMatch.sourceMatchIndex?.let(explicitMetaByIndex::get) ?: ExplicitMatchMetadata()
        val isVisualSave = preferredForMatch != null
        if (metadata == null) {
            if (sourceMatch.sourceFile == ExampleSnippets.EXAMPLES_FILE && sourceMatch.tags.isEmpty()) {
                sourceMatch.copy(tags = setOf(ExampleSnippets.EXAMPLES_TAG))
            } else {
                sourceMatch
            }
        } else {
            val resolvedTags = when {
                isVisualSave -> preferredForMatch.tags
                explicit.hasTags || sourceMatch.tags.isNotEmpty() -> sourceMatch.tags
                else -> metadata.tags
            }
            val resolvedEnabled = when {
                isVisualSave -> preferredForMatch.enabled
                explicit.hasEnabled -> sourceMatch.enabled
                else -> metadata.enabled
            }
            val resolvedIncluded = when {
                isVisualSave -> preferredForMatch.includedPackages
                explicit.hasIncludedPackages || sourceMatch.includedPackages.isNotEmpty() -> sourceMatch.includedPackages
                else -> metadata.includedPackages
            }
            val resolvedExcluded = when {
                isVisualSave -> preferredForMatch.excludedPackages
                explicit.hasExcludedPackages || sourceMatch.excludedPackages.isNotEmpty() -> sourceMatch.excludedPackages
                else -> metadata.excludedPackages
            }
            sourceMatch.copy(
                id = metadata.id,
                tags = resolvedTags,
                enabled = resolvedEnabled,
                includedPackages = resolvedIncluded,
                excludedPackages = resolvedExcluded,
                templateIndex = metadata.templateIndex,
                usageCount = metadata.usageCount,
                createdAt = metadata.createdAt,
                updatedAt = metadata.updatedAt,
            )
        }
    }

    private fun resolveRelativeImport(ownerPath: String, rawImport: String, available: Set<String>): String? {
        val normalizedImport = rawImport.replace('\\', '/')
        if (normalizedImport.startsWith('/') || Regex("^[A-Za-z]:/").containsMatchIn(normalizedImport)) return null
        val segments = ownerPath.substringBeforeLast('/', "")
            .split('/').filter(String::isNotBlank).toMutableList()
        normalizedImport.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isEmpty()) return null else segments.removeAt(segments.lastIndex)
                else -> segments += segment
            }
        }
        return segments.joinToString("/").takeIf { it in available }
    }

    private fun normalize(sourceFiles: List<EspansoSourceFile>): List<EspansoSourceFile> {
        val normalized = sourceFiles.map { file ->
            file.copy(relativePath = EspansoFolderAccess.safeRelativePath(file.relativePath))
        }
        val duplicate = normalized.groupBy(EspansoSourceFile::relativePath).entries.firstOrNull { it.value.size > 1 }
        require(duplicate == null) { "Duplicate source path '${duplicate?.key}'" }
        return normalized.sortedBy(EspansoSourceFile::relativePath)
    }

    private fun migrateLegacySyntaxInFiles(
        files: List<EspansoSourceFile>,
        linked: Uri?,
    ): List<EspansoSourceFile> {
        var changed = false
        val migrated = files.map { file ->
            val decoded = runCatching {
                EspansoYamlCodec.decode(
                    file.content.removePrefix("\uFEFF"),
                    file.relativePath,
                    importsResolved = true,
                )
            }.getOrNull() ?: return@map file
            val updatedMatches = decoded.matches.map(LegacyTemplateMigrator::migrateMatch)
            if (updatedMatches == decoded.matches) return@map file
            changed = true
            file.copy(
                content = EspansoYamlCodec.encode(updatedMatches, decoded.globalVariables).yaml,
            )
        }
        if (!changed) return files
        migrated.forEach { file ->
            if (linked != null) {
                EspansoFolderAccess.writeSafely(context, linked, file)
            }
        }
        if (linked == null) replaceInternalDirectory(migrated)
        val notice = "Converted legacy 0.2 template tokens to Espanso syntax."
        mutableWorkspace.value = mutableWorkspace.value.copy(
            issue = mutableWorkspace.value.issue?.let { "$it $notice" } ?: notice,
        )
        return migrated
    }

    private fun migrateLegacyMatches(legacy: List<TextMatch>): List<TextMatch> = splitTriggers(
        legacy.map(LegacyTemplateMigrator::migrateMatch).map { match ->
            match.copy(
                options = match.options.copy(
                    caseSensitive = !match.options.propagateCase,
                ),
                runtimeCompatibility = RuntimeCompatibility.PORTABLE,
                sourceEditMode = SourceEditMode.VISUAL,
                sourceFile = null,
                sourceMatchIndex = null,
            )
        },
    )

    private fun splitTriggers(rows: List<TextMatch>): List<TextMatch> =
        rows.flatMap { portable ->
            require(portable.triggers.isNotEmpty()) { "Cannot migrate a snippet without triggers" }
            val literals = portable.triggers.filter { it.kind == TriggerKind.TEXT }
            val regex = portable.triggers.filter { it.kind == TriggerKind.REGEX }
            buildList {
                if (literals.isNotEmpty()) add(portable.copy(triggers = literals))
                regex.forEach { trigger -> add(portable.copy(triggers = listOf(trigger))) }
            }
        }

    private fun merge(
        current: List<EspansoSourceFile>,
        incoming: List<EspansoSourceFile>,
    ): List<EspansoSourceFile> = (
        current.filterNot { old -> incoming.any { it.relativePath == old.relativePath } } + incoming
        ).sortedBy(EspansoSourceFile::relativePath)

    private suspend fun linkedUri(): Uri? = settings.currentSettings().espansoFolderUri?.let(Uri::parse)

    private fun readInternalFiles(): List<EspansoSourceFile> {
        if (!root.exists()) return emptyList()
        return root.walkTopDown()
            .filter(File::isFile)
            .filter { it.extension.equals("yml", true) || it.extension.equals("yaml", true) }
            .map { file ->
                EspansoSourceFile(
                    file.relativeTo(root).invariantSeparatorsPath,
                    file.readText(Charsets.UTF_8),
                )
            }
            .sortedBy(EspansoSourceFile::relativePath)
            .toList()
    }

    /** Ensures [BASE_FILE] exists in the active workspace. */
    suspend fun ensureBaseFile() = withContext(io) {
        mutation.withLock {
            val linked = linkedUri()
            val current = readAuthoritative()
            val (updated, created) = ensureBaseFileInWorkspace(current, linked)
            if (created) {
                rebuildProjection(updated)
                publish(updated)
            }
        }
    }

    private fun ensureBaseFileInWorkspace(
        current: List<EspansoSourceFile>,
        linked: Uri?,
    ): Pair<List<EspansoSourceFile>, Boolean> {
        if (current.any { it.relativePath == BASE_FILE }) return current to false
        val starter = EspansoSourceFile(BASE_FILE, ExampleSnippets.emptyBaseContent())
        if (linked != null) {
            EspansoFolderAccess.writeSafely(context, linked, starter, expectMissing = true)
            val authoritative = normalize(EspansoFolderAccess.read(context, linked))
            replaceInternalDirectory(authoritative)
            return authoritative to true
        }
        val candidate = merge(current, listOf(starter))
        replaceInternalDirectory(candidate)
        return candidate to true
    }

    private fun computeFingerprint(sourceFiles: List<EspansoSourceFile>): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        sourceFiles.sortedBy(EspansoSourceFile::relativePath).forEach { file ->
            digest.update(file.relativePath.toByteArray(Charsets.UTF_8))
            digest.update(0)
            digest.update(file.content.toByteArray(Charsets.UTF_8))
            digest.update(1)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun publish(sourceFiles: List<EspansoSourceFile>) {
        mutableFiles.value = sourceFiles.sortedBy(EspansoSourceFile::relativePath)
    }

    private fun recoverInterruptedSnapshotIfNeeded() {
        val parent = root.parentFile ?: return
        val staging = File(parent, "${root.name}-staging")
        val old = File(parent, "${root.name}-old")
        if (!root.exists() && old.exists()) {
            old.renameTo(root)
        }
        if (root.exists()) {
            staging.deleteRecursively()
            old.deleteRecursively()
        }
    }

    private data class ConflictCleanupResult(
        val updatedFiles: List<EspansoSourceFile>,
        val changedFiles: List<EspansoSourceFile>,
        val issues: List<CompatibilityIssue>,
    )

    private fun removeCollidingMatchesLocked(
        current: List<EspansoSourceFile>,
        collidingTriggers: Set<String>,
        excludedPaths: Set<String>,
    ): ConflictCleanupResult {
        val issues = mutableListOf<CompatibilityIssue>()
        val changed = mutableListOf<EspansoSourceFile>()
        val updated = current.map { file ->
            if (file.relativePath in excludedPaths) return@map file
            val decoded = runCatching {
                EspansoYamlCodec.decode(file.content.removePrefix("\uFEFF"), file.relativePath, true)
            }.getOrNull() ?: return@map file
            val collidingIndices = decoded.matches.mapNotNull { match ->
                val matchesConflict = match.triggers.any {
                    it.pattern.trim().lowercase(java.util.Locale.ROOT) in collidingTriggers
                }
                if (matchesConflict) match.sourceMatchIndex else null
            }.sortedDescending()
            if (collidingIndices.isEmpty()) return@map file
            var editedContent = file.content
            var skippedReadOnly = false
            collidingIndices.forEach { idx ->
                val visual = EspansoSourceText.visualEditMode(editedContent, idx) == SourceEditMode.VISUAL
                if (visual) {
                    editedContent = EspansoSourceText.deleteMatch(editedContent, idx)
                } else {
                    skippedReadOnly = true
                }
            }
            if (skippedReadOnly) {
                issues += CompatibilityIssue(
                    CompatibilitySeverity.WARNING,
                    file.relativePath,
                    "One or more colliding triggers in '${file.relativePath}' could not be overwritten automatically because the match contains comments or custom YAML.",
                )
            }
            if (editedContent != file.content) {
                file.copy(content = editedContent).also { changed += it }
            } else {
                file
            }
        }
        return ConflictCleanupResult(updated, changed, issues)
    }

    private fun renameConflictingMatch(match: TextMatch, usedTriggers: MutableSet<String>): TextMatch {
        val renamedTriggers = match.triggers.mapIndexed { idx, trig ->
            val key = trig.pattern.trim().lowercase(java.util.Locale.ROOT)
            if (key !in usedTriggers) {
                usedTriggers += key
                trig
            } else if (idx == 0) {
                var candidate = "${trig.pattern}-import"
                var suffix = 2
                while (candidate.trim().lowercase(java.util.Locale.ROOT) in usedTriggers) {
                    candidate = "${trig.pattern}-import-$suffix"
                    suffix++
                }
                usedTriggers += candidate.trim().lowercase(java.util.Locale.ROOT)
                trig.copy(pattern = candidate)
            } else {
                trig
            }
        }
        return match.copy(triggers = renamedTriggers)
    }

    private data class ImportUndoSnapshot(
        val sourceName: String,
        val files: List<EspansoSourceFile>,
        val globals: List<TemplateVariable>,
        val counters: Map<String, Long>,
        val expectedFingerprint: String?,
        val workspace: String,
    )

    private suspend fun saveUndoSnapshotLocked(
        current: List<EspansoSourceFile>,
        sourceName: String,
        expectedFingerprint: String? = null,
    ) {
        val currentSettings = settings.currentSettings()
        val payload = JSONObject().apply {
            put("sourceName", sourceName)
            put("workspace", currentSettings.espansoFolderUri.orEmpty())
            put("expectedFingerprint", expectedFingerprint.orEmpty())
            put("files", JSONArray().apply {
                current.forEach { file ->
                    put(JSONObject().apply {
                        put("path", file.relativePath)
                        put("content", file.content)
                    })
                }
            })
            put("globals", TemplateVariableJsonCodec.toJsonArray(currentSettings.globalVariables))
            put("counters", JSONObject().apply {
                matches.readCounters().forEach { (k, v) -> put(k, v) }
            })
        }
        val tmp = File(undoFile.parentFile, "${undoFile.name}.tmp")
        tmp.writeText(payload.toString(), Charsets.UTF_8)
        check(tmp.renameTo(undoFile)) { "Could not save the import undo snapshot" }
        mutableCanUndoLastImport.value = true
    }

    private fun readUndoSnapshotLocked(): ImportUndoSnapshot? {
        if (!undoFile.exists()) return null
        return runCatching {
            val obj = JSONObject(undoFile.readText(Charsets.UTF_8))
            val filesJson = obj.getJSONArray("files")
            val files = buildList {
                for (i in 0 until filesJson.length()) {
                    val item = filesJson.getJSONObject(i)
                    add(EspansoSourceFile(item.getString("path"), item.getString("content")))
                }
            }
            val variables = obj.getJSONArray("globals")
            val globals = TemplateVariableJsonCodec.decode(variables)
            require(globals.size == variables.length())
            val countersObj = obj.getJSONObject("counters")
            val counters = buildMap<String, Long> {
                countersObj.keys().forEach { key -> put(key, countersObj.getLong(key)) }
            }
            ImportUndoSnapshot(
                sourceName = obj.getString("sourceName"),
                workspace = obj.getString("workspace"),
                expectedFingerprint = obj.getString("expectedFingerprint").takeIf { it.isNotBlank() },
                files = files,
                globals = globals,
                counters = counters,
            )
        }.getOrNull()
    }

    private fun replaceInternalDirectory(sourceFiles: List<EspansoSourceFile>) {
        val staging = File(root.parentFile, "${root.name}-staging")
        staging.deleteRecursively()
        staging.mkdirs()
        sourceFiles.forEach { file ->
            val relative = EspansoFolderAccess.safeRelativePath(file.relativePath)
            File(staging, relative).apply {
                parentFile?.mkdirs()
                writeText(file.content, Charsets.UTF_8)
            }
        }
        val old = File(root.parentFile, "${root.name}-old")
        old.deleteRecursively()
        if (root.exists() && !root.renameTo(old)) throw IllegalStateException("Could not replace source snapshot")
        if (!staging.renameTo(root)) {
            old.renameTo(root)
            throw IllegalStateException("Could not install source snapshot")
        }
        old.deleteRecursively()
    }

    companion object {
        const val BASE_FILE = "base.yml"
        const val MIGRATION_FILE = "expanda-migrated.yml"
        private val PORTABLE_VARIABLE_TYPES = setOf(
            "echo", "date", "choice", "random", "clipboard", "form", "match",
            "counter", "uuid", "contact", "plugin",
        )
    }
}
