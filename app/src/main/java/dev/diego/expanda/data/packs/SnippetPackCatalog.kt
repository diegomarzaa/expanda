package dev.diego.expanda.data.packs

import dev.diego.expanda.plugin.BuiltInPlugins

/** Sections of the Snippet packs screen, in display order. Titles live in `snp_cat_*`. */
enum class SnippetPackCategory {
    GETTING_STARTED,
    REPLIES,
    DATES,
    WORK,
    DEVELOPMENT,
    PERSONAL,
    INTEGRATIONS,
}

/** Icon key; the UI maps each one to a Material icon. */
enum class SnippetPackIcon { START, CHAT, CALENDAR, MAIL, CODE, PERSON, NOTE }

/**
 * One bundled pack. The YAML lives in `assets/packs/<id>.yml` as a valid Espanso match file.
 * Title and description are resolved in the UI from `snp_pack_<id>_title` / `_desc`.
 *
 * [requiresPluginId] hides the pack unless that built-in plugin is active. Packs that use it also
 * need a capture destination, which is written at install time.
 */
data class SnippetPack(
    val id: String,
    val category: SnippetPackCategory,
    val icon: SnippetPackIcon,
    val requiresPluginId: String? = null,
) {
    /** Asset path inside the APK. */
    val assetPath: String get() = "packs/$id.yml"

    /** Relative path of the Espanso source file that holds the installed copy. */
    val sourcePath: String get() = "packs/$id.yml"
}

object SnippetPackCatalog {
    /** Placeholder in `x_expanda.capture_target` that is replaced with the real destination id. */
    const val CAPTURE_TARGET_PLACEHOLDER = "__CAPTURE_TARGET__"

    val packs: List<SnippetPack> = listOf(
        SnippetPack("getting_started", SnippetPackCategory.GETTING_STARTED, SnippetPackIcon.START),
        SnippetPack("replies_es", SnippetPackCategory.REPLIES, SnippetPackIcon.CHAT),
        SnippetPack("replies_en", SnippetPackCategory.REPLIES, SnippetPackIcon.CHAT),
        SnippetPack("dates_times", SnippetPackCategory.DATES, SnippetPackIcon.CALENDAR),
        SnippetPack("work_email", SnippetPackCategory.WORK, SnippetPackIcon.MAIL),
        SnippetPack("development_markdown", SnippetPackCategory.DEVELOPMENT, SnippetPackIcon.CODE),
        SnippetPack("personal_data", SnippetPackCategory.PERSONAL, SnippetPackIcon.PERSON),
        SnippetPack(
            id = "quick_capture_notes",
            category = SnippetPackCategory.INTEGRATIONS,
            icon = SnippetPackIcon.NOTE,
            requiresPluginId = BuiltInPlugins.QUICK_CAPTURE,
        ),
    )

    fun byId(id: String): SnippetPack? = packs.firstOrNull { it.id == id }
}

/** One pack as the catalog shows it, after plugin availability and install state are applied. */
data class SnippetPackEntry(
    val pack: SnippetPack,
    val snippetCount: Int,
    /** Every trigger string in the pack, in file order. */
    val triggers: List<String>,
    /** Every trigger of the pack already exists in the user's snippets. */
    val installed: Boolean,
    /** At least one snippet came from this pack, so it can be removed. */
    val removable: Boolean,
)

/** Everything the Snippet packs screen renders. */
data class SnippetPackCatalogState(
    val entries: List<SnippetPackEntry> = emptyList(),
    /** `_examples.yml` from installs before packs existed; removable from the screen. */
    val legacyExamplesPresent: Boolean = false,
    /** Name of the destination that capture packs will write to, if any. */
    val captureTargetName: String? = null,
)
