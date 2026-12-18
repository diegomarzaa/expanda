package dev.diego.expanda.plugin

import android.content.Context
import android.content.Intent
import android.net.Uri

data class ParsedAutomationSpec(
    val mode: Mode,
    val action: String,
    val targetPackage: String? = null,
    val uri: String? = null,
    val extras: Map<String, String> = emptyMap(),
) {
    enum class Mode { BROADCAST, ACTIVITY, VIEW_URI }
}

/**
 * Parses and dispatches user-configured Intent / Broadcast / URI triggers for Tasker,
 * MacroDroid, Termux, or companion tools without requesting background execution permissions.
 *
 * Supported spec formats in snippet `intent_action`:
 * - `broadcast:com.pkg/com.action` or `broadcast:com.action`
 * - `activity:com.pkg/com.action`
 * - `uri:tasker://assistant?task=Morning` or `uri:https://example.org`
 * - `tasker:TaskName` (dispatches explicit Tasker `net.dinglisch.android.tasker.ACTION_TASK` broadcast with `task_name` extra)
 */
object AutomationBridgeExecutor {
    private val ALLOWED_URI_SCHEMES = setOf("tasker", "termux", "obsidian", "https", "http", "mailto")

    fun parseSpec(raw: String): Result<ParsedAutomationSpec> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Automation action spec is empty" }
        val scheme = trimmed.substringBefore(':').lowercase()
        val body = trimmed.substringAfter(':', "").trim()
        require(body.isNotEmpty()) { "Missing action payload after '$scheme:'" }

        when (scheme) {
            "tasker" -> ParsedAutomationSpec(
                mode = ParsedAutomationSpec.Mode.BROADCAST,
                action = "net.dinglisch.android.tasker.ACTION_TASK",
                targetPackage = "net.dinglisch.android.tasker",
                extras = mapOf("task_name" to body),
            )
            "broadcast", "activity" -> {
                val (pkg, actionPart) = if ('/' in body) {
                    body.substringBefore('/').takeIf(String::isNotBlank) to body.substringAfter('/')
                } else {
                    null to body
                }
                val actionName = actionPart.substringBefore('?').trim()
                require(actionName.isNotEmpty()) { "Missing Intent action name" }
                val extras = parseQueryParams(actionPart.substringAfter('?', ""))
                ParsedAutomationSpec(
                    mode = if (scheme == "broadcast") ParsedAutomationSpec.Mode.BROADCAST else ParsedAutomationSpec.Mode.ACTIVITY,
                    action = actionName,
                    targetPackage = pkg,
                    extras = extras,
                )
            }
            "uri" -> {
                val uriScheme = body.substringBefore(':').lowercase()
                require(uriScheme in ALLOWED_URI_SCHEMES) {
                    "Unsupported automation URI scheme '$uriScheme'"
                }
                ParsedAutomationSpec(
                    mode = ParsedAutomationSpec.Mode.VIEW_URI,
                    action = Intent.ACTION_VIEW,
                    uri = body,
                )
            }
            else -> throw IllegalArgumentException("Unknown automation prefix '$scheme' (use tasker:, broadcast:, activity:, or uri:)")
        }
    }

    fun execute(context: Context, rawSpec: String): Result<ParsedAutomationSpec> = runCatching {
        val parsed = parseSpec(rawSpec).getOrThrow()
        when (parsed.mode) {
            ParsedAutomationSpec.Mode.BROADCAST -> {
                val intent = Intent(parsed.action).apply {
                    parsed.targetPackage?.let { setPackage(it) }
                    parsed.extras.forEach { (k, v) -> putExtra(k, v) }
                }
                context.sendBroadcast(intent)
            }
            ParsedAutomationSpec.Mode.ACTIVITY -> {
                val intent = Intent(parsed.action).apply {
                    parsed.targetPackage?.let { setPackage(it) }
                    parsed.extras.forEach { (k, v) -> putExtra(k, v) }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            ParsedAutomationSpec.Mode.VIEW_URI -> {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(requireNotNull(parsed.uri))).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
        parsed
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val key = pair.substringBefore('=').trim()
            if (key.isBlank()) null else key to Uri.decode(pair.substringAfter('=', ""))
        }.toMap()
    }
}
