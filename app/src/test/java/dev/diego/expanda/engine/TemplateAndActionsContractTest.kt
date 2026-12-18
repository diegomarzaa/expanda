package dev.diego.expanda.engine

import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.MatchTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

class TemplateAndActionsContractTest {
    private val fixedClock = Clock.fixed(Instant.parse("2026-07-04T15:08:09Z"), ZoneId.of("UTC"))
    private val actionEngine = ActionEngine()

    @Test
    fun `DateFormatMapper formats full strftime tokens safely with literal words and locales`() {
        val dt = ZonedDateTime.ofInstant(fixedClock.instant(), fixedClock.zone)
        val formatted = DateFormatMapper.format(
            dt,
            "Today is %A, %F at %H:%M %% (%P)",
            Locale.US,
        )
        assertEquals("Today is Saturday, 2026-07-04 at 15:08 % (pm)", formatted)

        val spanish = DateFormatMapper.format(
            dt,
            "%A",
            DateFormatMapper.parsePosixLocale("es_ES.UTF-8"),
        )
        assertEquals("sábado", spanish.lowercase(Locale.forLanguageTag("es-ES")))

        assertEquals(86_400L, DateFormatMapper.parseOffsetSeconds("+1d"))
        assertEquals(-7_200L, DateFormatMapper.parseOffsetSeconds("-2h"))
        assertEquals(90_000L, DateFormatMapper.parseOffsetSeconds("+1d1h"))
        assertTrue(DateFormatMapper.presetsForLocale(Locale.forLanguageTag("es-ES")).any { it.strftimeFormat == "%d/%m/%Y" })
    }

    @Test
    fun `TemplateRenderer supports pipes, counter, uuid, contact, plugin, parent cursor, and choice optionValues`() {
        var seq = 10L
        val renderer = TemplateRenderer(
            clock = fixedClock,
            counterProvider = { _, _, step -> val cur = seq; seq += step; cur },
            contactResolver = { key -> if (key == "email") "team@expanda.app" else null },
            pluginVariableResolver = { plugin, key, _ -> if (plugin == "demo" && key == "status") "Online" else null },
            random = Random(1234L),
        )
        val vars = listOf(
            TemplateVariable("name", "echo", """{"echo":"  ana lopez  "}"""),
            TemplateVariable("inv", "counter", """{"key":"inv","pad":4,"prefix":"INV-"}"""),
            TemplateVariable("uid", "uuid", """{"format":"short"}"""),
            TemplateVariable("contact_email", "contact", """{"field":"email"}"""),
            TemplateVariable("plug", "plugin", """{"plugin":"demo","key":"status"}"""),
            TemplateVariable("pick", "choice", """{"values":[{"label":"Support","id":"support@expanda.app"}]}"""),
        )
        val rendered = renderer.render(
            "{{name | trim | title}} #{{inv}} [{{uid}}] {{contact_email}} ({{plug | lower}}) {{pick}}",
            vars,
        )
        assertEquals("Ana Lopez #INV-0010 [", rendered.text.substring(0, 21))
        assertTrue(rendered.text.contains("] team@expanda.app (online) "))
        assertEquals(listOf("Support"), rendered.fields.single().options)
        assertEquals(listOf("support@expanda.app"), rendered.fields.single().optionValues)
    }

    @Test
    fun `nested match preserves parent cursor and caps huge output at 64KB`() {
        val child = TextMatch(triggers = listOf(MatchTrigger(":sig")), replacements = listOf("Signed"))
        val renderer = TemplateRenderer(matchResolver = { trigger -> if (trigger == ":sig") child else null })
        val rendered = renderer.render("Hi $|$, {{s}}", listOf(TemplateVariable("s", "match", """{"trigger":":sig"}""")))
        assertEquals("Hi , Signed", rendered.text)
        assertEquals(3, rendered.cursorOffset)

        val giant = "X".repeat(80_000)
        val capped = renderer.render("{{g}}", listOf(TemplateVariable("g", "echo", """{"echo":"$giant"}""")))
        assertEquals(TemplateRenderer.MAX_RENDERED_CHARS, capped.text.length)
    }

    @Test
    fun `MathEvaluator uses BigDecimal precision and bounds deep nesting`() {
        assertEquals(BigDecimal("0.3"), MathEvaluator.evaluateDecimal("0.1 + 0.2").getOrThrow())
        assertTrue(MathEvaluator.evaluate("1 / 0").isFailure)
        val tooDeep = "(".repeat(80) + "1" + ")".repeat(80)
        assertTrue(MathEvaluator.evaluate(tooDeep).isFailure)
    }

    @Test
    fun `ActionEngine handles mid-text math cursor, 1_000 grouping, smart sentenceCase, apostrophes, and offline actions`() {
        val midMath = actionEngine.execute(ActionContext("Sum: 2+3== next", cursor = "Sum: 2+3==".length))!!
        assertEquals("Sum: 5 next", midMath.text)
        assertEquals("Sum: 5".length, midMath.selectionStart)

        assertEquals("1 000", actionEngine.processSelectedText("number_space", "1,000"))
        assertEquals("Hello world. How is it?", actionEngine.processSelectedText("sentence_case", "HELLO WORLD. how IS IT?"))
        assertEquals("Don't Stop Now", actionEngine.processSelectedText("title_case", "don't STOP now"))
        assertEquals("a b/c", actionEngine.processSelectedText("url_decode", "a%20b%2Fc"))
        assertEquals("a%20b%2Fc", actionEngine.processSelectedText("url_encode", "a b/c"))
        assertEquals("aGVsbG8=", actionEngine.processSelectedText("base64_encode", "hello"))
        assertEquals("hello", actionEngine.processSelectedText("base64_decode", "aGVsbG8="))
        assertEquals("alpha\nbeta", actionEngine.processSelectedText("sort_lines", "beta\nalpha"))
        assertEquals("hello-world", actionEngine.processSelectedText("slugify", "Héllo, World!"))
        assertEquals("2 words, 11 chars", actionEngine.processSelectedText("word_count", "hello world"))

        val pickerReq = actionEngine.execute(ActionContext("hi ,ch", 6))!!
        assertEquals(ActionRequest.OpenClipboardPicker, pickerReq.request)

        assertTrue(ActionEngine.definitions.all { !it.enabledByDefault })
        assertNotNull(UUID.fromString(actionEngine.processSelectedText("uuid", "x")))
    }

    @Test
    fun `TemplateTokenEditor deletes full emoji surrogate pairs cleanly and rewrites pipes`() {
        val emojiText = "Hi \uD83D\uDE00 there"
        val back = TemplateTokenEditor.deleteBackward(emojiText, "Hi \uD83D\uDE00".length)
        assertEquals("Hi  there", back.text)
        assertFalse(back.text.any { it.isSurrogate() })

        val rewritten = TemplateTokenEditor.rewriteVariableReferences("{{old | upper}}!", "old", "new")
        assertEquals("{{new | upper}}!", rewritten.text)
    }
}
