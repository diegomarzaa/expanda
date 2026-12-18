package dev.diego.expanda.engine

import dev.diego.expanda.data.TemplateVariable
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Natural dates resolved against a fixed clock: Wednesday 19 Aug 2026, 10:15:30 UTC. */
class NaturalDateContractTest {
    private val wednesday: ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.parse("2026-08-19T10:15:30Z"), ZoneId.of("UTC"))

    @Test fun `offset shifts the date by whole seconds`() {
        assertEquals("2026-08-20", DateSpec(offsetSeconds = 86_400L).resolve(wednesday).toLocalDate().toString())
        assertEquals("2026-08-18", DateSpec(offsetSeconds = -86_400L).resolve(wednesday).toLocalDate().toString())
    }

    @Test fun `next weekday is strictly after today`() {
        assertEquals(DayOfWeek.FRIDAY, DateSpec(nextWeekday = DayOfWeek.FRIDAY).resolve(wednesday).dayOfWeek)
        assertEquals("2026-08-21", DateSpec(nextWeekday = DayOfWeek.FRIDAY).resolve(wednesday).toLocalDate().toString())
        // Same weekday as today means next week, not today.
        assertEquals("2026-08-26", DateSpec(nextWeekday = DayOfWeek.WEDNESDAY).resolve(wednesday).toLocalDate().toString())
    }

    @Test fun `month start and end resolve inside the current month`() {
        assertEquals("2026-08-01", DateSpec(monthEdge = MonthEdge.START).resolve(wednesday).toLocalDate().toString())
        assertEquals("2026-08-31", DateSpec(monthEdge = MonthEdge.END).resolve(wednesday).toLocalDate().toString())
    }

    @Test fun `month end respects leap and non-leap februaries`() {
        val februaryNonLeap = ZonedDateTime.of(2027, 2, 10, 12, 0, 0, 0, ZoneId.of("UTC"))
        val februaryLeap = ZonedDateTime.of(2028, 2, 10, 12, 0, 0, 0, ZoneId.of("UTC"))
        assertEquals("2027-02-28", DateSpec(monthEdge = MonthEdge.END).resolve(februaryNonLeap).toLocalDate().toString())
        assertEquals("2028-02-29", DateSpec(monthEdge = MonthEdge.END).resolve(februaryLeap).toLocalDate().toString())
    }

    @Test fun `params read the espanso offset plus the weekday extra`() {
        val spec = DateSpec.fromParams(JSONObject().put("offset", "1d").put("weekday", "friday"))
        assertEquals(86_400L, spec.offsetSeconds)
        assertEquals(DayOfWeek.FRIDAY, spec.nextWeekday)
        assertNull(spec.monthEdge)
    }

    @Test fun `missing params mean no shift`() {
        assertEquals(DateSpec(), DateSpec.fromParams(JSONObject()))
    }

    @Test fun `renderer applies the natural date params with the fixed clock`() {
        val variable = TemplateVariable(
            name = "next",
            type = "date",
            paramsJson = """{"format":"%Y-%m-%d","offset":"1d","weekday":"friday"}""",
        )
        val text = TemplateTestSupport.renderer().render("{{next}}", listOf(variable)).text
        assertEquals("2026-08-21", text)
    }

    @Test fun `presets round trip through their spec`() {
        listOf(
            DatePreset.TOMORROW,
            DatePreset.YESTERDAY,
            DatePreset.MONTH_START,
            DatePreset.MONTH_END,
        ).forEach { preset ->
            assertEquals(preset, DatePreset.of(DatePreset.spec(preset)))
        }
    }

    @Test fun `in N days converts the amount to seconds`() {
        assertEquals(3 * 86_400L, DatePreset.spec(DatePreset.IN_DAYS, amount = 3L).offsetSeconds)
        assertEquals(DatePreset.IN_DAYS, DatePreset.of(DatePreset.spec(DatePreset.IN_DAYS, amount = 3L)))
    }
}
