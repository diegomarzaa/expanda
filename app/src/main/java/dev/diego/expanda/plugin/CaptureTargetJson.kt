package dev.diego.expanda.plugin

import org.json.JSONArray
import org.json.JSONObject

/** Stored form of the quick note destinations, shared by the plugin settings and full backups. */
object CaptureTargetJson {
    fun encode(targets: List<CaptureTargetConfig>): JSONArray = JSONArray().apply {
        targets.forEach { target ->
            put(
                JSONObject()
                    .put("id", target.id)
                    .put("name", target.name)
                    .put("treeUri", target.treeUri.orEmpty())
                    .put("fileNameTemplate", target.fileNameTemplate)
                    .put("format", target.format)
                    .put("placement", target.placement.name)
                    .put("heading", target.heading)
                    .put("trigger", target.trigger),
            )
        }
    }

    fun decode(json: JSONArray): List<CaptureTargetConfig> = List(json.length()) { index ->
        val item = json.getJSONObject(index)
        CaptureTargetConfig(
            id = item.getString("id"),
            name = item.getString("name"),
            treeUri = item.optString("treeUri").takeIf(String::isNotBlank),
            fileNameTemplate = item.optString("fileNameTemplate", "{date}.md"),
            // Before 0.4.2 there was only a switch for the time.
            format = item.optString("format").ifBlank {
                if (item.optBoolean("appendTimestamp", true)) NoteFormat.TIMED_LIST else NoteFormat.LIST
            },
            placement = NotePlacement.entries.firstOrNull { it.name == item.optString("placement") } ?: NotePlacement.END,
            heading = item.optString("heading"),
            trigger = item.optString("trigger"),
        )
    }.distinctBy(CaptureTargetConfig::id)
}
