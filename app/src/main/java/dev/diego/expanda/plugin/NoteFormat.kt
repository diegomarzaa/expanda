package dev.diego.expanda.plugin

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

/**
 * Text side of quick notes: turns what the user wrote into Markdown and puts it in a file's text.
 * Formats and file names accept `{date}`, `{time}`, `{year}`, `{month}`, `{day}`, `{week}` and custom
 * patterns such as `{date:dd-MM-yyyy}`. Formats also take `{text}`, the note itself.
 */
object NoteFormat {
    const val TIMED_LIST = "- {time} {text}"
    const val LIST = "- {text}"
    const val TASK = "- [ ] {text}"
    const val PARAGRAPH = "{text}"

    private val TOKEN = Regex("""\{(text|date|time|year|month|day|week)(?::([^{}]+))?\}""")
    private val MARKER = Regex("""^[-*+] (?:\[[ xX]] )?""")
    private val HEADING = Regex("""^#{1,6}\s""")

    fun hasText(format: String): Boolean = "{text}" in format

    /** False when a custom date pattern such as `{date:??}` cannot be used. */
    fun isValid(template: String): Boolean = TOKEN.findAll(template).all { match ->
        runCatching { value(match, "", LocalDateTime.of(2026, 1, 2, 3, 4)) }.isSuccess
    }

    fun render(format: String, note: String, now: LocalDateTime): String {
        val text = note.trim()
        var template = format.ifBlank { TIMED_LIST }
        if (!hasText(template)) template = "$template {text}"
        val formatMarker = MARKER.find(template)?.value ?: return fill(template, text, now)

        // A pasted list becomes one note per item instead of a list inside the first one.
        val lines = text.lines().filter(String::isNotBlank)
        if (lines.size > 1 && lines.all(MARKER::containsMatchIn)) {
            return lines.joinToString("\n") { render(format, it, now) }
        }
        // "- " plus "- [ ] buy bread" must stay a single task.
        val textMarker = MARKER.find(text)?.value.orEmpty()
        val marker = if ('[' in textMarker) textMarker else formatMarker
        var body = text.removePrefix(textMarker)
        if ("{time}" in template) body = body.removePrefix("${now.format(TIME)} ")
        val indented = body.lines().mapIndexed { index, line ->
            if (index == 0 || line.isBlank()) line else "  $line"
        }.joinToString("\n")
        return marker + fill(template.removePrefix(formatMarker), indented, now)
    }

    /** Relative path for [template], without anything that could leave the folder. */
    fun filePath(template: String, now: LocalDateTime): String {
        val parts = fill(template, "", now).replace('\\', '/').split('/')
            .map { it.replace(Regex("[<>:\"|?*\\x00-\\x1F]"), "-").trim().trimEnd('.') }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .ifEmpty { listOf("Notes") }
        val name = parts.last()
        val file = if (name.endsWith(".md", true) || name.endsWith(".txt", true)) name else "$name.md"
        return (parts.dropLast(1) + file).joinToString("/")
    }

    /** [existing] with [note] added. Everything already in the file is kept exactly as it was. */
    fun insert(existing: String, note: String, placement: NotePlacement, heading: String): String {
        val newline = if ("\r\n" in existing) "\r\n" else "\n"
        val block = note.replace("\r\n", "\n").replace("\n", newline)
        // Paragraphs need a blank line around them; list items follow each other.
        val loose = !MARKER.containsMatchIn(note)
        return when (placement) {
            NotePlacement.END -> insertAt(existing, existing.length, block, newline, loose)
            NotePlacement.START -> insertAt(existing, contentStart(existing), block, newline, loose)
            NotePlacement.HEADING -> {
                val title = headingLine(heading) ?: return insertAt(existing, existing.length, block, newline, loose)
                val position = sectionEnd(existing, title)
                if (position != null) {
                    insertAt(existing, position, block, newline, loose)
                } else {
                    insertAt(existing, existing.length, title + newline + newline + block, newline, loose = true)
                }
            }
        }
    }

