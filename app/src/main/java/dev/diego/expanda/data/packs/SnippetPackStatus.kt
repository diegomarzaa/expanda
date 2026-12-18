package dev.diego.expanda.data.packs

import dev.diego.expanda.data.ExampleSnippets

/** A user snippet reduced to what the catalog needs: its triggers and the source file it lives in. */
data class OwnedTriggers(
    val triggers: List<String>,
    val sourceFile: String?,
)

/**
 * Builds what the Snippet packs screen shows. A pack is listed only when its plugin is active
 * (and, for capture packs, a destination exists). It counts as installed when every one of its
 * triggers already exists in the user's snippets.
 */
fun buildSnippetPackCatalogState(
    library: SnippetPackLibrary,
    snippets: List<OwnedTriggers>,
    sourceFiles: Collection<String>,
    activePluginIds: Set<String>,
    captureTargetName: String?,
): SnippetPackCatalogState {
    val userTriggers = snippets.flatMap { snippet ->
        snippet.triggers.map(SnippetPackPlanner::normalize)
    }.toSet()
    val entries = SnippetPackCatalog.packs
        .filter { pack ->
            val requires = pack.requiresPluginId ?: return@filter true
            requires in activePluginIds && captureTargetName != null
        }
        .map { pack ->
            val summary = library.summary(pack)
            val normalized = summary.triggers.map(SnippetPackPlanner::normalize)
            SnippetPackEntry(
                pack = pack,
                snippetCount = summary.snippetCount,
                triggers = summary.triggers,
                installed = normalized.isNotEmpty() && normalized.all { it in userTriggers },
                removable = snippets.any { it.sourceFile == pack.sourcePath },
            )
        }
    return SnippetPackCatalogState(
        entries = entries,
        legacyExamplesPresent = sourceFiles.any { it == ExampleSnippets.EXAMPLES_FILE },
        captureTargetName = captureTargetName,
    )
}
