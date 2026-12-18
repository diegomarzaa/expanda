package dev.diego.expanda.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleSnippetsTest {
    @Test
    fun `onboarding trial snippet expands its trigger and ignores other text`() {
        assertEquals(";hello", ExampleSnippets.TRIAL_TRIGGER)
        val expanded = ExampleSnippets.expandTrial("Hi " + ExampleSnippets.TRIAL_TRIGGER)
        assertEquals("Hi Hello! Thanks for getting in touch.", expanded)
        assertEquals(";hell", ExampleSnippets.expandTrial(";hell"))
    }

    @Test
    fun `legacy examples file keeps its historical name so it can be found and removed`() {
        assertEquals("_examples.yml", ExampleSnippets.EXAMPLES_FILE)
    }
}
