package dev.diego.expanda.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EspansoCompatibilityTest {
    private val plain = TextMatch(triggers = listOf(MatchTrigger(";a")), replacements = listOf("x"))
    private fun differences(match: TextMatch) = EspansoCompatibility.check(match).differences

    @Test
    fun `each Expanda feature is reported and plain snippets are not`() {
        assertEquals(EspansoCheck(EspansoLevel.SAME, emptyList()), EspansoCompatibility.check(plain))
        assertEquals(EspansoLevel.SAME, EspansoCompatibility.check(plain.copy(options = MatchOptions().withCase(CaseMode.COPY))).level)
        mapOf(
            EspansoDifference.DISABLED to plain.copy(enabled = false),
            EspansoDifference.SAVES_NOTE to plain.copy(captureTargetId = "inbox", captureOnly = true),
            EspansoDifference.IMAGE to plain.copy(imagePath = "a.png"),
            EspansoDifference.AUTOMATION to plain.copy(intentAction = "broadcast:x"),
            EspansoDifference.CASE to plain.copy(options = MatchOptions().withCase(CaseMode.ANY)),
            EspansoDifference.DELIMITER to plain.copy(options = MatchOptions(activation = TriggerActivation.DELIMITER)),
            EspansoDifference.APPS to plain.copy(includedPackages = setOf("com.x")),
            EspansoDifference.SEQUENTIAL to plain.copy(replacements = listOf("a", "b"), selectionMode = TemplateSelectionMode.SEQUENTIAL),
            EspansoDifference.EXTRA_TRIGGERS to plain.copy(triggers = listOf(MatchTrigger("a+", TriggerKind.REGEX), MatchTrigger(";b"))),
        ).forEach { (difference, match) ->
            assertEquals(EspansoCheck(EspansoLevel.DIFFERENT, listOf(difference)), EspansoCompatibility.check(match))
        }
        assertEquals(EspansoLevel.DESKTOP_ONLY, EspansoCompatibility.check(plain.copy(runtimeCompatibility = RuntimeCompatibility.DESKTOP_ONLY)).level)
    }

    @Test
    fun `variables Espanso lacks count when they are used, also from the shared ones`() {
        val counter = TemplateVariable("n", "counter")
        assertEquals(listOf(EspansoDifference.VARIABLES), differences(plain.copy(vars = listOf(counter))))
        val uses = plain.copy(replacements = listOf("#{{ n }}"))
        assertEquals(EspansoLevel.EXPANDA_ONLY, EspansoCompatibility.check(uses, listOf(counter)).level)
        assertEquals(EspansoLevel.SAME, EspansoCompatibility.check(plain, listOf(counter)).level)
        assertEquals(EspansoLevel.SAME, EspansoCompatibility.check(uses, listOf(TemplateVariable("n", "date"))).level)
    }

    @Test
    fun `the standard export only removes Expanda blocks`() {
        val source = """
            # header
            global_vars:
              - name: x
                type: shell
            matches:
              - trigger: ";a"   # keep
                replace: |
                  first
                  x_expanda: this is text
                x_expanda:
                  tags: [one]

                  enabled: false
                word: true

              - trigger: ";b"
                x_expanda: { case_sensitive: false }
                replace: "b"
              -
                trigger: ";c"
                replace: "{{o}}"
                vars:
                  - name: o
                    type: shell
                x_expanda:
                  capture_target: inbox
        """.trimIndent() + "\n"
        val expected = """
            # header
            global_vars:
              - name: x
                type: shell
            matches:
              - trigger: ";a"   # keep
                replace: |
                  first
                  x_expanda: this is text
                word: true

              - trigger: ";b"
                replace: "b"
              -
                trigger: ";c"
                replace: "{{o}}"
                vars:
                  - name: o
                    type: shell
        """.trimIndent() + "\n"
        assertEquals(expected, EspansoSourceText.withoutExpandaFields(source))
        assertEquals(expected, EspansoSourceText.withoutExpandaFields(expected))
        assertEquals(expected.replace("\n", "\r\n"), EspansoSourceText.withoutExpandaFields(source.replace("\n", "\r\n")))
    }

    @Test
    fun `files written by Expanda come out clean`() {
        val matches = listOf(
            plain.copy(tags = setOf("t"), captureTargetId = "inbox", options = MatchOptions().withCase(CaseMode.ANY)),
            plain.copy(triggers = listOf(MatchTrigger(";b")), replacements = listOf("one\ntwo\n")),
        )
        val source = EspansoYamlCodec.encodeSpaced(matches).yaml
        assertTrue("x_expanda" in source)
        val clean = EspansoSourceText.withoutExpandaFields(source)
        assertFalse("x_expanda" in clean)
        assertEquals(matches.map { it.trigger to it.replace }, EspansoYamlCodec.decode(clean).matches.map { it.trigger to it.replace })
    }
}
