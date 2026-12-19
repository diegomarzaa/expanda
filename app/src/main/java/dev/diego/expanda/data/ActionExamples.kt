package dev.diego.expanda.data

import android.content.Context
import dev.diego.expanda.R
import dev.diego.expanda.engine.ActionChain
import dev.diego.expanda.engine.ActionScope
import dev.diego.expanda.engine.CustomReplacement
import dev.diego.expanda.engine.UserActions
import dev.diego.expanda.engine.UserScript

/**
 * Ready-made actions and scripts that show what chains and JavaScript can do. They are added
 * once, switched off, each with a test text, and they are the starting points of the
 * "New action" and "New script" editors. Fixed ids keep re-imports from duplicating them.
 */
object ActionExamples {
    private fun regex(find: String, replace: String) =
        ActionChain.inlineRule(CustomReplacement(find = find, replace = replace, regex = true))

    fun chains(context: Context): List<ActionChain> {
        val res = context.resources
        return listOf(
            ActionChain(
                id = "chain_ex_branch",
                name = res.getString(R.string.act_example_chain_branch),
                shortcut = ",a1",
                steps = listOf("remove_diacritics", "lowercase", regex("[^a-z0-9]+", "-"), regex("^-+|-+$", "")),
                sample = res.getString(R.string.act_example_chain_branch_sample),
            ),
            ActionChain(
                id = "chain_ex_shopping",
                name = res.getString(R.string.act_example_chain_shopping),
                shortcut = ",a2",
                steps = listOf("delete_blank_lines", "lowercase", "unique_lines", "sort_lines", regex("(?m)^(.+)$", "- [ ] $1")),
                sample = res.getString(R.string.act_example_chain_shopping_sample),
            ),
            ActionChain(
                id = "chain_ex_pdf",
                name = res.getString(R.string.act_example_chain_pdf),
                shortcut = ",a3",
                steps = listOf(
                    regex("(?m)[ \\t]+$", ""),
                    regex("([^\\n])\\n(?=[^\\n])", "$1 "),
                    regex(" {2,}", " "),
                    "delete_blank_lines",
                    "sentence_case",
                ),
                sample = res.getString(R.string.act_example_chain_pdf_sample),
            ),
            ActionChain(
                id = "chain_ex_link",
                name = res.getString(R.string.act_example_chain_link),
                shortcut = ",a4",
                steps = listOf("url_decode", regex("^.*[?&]q=([^&]*).*$", "$1"), "title_case"),
                sample = res.getString(R.string.act_example_chain_link_sample),
            ),
        ).map { it.copy(enabled = false) }
    }

    fun scripts(context: Context): List<UserScript> {
        val res = context.resources
        fun code(file: String) = context.assets.open("script-templates/$file.js").bufferedReader().use { it.readText() }
        return listOf(
            UserScript("script_ex_csv", res.getString(R.string.act_example_script_csv), ",j1", code("csv_table"),
                ActionScope.FIELD, enabled = false, sample = res.getString(R.string.act_example_script_csv_sample)),
            UserScript("script_ex_calc", res.getString(R.string.act_example_script_calc), ",j2", code("notepad_calculator"),
                ActionScope.FIELD, enabled = false, sample = res.getString(R.string.act_example_script_calc_sample)),
            UserScript("script_ex_dates", res.getString(R.string.act_example_script_dates), ",j3", code("relative_dates"),
                ActionScope.FIELD, enabled = false, sample = res.getString(R.string.act_example_script_dates_sample)),
            UserScript("script_ex_tasks", res.getString(R.string.act_example_script_tasks), ",j4", code("task_priorities"),
                ActionScope.FIELD, enabled = false, sample = res.getString(R.string.act_example_script_tasks_sample)),
            UserScript("script_ex_json", res.getString(R.string.act_example_script_json), ",j5", code("json_outline"),
                ActionScope.FIELD, enabled = false, sample = res.getString(R.string.act_example_script_json_sample)),
        )
    }

    fun all(context: Context) = UserActions(scripts = scripts(context), chains = chains(context))
}
