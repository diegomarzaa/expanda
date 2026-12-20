package dev.diego.expanda.data

/** How a snippet behaves when desktop Espanso reads the same file. */
enum class EspansoLevel {
    SAME,
    /** Espanso loads it, but ignores part of what it does here. */
    DIFFERENT,
    /** Espanso cannot write it correctly. */
    EXPANDA_ONLY,
    /** Uses options that only exist on a computer, such as shell commands. */
    DESKTOP_ONLY,
}

/** What changes in Espanso. */
enum class EspansoDifference {
    VARIABLES, DISABLED, SAVES_NOTE, IMAGE, AUTOMATION, CASE, DELIMITER, APPS, SEQUENTIAL, EXTRA_TRIGGERS,
}

data class EspansoCheck(val level: EspansoLevel, val differences: List<EspansoDifference>)

/**
 * Compares the snippets with what desktop Espanso supports. Espanso ignores `x_expanda` and other
 * fields it does not know, so most snippets still load there; this tells which ones change.
 */
object EspansoCompatibility {
    private val EXPANDA_VARIABLES = setOf("counter", "uuid", "contact", "plugin")
    private val REFERENCE = Regex("""\{\{\s*([\w-]+)""")

    fun check(match: TextMatch, globalVariables: List<TemplateVariable> = emptyList()): EspansoCheck {
        if (!match.runsOnAndroid) return EspansoCheck(EspansoLevel.DESKTOP_ONLY, emptyList())
        val regex = match.triggers.any { it.kind == TriggerKind.REGEX }
        val differences = buildList {
            if (usesExpandaVariables(match, globalVariables)) add(EspansoDifference.VARIABLES)
            if (!match.enabled) add(EspansoDifference.DISABLED)
            if (!match.captureTargetId.isNullOrBlank()) add(EspansoDifference.SAVES_NOTE)
            if (!match.imagePath.isNullOrBlank()) add(EspansoDifference.IMAGE)
            if (!match.intentAction.isNullOrBlank()) add(EspansoDifference.AUTOMATION)
            // Espanso regex triggers are always exact, also when they ask to copy capitals.
            val mode = match.options.caseMode
            if (mode == CaseMode.ANY || (mode == CaseMode.COPY && regex)) add(EspansoDifference.CASE)
            if (match.options.activation == TriggerActivation.DELIMITER) add(EspansoDifference.DELIMITER)
            if (match.includedPackages.isNotEmpty() || match.excludedPackages.isNotEmpty()) add(EspansoDifference.APPS)
            if (match.selectionMode == TemplateSelectionMode.SEQUENTIAL && match.replacements.size > 1) {
                add(EspansoDifference.SEQUENTIAL)
            }
            if (regex && match.triggers.size > 1) add(EspansoDifference.EXTRA_TRIGGERS)
        }
        val level = when {
            EspansoDifference.VARIABLES in differences -> EspansoLevel.EXPANDA_ONLY
            differences.isNotEmpty() -> EspansoLevel.DIFFERENT
            else -> EspansoLevel.SAME
        }
        return EspansoCheck(level, differences)
    }

    private fun usesExpandaVariables(match: TextMatch, globals: List<TemplateVariable>): Boolean {
        fun TemplateVariable.onlyHere() = type.lowercase() in EXPANDA_VARIABLES
        if (match.vars.any { it.onlyHere() }) return true
        val shared = globals.filter { it.onlyHere() }.mapTo(hashSetOf()) { it.name }
        if (shared.isEmpty()) return false
        val texts = match.replacements + match.vars.map { it.paramsJson }
        return texts.any { text -> REFERENCE.findAll(text).any { it.groupValues[1] in shared } }
    }
}
