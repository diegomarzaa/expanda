package dev.diego.expanda.plugin

/**
 * Curated offline Recipes Gallery and static catalog metadata.
 * Zero network calls are ever made by Expanda; users can browse and install recipes offline
 * or inspect the online plugin catalog docs in a browser.
 */
object RecipeGallery {
    const val CATALOG_DOCS_URL = "https://github.com/diegomarzaa/expanda/blob/main/docs/PLUGINS.md"

    val packs: List<RecipePack> = listOf(
        RecipePack(
            id = "recipe.daily_essentials",
            title = "Daily Productivity Essentials",
            description = "Quick email sign-offs, ISO dates, timestamps, and meeting follow-up templates.",
            category = RecipeCategory.PRODUCTIVITY,
            tags = setOf("essentials", "email", "dates"),
            yamlContent = """
                matches:
                  - triggers: [":br", ";br"]
                    replace: |
                      Best regards,
                      $|$
                  - trigger: ":today"
                    replace: "{{iso}}"
                    vars:
                      - name: iso
                        type: date
                        params:
                          format: "%Y-%m-%d"
                  - trigger: ":now"
                    replace: "{{ts}}"
                    vars:
                      - name: ts
                        type: date
                        params:
                          format: "%Y-%m-%d %H:%M"
                  - trigger: ":meeting"
                    replace: |
                      ### Meeting Notes ({{today}})
                      - Attendees: $|$
                      - Decisions:
                      - Next steps:
                    vars:
                      - name: today
                        type: date
                        params:
                          format: "%Y-%m-%d"
            """.trimIndent() + "\n",
        ),
        RecipePack(
            id = "recipe.spanish_replies",
            title = "Respuestas rápidas (Español)",
            description = "Frases cotidianas, despedidas amables y recordatorios frecuentes en español.",
            category = RecipeCategory.SPANISH,
            tags = setOf("es", "email", "mensajes"),
            yamlContent = """
                matches:
                  - triggers: [":saludo", ";hola"]
                    replace: |
                      ¡Hola! $|$
                  - trigger: ":gracias"
                    replace: "Muchas gracias por tu tiempo y ayuda. Un saludo."
                  - trigger: ":luego"
                    replace: "Ahora mismo estoy en una reunión, te escribo en cuanto salga."
                  - trigger: ":fechaes"
                    replace: "{{hoy}}"
                    vars:
                      - name: hoy
                        type: date
                        params:
                          format: "%d/%m/%Y"
                          locale: "es_ES"
            """.trimIndent() + "\n",
        ),
        RecipePack(
            id = "recipe.developer_markdown",
            title = "Developer & Markdown Snippets",
            description = "Fenced code blocks, PR review checklist, issue bug report template, and UUID generator.",
            category = RecipeCategory.DEVELOPER,
            tags = setOf("dev", "markdown", "github"),
            yamlContent = """
                matches:
                  - trigger: ":code"
                    replace: |
                      ```
                      $|$
                      ```
                  - trigger: ":prcheck"
                    replace: |
                      - [ ] Tests added and passing
                      - [ ] Docs/CHANGELOG updated
                      - [ ] Verified on release build
                  - trigger: ":id"
                    replace: "{{uid}}"
                    vars:
                      - name: uid
                        type: uuid
            """.trimIndent() + "\n",
        ),
        RecipePack(
            id = "recipe.obsidian_capture",
            title = "Obsidian & Daily Note Vault Pack",
            description = "Callouts, daily journal headers, and WikiLinks ready for Obsidian Mobile.",
            category = RecipeCategory.NOTES,
            tags = setOf("obsidian", "notes", "markdown"),
            yamlContent = """
                matches:
                  - trigger: ":note"
                    replace: |
                      > [!NOTE]
                      > $|$
                  - trigger: ":todo"
                    replace: "- [ ] $|$"
                  - trigger: ":daily"
                    replace: |
                      ## {{date}}
                      ### Priorities
                      - [ ] $|$
                      ### Quick Log
                    vars:
                      - name: date
                        type: date
                        params:
                          format: "%Y-%m-%d (%A)"
            """.trimIndent() + "\n",
        ),
        RecipePack(
            id = "recipe.support_forms",
            title = "Structured Forms & Follow-up Templates",
            description = "Interactive Espanso form dialogs with choices and multi-line summaries.",
            category = RecipeCategory.UTILS,
            tags = setOf("forms", "support"),
            yamlContent = """
                matches:
                  - trigger: ":replyform"
                    replace: "{{f}}"
                    vars:
                      - name: f
                        type: form
                        params:
                          layout: "Hi [[name]],\nStatus: [[status]]\nNotes: [[notes]]"
                          fields:
                            status:
                              type: choice
                              values:
                                - Resolved
                                - In progress
                                - Needs details
                            notes:
                              multiline: true
            """.trimIndent() + "\n",
        ),
        RecipePack(
            id = "recipe.automation_examples",
            title = "Tasker & Termux Action Starters",
            description = "Template snippets showing explicit Intent and counter integration.",
            category = RecipeCategory.AUTOMATION,
            tags = setOf("tasker", "automation"),
            yamlContent = """
                matches:
                  - trigger: ":ticket"
                    replace: "TKT-{{seq}}"
                    vars:
                      - name: seq
                        type: counter
                        params:
                          key: "ticket_seq"
                          start: 100
                          pad: 4
                  - trigger: ":morningroutine"
                    replace: "Triggered morning checklist at {{time}}"
                    vars:
                      - name: time
                        type: date
                        params:
                          format: "%H:%M"
                    x_expanda:
                      intent_action: "tasker:MorningRoutine"
            """.trimIndent() + "\n",
        ),
    )

    val catalogEntries: List<RemoteCatalogEntry> = listOf(
        RemoteCatalogEntry(
            id = "expanda.sample-pack",
            name = "Sample Declarative Pack",
            description = "Community YAML + dynamic variable pack format with zero executable code.",
            kind = "Declarative ZIP Pack",
            minProtocolVersion = 1,
            docsUrl = CATALOG_DOCS_URL,
        ),
        RemoteCatalogEntry(
            id = "expanda.sample-external",
            name = "Sample External Provider APK",
            description = "Open ContentProvider v1 companion APK template with explicit consent and cert pinning.",
            kind = "External APK Plugin (v1)",
            minProtocolVersion = 1,
            docsUrl = CATALOG_DOCS_URL,
        ),
        RemoteCatalogEntry(
            id = "expanda.tasker-bridge",
            name = "Tasker / Termux Companion Guide",
            description = "Recipe patterns and Intent examples for triggering automations locally.",
            kind = "Automation Bridge Spec",
            minProtocolVersion = 1,
            docsUrl = CATALOG_DOCS_URL,
        ),
    )
}