    /** [content] without the last copy of [note], or null when the note is not there any more. */
    fun remove(content: String, note: String): String? {
        val newline = if ("\r\n" in content) "\r\n" else "\n"
        val block = note.replace("\r\n", "\n").replace("\n", newline)
        var start = content.lastIndexOf(block)
        while (start >= 0) {
            val end = start + block.length
            val wholeLines = (start == 0 || content[start - 1] == '\n' || content[start - 1] == '\uFEFF') &&
                (end == content.length || content.startsWith(newline, end))
            if (wholeLines) {
                val after = if (content.startsWith(newline, end)) end + newline.length else end
                return content.removeRange(start, after)
            }
            if (start == 0) break
            start = content.lastIndexOf(block, start - 1)
        }
        return null
    }

    /** Browsers share a link with its page title apart; together they make a Markdown link. */
    fun fromShare(text: String, title: String?): String {
        val body = text.trim()
        val name = title?.trim()?.replace('[', '(')?.replace(']', ')')?.replace(Regex("\\s+"), " ").orEmpty()
        val isLink = Regex("""https?://\S+""").matches(body)
        return if (isLink && name.isNotEmpty() && name != body) "[$name]($body)" else body
    }

    private fun fill(template: String, text: String, now: LocalDateTime): String =
        TOKEN.replace(template) { match -> runCatching { value(match, text, now) }.getOrDefault(match.value) }

    private fun value(match: MatchResult, text: String, now: LocalDateTime): String {
        val pattern = match.groupValues[2]
        if (pattern.isNotEmpty()) {
            require(match.groupValues[1] in setOf("date", "time")) { "Only dates and times take a pattern" }
            return now.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        }
        return when (match.groupValues[1]) {
            "text" -> text
            "date" -> now.format(DateTimeFormatter.ISO_LOCAL_DATE)
            "time" -> now.format(TIME)
            "year" -> now.year.toString()
            "month" -> two(now.monthValue)
            "day" -> two(now.dayOfMonth)
            else -> two(now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
        }
    }

    private fun two(value: Int) = value.toString().padStart(2, '0')

    private fun headingLine(heading: String): String? = heading.trim().takeIf(String::isNotEmpty)
        ?.let { if (HEADING.containsMatchIn(it)) it else "## ${it.trimStart('#').trim()}" }

    private fun insertAt(existing: String, position: Int, block: String, newline: String, loose: Boolean): String {
        val before = existing.substring(0, position)
        val after = existing.substring(position)
        val body = before.removePrefix("\uFEFF")
        val gapBefore = buildString {
            if (body.isNotEmpty() && !body.endsWith("\n")) append(newline)
            if (loose && body.isNotBlank() && !body.endsWith("\n$newline")) append(newline)
        }
        val next = after.lineSequence().firstOrNull().orEmpty()
        val gapAfter = if (next.isNotBlank() && (loose || HEADING.containsMatchIn(next))) newline else ""
        return before + gapBefore + block + newline + gapAfter + after
    }

    /** Offset after the YAML front matter, if the file has one. */
    private fun contentStart(content: String): Int {
        val bom = if (content.startsWith('\uFEFF')) 1 else 0
        val lines = lines(content).toList()
        val first = lines.firstOrNull() ?: return bom
        if (first.text.removePrefix("\uFEFF").trimEnd() != "---") return bom
        return lines.drop(1).firstOrNull { it.text.trimEnd() == "---" }?.end ?: bom
    }

    /** Offset after the last line with text under [heading], or null when the heading is missing. */
    private fun sectionEnd(content: String, heading: String): Int? {
        val level = heading.takeWhile { it == '#' }.length
        var end: Int? = null
        var fenced = false
        for (line in lines(content)) {
            val text = line.text.trim()
            if (text.startsWith("```") || text.startsWith("~~~")) fenced = !fenced
            if (end == null) {
                if (!fenced && text == heading) end = line.end
                continue
            }
            if (!fenced && HEADING.containsMatchIn(text) && text.takeWhile { it == '#' }.length <= level) break
            if (text.isNotEmpty()) end = line.end
        }
        return end
    }

    private class Line(val text: String, val end: Int)

    private fun lines(content: String): Sequence<Line> = sequence {
        var start = 0
        while (start < content.length) {
            val next = content.indexOf('\n', start).let { if (it < 0) content.length else it + 1 }
            yield(Line(content.substring(start, next).trimEnd('\r', '\n'), next))
            start = next
        }
    }

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}
