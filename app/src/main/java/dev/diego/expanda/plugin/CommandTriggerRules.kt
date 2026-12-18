package dev.diego.expanda.plugin

/**
 * Validation for the typing triggers of the Command Palette and inline search. An empty trigger
 * is valid and means "off". Anything else must be short, typable without spaces, different from the
 * other trigger, and must not collide with a text action shortcut (typing `,uu` would otherwise also
 * open the palette when the trigger is `uu`).
 */
object CommandTriggerRules {
    const val MAX_LENGTH = 6

    enum class Problem { TOO_SHORT, TOO_LONG, HAS_SPACE, SAME_AS_OTHER, CONFLICTS_WITH_ACTION }

    fun check(trigger: String, other: String, actionShortcuts: Collection<String>): Problem? {
        val value = trigger.trim()
        if (value.isEmpty()) return null
        return when {
            value.any(Char::isWhitespace) -> Problem.HAS_SPACE
            value.length < 2 -> Problem.TOO_SHORT
            value.length > MAX_LENGTH -> Problem.TOO_LONG
            value == other.trim() -> Problem.SAME_AS_OTHER
            actionShortcuts.any { shortcut -> shortcut == value || shortcut.endsWith(value) || value.endsWith(shortcut) } ->
                Problem.CONFLICTS_WITH_ACTION
            else -> null
        }
    }
}
