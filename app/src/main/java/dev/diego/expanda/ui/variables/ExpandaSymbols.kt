package dev.diego.expanda.ui.variables

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import dev.diego.expanda.R
import dev.diego.expanda.engine.EditableVariableType

/**
 * Icon glyphs of the bundled Material Symbols Rounded subset (`res/font/expanda_symbols.ttf`,
 * Apache 2.0). Only the glyphs listed here are included in the subset; add a codepoint to
 * both the font and this file together.
 */
internal object ExpandaSymbols {
    val family: FontFamily by lazy { FontFamily(Font(R.font.expanda_symbols)) }

    const val DATE = ""        // calendar_today
    const val COUNTER = ""     // numbers
    const val CLIPBOARD = ""   // content_paste
    const val CURSOR = ""      // text_select_end
    const val CHOICE = ""      // checklist
    const val FORM = ""        // dynamic_form
    const val RANDOM = ""      // casino
    const val MATCH = ""       // call_merge
    const val TRANSFORM = ""   // format_size
    const val UUID = ""        // fingerprint
    const val CONTACT = ""     // contacts
    const val PLUGIN = ""      // extension
    const val TEXT = ""        // notes
    const val REFERENCE = ""   // data_object: captures and unknown references
}

/** Glyph shown in front of a variable of [type]; unknown types use the generic reference glyph. */
internal fun glyphForVariableType(type: EditableVariableType?): String = when (type) {
    EditableVariableType.TEXT -> ExpandaSymbols.TEXT
    EditableVariableType.DATE -> ExpandaSymbols.DATE
    EditableVariableType.CLIPBOARD -> ExpandaSymbols.CLIPBOARD
    EditableVariableType.RANDOM -> ExpandaSymbols.RANDOM
    EditableVariableType.CHOICE -> ExpandaSymbols.CHOICE
    EditableVariableType.FORM -> ExpandaSymbols.FORM
    EditableVariableType.MATCH -> ExpandaSymbols.MATCH
    EditableVariableType.COUNTER -> ExpandaSymbols.COUNTER
    EditableVariableType.UUID -> ExpandaSymbols.UUID
    EditableVariableType.CONTACT -> ExpandaSymbols.CONTACT
    EditableVariableType.PLUGIN -> ExpandaSymbols.PLUGIN
    null -> ExpandaSymbols.REFERENCE
}
