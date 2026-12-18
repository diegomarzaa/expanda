package com.example.expanda.sampleplugin

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * Minimal external APK ContentProvider implementing Expanda Plugin Protocol v1.
 *
 * Security contract:
 * - Expanda discovers the provider via `dev.diego.expanda.action.PLUGIN_PROVIDER`.
 * - Users must explicitly grant capabilities & pin this APK's SHA-256 certificate in Settings/Plugins.
 * - Expanda enforces a 2,000 ms call timeout and a 3-failure circuit breaker.
 * - Expanda never forwards screen contents or ambient field text to this provider.
 */
class SampleExpandaPluginProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        return when (method) {
            "manifest" -> Bundle().apply {
                putInt("protocol_version", 1)
                putString("plugin_id", "ext.com.example.expanda.sampleplugin")
                putString("name", "Sample Productivity Plugin")
                putString("description", "Computes lightweight offline tokens and Command Palette actions.")
                putString("version", "1.0.0")
                putStringArrayList(
                    "capabilities",
                    arrayListOf("PROVIDE_VARIABLES", "PROVIDE_COMMANDS"),
                )
            }

            "resolve_variable" -> {
                val key = extras?.getString("var_key") ?: arg.orEmpty()
                val resolved = when (key) {
                    "greeting" -> "Hello from external APK plugin v1"
                    "day_tag" -> "focus-block"
                    else -> null
                } ?: return null
                Bundle().apply {
                    putInt("protocol_version", 1)
                    putString("result_text", resolved)
                }
            }

            "list_commands" -> {
                val cmds = JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("id", "sample.ping")
                            put("title", "Insert Sample Plugin Greeting")
                            put("subtitle", "Returned over ContentProvider v1")
                            put("shortcut", ":extping")
                            put("payload", "ping")
                        },
                    )
                }
                Bundle().apply {
                    putInt("protocol_version", 1)
                    putString("commands_json", cmds.toString())
                }
            }

            "run_command" -> Bundle().apply {
                putInt("protocol_version", 1)
                putBoolean("ok", true)
                putString("result_text", "[Sample External Plugin v1 Executed]")
            }

            else -> null
        }
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, sa: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
}
