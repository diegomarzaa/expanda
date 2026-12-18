package dev.diego.expanda.data.packs

import dev.diego.expanda.data.ImportConflictStrategy
import java.util.Locale

/** What the user picks when a pack reuses triggers that they already have from elsewhere. */
enum class SnippetConflictChoice(val strategy: ImportConflictStrategy) {
    /** Safe default: existing snippets stay untouched and only new triggers are added. */
    ADD_NEW_ONLY(ImportConflictStrategy.SKIP_EXISTING),
    REPLACE_EXISTING(ImportConflictStrategy.OVERWRITE_EXISTING),
    KEEP_BOTH(ImportConflictStrategy.KEEP_BOTH),
}

/** Result of comparing a pack's triggers with the ones the user already has. */
data class SnippetPackPlan(
    val triggers: List<String>,
    val conflictingTriggers: List<String>,
) {
    val needsConfirmation: Boolean get() = conflictingTriggers.isNotEmpty()
}

object SnippetPackPlanner {
    /** Espanso-style comparison: surrounding spaces and letter case are ignored. */
    fun normalize(trigger: String): String = trigger.trim().lowercase(Locale.ROOT)

    /**
     * [existingTriggers] must hold only triggers that do not come from the pack being installed.
     * Triggers already installed from the same pack are not conflicts.
     */
    fun plan(packTriggers: Collection<String>, existingTriggers: Collection<String>): SnippetPackPlan {
        val existing = existingTriggers.map(::normalize).filter(String::isNotEmpty).toSet()
        val triggers = packTriggers.map(String::trim).filter(String::isNotEmpty).distinctBy(::normalize)
        val conflicts = triggers.filter { normalize(it) in existing }
        return SnippetPackPlan(triggers = triggers, conflictingTriggers = conflicts)
    }

    fun strategyFor(choice: SnippetConflictChoice): ImportConflictStrategy = choice.strategy
}
