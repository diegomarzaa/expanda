package dev.diego.expanda.ui.snippets

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.ui.graphics.vector.ImageVector
import dev.diego.expanda.R
import dev.diego.expanda.data.packs.SnippetPack
import dev.diego.expanda.data.packs.SnippetPackCategory
import dev.diego.expanda.data.packs.SnippetPackIcon

/** Localised titles and icons for the catalog. Pack data itself stays language-neutral. */
@StringRes
internal fun packTitleRes(pack: SnippetPack): Int = when (pack.id) {
    "getting_started" -> R.string.snp_pack_getting_started_title
    "replies_es" -> R.string.snp_pack_replies_es_title
    "replies_en" -> R.string.snp_pack_replies_en_title
    "dates_times" -> R.string.snp_pack_dates_times_title
    "work_email" -> R.string.snp_pack_work_email_title
    "development_markdown" -> R.string.snp_pack_development_markdown_title
    "personal_data" -> R.string.snp_pack_personal_data_title
    else -> R.string.snp_pack_quick_capture_notes_title
}

@StringRes
internal fun packDescriptionRes(pack: SnippetPack): Int = when (pack.id) {
    "getting_started" -> R.string.snp_pack_getting_started_desc
    "replies_es" -> R.string.snp_pack_replies_es_desc
    "replies_en" -> R.string.snp_pack_replies_en_desc
    "dates_times" -> R.string.snp_pack_dates_times_desc
    "work_email" -> R.string.snp_pack_work_email_desc
    "development_markdown" -> R.string.snp_pack_development_markdown_desc
    "personal_data" -> R.string.snp_pack_personal_data_desc
    else -> R.string.snp_pack_quick_capture_notes_desc
}

@StringRes
internal fun categoryTitleRes(category: SnippetPackCategory): Int = when (category) {
    SnippetPackCategory.GETTING_STARTED -> R.string.snp_cat_start
    SnippetPackCategory.REPLIES -> R.string.snp_cat_replies
    SnippetPackCategory.DATES -> R.string.snp_cat_dates
    SnippetPackCategory.WORK -> R.string.snp_cat_work
    SnippetPackCategory.DEVELOPMENT -> R.string.snp_cat_dev
    SnippetPackCategory.PERSONAL -> R.string.snp_cat_personal
    SnippetPackCategory.INTEGRATIONS -> R.string.snp_cat_integration
}

internal fun packIcon(icon: SnippetPackIcon): ImageVector = when (icon) {
    SnippetPackIcon.START -> Icons.Default.RocketLaunch
    SnippetPackIcon.CHAT -> Icons.Default.Chat
    SnippetPackIcon.CALENDAR -> Icons.Default.DateRange
    SnippetPackIcon.MAIL -> Icons.Default.Email
    SnippetPackIcon.CODE -> Icons.Default.Code
    SnippetPackIcon.PERSON -> Icons.Default.Badge
    SnippetPackIcon.NOTE -> Icons.Default.NoteAdd
}
