package dev.diego.expanda.engine

import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import java.time.Clock
import kotlin.random.Random

/**
 * Renders a template with example values for the editor's live preview.
 *
 * Uses the real [TemplateRenderer], so the preview matches what expansion will produce:
 * - the counter shows its start value (no database writes while editing),
 * - the clipboard shows [clipboardText],
 * - form and choice fields show a `[label]` placeholder,
 * - random values come from a fixed seed so the preview does not flicker.
 */
object TemplatePreview {
    fun render(
        template: String,
        variables: List<TemplateVariable>,
        snippets: List<TextMatch> = emptyList(),
        clipboardText: String = "",
        clock: Clock = Clock.systemDefaultZone(),
    ): String {
        val renderer = TemplateRenderer(
            clock = clock,
            clipboard = { clipboardText },
            matchResolver = { trigger -> snippets.firstOrNull { it.trigger == trigger }?.takeIf { it.replacements.isNotEmpty() } },
            random = Random(PREVIEW_SEED),
            counterProvider = { _, start, _ -> start },
        )
        val first = renderer.render(template, variables)
        if (first.fields.isEmpty()) return first.text
        val values = first.fields.associate { field -> field.name to "[${field.label}]" }
        return renderer.render(template, variables, fieldValues = values).text
    }

    private const val PREVIEW_SEED = 7
}
