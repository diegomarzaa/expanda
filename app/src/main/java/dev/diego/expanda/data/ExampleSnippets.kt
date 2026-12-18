package dev.diego.expanda.data

/**
 * Legacy example file handling plus the onboarding trial snippet.
 *
 * The bundled example list was replaced by snippet packs (see `packs/SnippetPackCatalog`).
 * `_examples.yml` is only recognised so installs made before the change keep working and
 * can be removed from the Snippet packs screen.
 */
object ExampleSnippets {
    const val EXAMPLES_FILE = "_examples.yml"
    const val EXAMPLES_TAG = "examples"

    fun emptyBaseContent(): String = "matches: []\n"

    const val TRIAL_TRIGGER = ";hello"
    private val trial = TextMatch(
        triggers = listOf(MatchTrigger(TRIAL_TRIGGER)),
        replacements = listOf("Hello! Thanks for getting in touch."),
        label = "Simple replacement",
    )

    fun expandTrial(text: String): String {
        if (!text.endsWith(TRIAL_TRIGGER)) return text
        val engine = dev.diego.expanda.engine.ExpansionEngine()
        val found = engine.findMatch(text, text.length, listOf(trial)) ?: return text
        val rendered = dev.diego.expanda.engine.TemplateRenderer().render(trial.replace)
        return engine.applyMatch(text, found, rendered).text
    }
}
