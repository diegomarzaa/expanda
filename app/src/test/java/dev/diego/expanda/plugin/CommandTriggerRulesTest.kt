package dev.diego.expanda.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandTriggerRulesTest {
    private val actionShortcuts = listOf(",uu", ",ll", ",==", ",ch")

    @Test
    fun emptyTriggerIsValidAndMeansOff() {
        assertNull(CommandTriggerRules.check("", "", actionShortcuts))
        assertNull(CommandTriggerRules.check("   ", ".search", actionShortcuts))
    }

    @Test
    fun defaultPaletteTriggerIsAccepted() {
        assertNull(CommandTriggerRules.check(",,", ".search", actionShortcuts))
    }

    @Test
    fun rejectsSingleCharacterAndSpaces() {
        assertEquals(CommandTriggerRules.Problem.TOO_SHORT, CommandTriggerRules.check(";", "", actionShortcuts))
        assertEquals(CommandTriggerRules.Problem.HAS_SPACE, CommandTriggerRules.check(";; x", "", actionShortcuts))
    }

    @Test
    fun rejectsTooLongTriggers() {
        assertEquals(
            CommandTriggerRules.Problem.TOO_LONG,
            CommandTriggerRules.check("abcdefg", "", actionShortcuts),
        )
    }

    @Test
    fun rejectsSameTriggerAsTheOtherField() {
        assertEquals(CommandTriggerRules.Problem.SAME_AS_OTHER, CommandTriggerRules.check(",,", ",,", actionShortcuts))
    }

    @Test
    fun rejectsTriggersThatWouldFireTextActions() {
        // Typing ",uu" would end with "uu" and open the palette too.
        assertEquals(CommandTriggerRules.Problem.CONFLICTS_WITH_ACTION, CommandTriggerRules.check("uu", "", actionShortcuts))
        assertEquals(CommandTriggerRules.Problem.CONFLICTS_WITH_ACTION, CommandTriggerRules.check(",uu", "", actionShortcuts))
    }
}
