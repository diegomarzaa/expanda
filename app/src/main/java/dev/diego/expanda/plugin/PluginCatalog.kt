package dev.diego.expanda.plugin

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One plugin listed in a user-imported catalog file. The catalog is read from a `.json` file the
 * user picks; Expanda never downloads it, so the list can grow without an app update.
 */
data class PluginCatalogEntry(
    val id: String,
    val name: String,
    val description: String,
    val kind: String,
    val minProtocolVersion: Int,
    val docsUrl: String?,
) {
    /** False when the entry needs a newer plugin protocol than this Expanda build understands. */
    val isCompatible: Boolean get() = minProtocolVersion <= PluginProtocol.PROTOCOL_VERSION
}

object PluginCatalogCodec {
    const val SCHEMA_VERSION = 1
    const val MAX_BYTES = 256 * 1024

    /**
     * Parses a catalog document shaped as `{"schemaVersion":1,"entries":[...]}`.
     * Entries without an id or name are skipped; only https documentation links are kept.
     * Throws [IllegalArgumentException] when the document is not a catalog at all.
     */
    fun parse(json: String): List<PluginCatalogEntry> {
        require(json.length <= MAX_BYTES) { "Catalog file is too large" }
        val root = try {
            JSONObject(json)
        } catch (error: org.json.JSONException) {
            throw IllegalArgumentException("Catalog is not valid JSON", error)
        }
        require(root.optInt("schemaVersion", -1) == SCHEMA_VERSION) { "Unsupported catalog schema" }
        val entries: JSONArray = root.optJSONArray("entries") ?: throw IllegalArgumentException("Missing entries")
        return buildList {
            for (index in 0 until entries.length()) {
                val item = entries.optJSONObject(index) ?: continue
                val id = item.optString("id").trim()
                val name = item.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                add(
                    PluginCatalogEntry(
                        id = id,
                        name = name,
                        description = item.optString("description").trim(),
                        kind = item.optString("kind").trim(),
                        minProtocolVersion = item.optInt("minProtocolVersion", 1),
                        docsUrl = item.optString("docsUrl").trim().takeIf { it.startsWith("https://") },
                    ),
                )
            }
        }
    }
}

/** Keeps the last valid catalog file the user imported. Stores the raw text, already validated. */
class PluginCatalogStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<PluginCatalogEntry> {
        val raw = prefs.getString(KEY_RAW, null) ?: return emptyList()
        return runCatching { PluginCatalogCodec.parse(raw) }.getOrDefault(emptyList())
    }

    fun hasCatalog(): Boolean = prefs.contains(KEY_RAW)

    /** Validates [json] first; throws [IllegalArgumentException] and stores nothing when it is invalid. */
    fun save(json: String) {
        PluginCatalogCodec.parse(json)
        prefs.edit().putString(KEY_RAW, json).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_RAW).apply()
    }

    private companion object {
        const val PREFS_NAME = "expanda_plugin_catalog"
        const val KEY_RAW = "catalog_json"
    }
}
