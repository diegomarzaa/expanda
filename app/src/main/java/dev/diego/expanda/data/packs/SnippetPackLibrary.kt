package dev.diego.expanda.data.packs

import dev.diego.expanda.data.EspansoYamlCodec
import java.util.concurrent.ConcurrentHashMap

/** What the catalog needs from a pack's YAML, parsed once. */
data class SnippetPackSummary(
    val snippetCount: Int,
    /** Every trigger string in the pack, in file order. */
    val triggers: List<String>,
)

/**
 * Reads bundled packs through [readAsset] (the APK assets in production, files in tests).
 * Pure Kotlin: no Android types.
 */
class SnippetPackLibrary(private val readAsset: (String) -> String) {
    private val summaries = ConcurrentHashMap<String, SnippetPackSummary>()

    /**
     * Pack YAML ready to write. For packs that need a capture destination, [captureTargetId] is
     * required and is written into every snippet.
     */
    fun yaml(pack: SnippetPack, captureTargetId: String? = null): String {
        val raw = readAsset(pack.assetPath)
        if (!raw.contains(SnippetPackCatalog.CAPTURE_TARGET_PLACEHOLDER)) return raw
        val target = requireNotNull(captureTargetId) { "${pack.id} needs a capture destination" }
        require(SAFE_ID.matches(target)) { "Invalid capture destination id" }
        return raw.replace(SnippetPackCatalog.CAPTURE_TARGET_PLACEHOLDER, target)
    }

    fun summary(pack: SnippetPack): SnippetPackSummary = summaries.getOrPut(pack.id) {
        val decoded = EspansoYamlCodec.decode(readAsset(pack.assetPath), pack.id, importsResolved = true)
        SnippetPackSummary(
            snippetCount = decoded.matches.size,
            triggers = decoded.matches.flatMap { match -> match.triggers.map { it.pattern } },
        )
    }

    private companion object {
        val SAFE_ID = Regex("""[A-Za-z0-9_.-]{1,64}""")
    }
}
