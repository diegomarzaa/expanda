package dev.diego.expanda.engine

import dev.diego.expanda.data.MatchTrigger
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TriggerActivation
import dev.diego.expanda.data.TriggerKind
import java.util.Locale

data class IndexedMatchResult(
    val match: TextMatch,
    val trigger: MatchTrigger,
    val startIndex: Int,
    val endIndex: Int,
    val triggerEndIndex: Int,
    val typedTrigger: String,
    val hasDelimiter: Boolean,
    val delimiterChar: Char?,
    val captureGroups: List<String?> = emptyList(),
    val namedCaptureGroups: Map<String, String?> = emptyMap(),
)

data class TriggerDiagnosticCandidate(
    val match: TextMatch,
    val trigger: MatchTrigger,
    val matchedText: String,
    val failureReason: String?,
)

/**
 * Reversed Suffix Trie + bounded 128-entry LRU regex index for fast keystroke matching.
 *
 * Literal trigger matching runs in O(L_max) time per keystroke regardless of library size
 * (100 to 10,000+ snippets), while regex triggers scan at most a 128-character trailing slice.
 */
class MatchIndex(
    matches: List<TextMatch>,
) {
    private class LiteralEntry(
        val match: TextMatch,
        val trigger: MatchTrigger,
    )

    private class TrieNode {
        var children: MutableMap<Char, TrieNode>? = null
        var entries: MutableList<LiteralEntry>? = null
    }

    private class RegexEntry(
        val match: TextMatch,
        val trigger: MatchTrigger,
        val sourcePattern: String,
        val normalizedPattern: String,
        val namedGroups: Set<String>,
    )

    private val trieRoot = TrieNode()
    private val regexEntries = mutableListOf<RegexEntry>()
    private val possibleDelimiters = mutableSetOf<Char>()
    private var maxLiteralLength = 0
    val literalTriggerCount: Int
    val regexTriggerCount: Int

    private val compiledRegexCache = object : LinkedHashMap<String, Regex>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>?): Boolean =
            size > MAX_CACHED_REGEXES
    }

    init {
        var literals = 0
        var regexes = 0
        matches.forEach { match ->
            if (!match.enabled || !match.runsOnAndroid) return@forEach
            if (match.options.activation == TriggerActivation.DELIMITER) {
                match.options.delimiters.forEach { possibleDelimiters += it }
            }
            match.triggers.forEach { trigger ->
                if (trigger.pattern.isEmpty()) return@forEach
                when (trigger.kind) {
                    TriggerKind.TEXT -> {
                        val lower = trigger.pattern.lowercase(Locale.ROOT)
                        insertLiteral(lower, LiteralEntry(match, trigger))
                        if (trigger.pattern.length > maxLiteralLength) {
                            maxLiteralLength = trigger.pattern.length
                        }
                        literals++
                    }
                    TriggerKind.REGEX -> {
                        regexEntries += RegexEntry(
                            match = match,
                            trigger = trigger,
                            sourcePattern = trigger.pattern,
                            normalizedPattern = PYTHON_NAMED_GROUP.replace(trigger.pattern) {
                                "(?<${it.groupValues[1]}>"
                            },
                            namedGroups = NAMED_GROUP.findAll(trigger.pattern)
                                .map { it.groupValues[1] }
                                .toSet(),
                        )
                        regexes++
                    }
                }
            }
        }
        literalTriggerCount = literals
        regexTriggerCount = regexes
    }

    private fun insertLiteral(lowerPattern: String, entry: LiteralEntry) {
        var node = trieRoot
        for (i in lowerPattern.length - 1 downTo 0) {
            val ch = lowerPattern[i]
            val children = node.children ?: HashMap<Char, TrieNode>(4).also { node.children = it }
            node = children.getOrPut(ch) { TrieNode() }
        }
        val list = node.entries ?: ArrayList<LiteralEntry>(2).also { node.entries = it }
        list += entry
    }

    fun findMatch(
        text: CharSequence,
        cursor: Int = text.length,
        packageName: String? = null,
        globallyExcludedPackages: Set<String> = emptySet(),
    ): IndexedMatchResult? =
        findAllMatchesAtCursor(text, cursor, packageName, globallyExcludedPackages).singleOrNull()

    fun findAllMatchesAtCursor(
        text: CharSequence,
        cursor: Int = text.length,
        packageName: String? = null,
        globallyExcludedPackages: Set<String> = emptySet(),
    ): List<IndexedMatchResult> {
        if (cursor <= 0 || cursor > text.length) return emptyList()
        if (!packageName.isNullOrEmpty() && packageName in globallyExcludedPackages) return emptyList()

        val candidates = ArrayList<IndexedMatchResult>(4)

        // 1) Immediate literal triggers ending at cursor.
        collectLiteralsEndingAt(
            text = text,
            triggerEnd = cursor,
            fullEnd = cursor,
            delimiterChar = null,
            packageName = packageName,
            globallyExcludedPackages = globallyExcludedPackages,
            activationFilter = TriggerActivation.IMMEDIATE,
            sink = candidates,
        )

        // 2) Delimiter-activated literal triggers ending at cursor - 1 when text[cursor - 1] is a delimiter.
        val lastChar = text[cursor - 1]
        if (cursor >= 2 && lastChar in possibleDelimiters) {
            collectLiteralsEndingAt(
                text = text,
                triggerEnd = cursor - 1,
                fullEnd = cursor,
                delimiterChar = lastChar,
                packageName = packageName,
                globallyExcludedPackages = globallyExcludedPackages,
                activationFilter = TriggerActivation.DELIMITER,
                sink = candidates,
            )
        }

        // 3) Regex triggers scanned on bounded 128-character overlapping trailing window.
        collectRegexMatches(
            text = text,
            cursor = cursor,
            lastChar = lastChar,
            packageName = packageName,
            globallyExcludedPackages = globallyExcludedPackages,
            sink = candidates,
        )

        if (candidates.isEmpty()) return emptyList()
        val bestByMatch = linkedMapOf<TextMatch, IndexedMatchResult>()
        for (candidate in candidates) {
            val prev = bestByMatch[candidate.match]
            if (prev == null || candidate.typedTrigger.length > prev.typedTrigger.length) {
                bestByMatch[candidate.match] = candidate
            }
        }
        val maxLen = bestByMatch.values.maxOf { it.typedTrigger.length }
        val longest = bestByMatch.values.filter { it.typedTrigger.length == maxLen }
        return longest.filter { it.match.hasExactTrigger(it.typedTrigger) }.ifEmpty { longest }
    }

    /**
     * Collects match result + near-misses for the Diagnostic Playground (`TestScreen`)
     * explaining why triggers match or fail without retaining sensitive field text.
     */
    fun diagnose(
        text: CharSequence,
        cursor: Int = text.length,
        packageName: String? = null,
        globallyExcludedPackages: Set<String> = emptySet(),
        allMatches: List<TextMatch> = emptyList(),
    ): List<TriggerDiagnosticCandidate> {
        if (cursor <= 0 || cursor > text.length) return emptyList()
        val sliceStart = (cursor - MAX_DIAGNOSTIC_SCAN).coerceAtLeast(0)
        val tail = text.subSequence(sliceStart, cursor).toString()
        val results = mutableListOf<TriggerDiagnosticCandidate>()

        val winners = findAllMatchesAtCursor(text, cursor, packageName, globallyExcludedPackages)
        val winnerIds = winners.map { it.match.id }.toSet()
        winners.forEach { winner ->
            results += TriggerDiagnosticCandidate(
                match = winner.match,
                trigger = winner.trigger,
                matchedText = winner.typedTrigger,
                failureReason = null,
            )
        }

        allMatches.forEach { match ->
            if (match.id != 0L && match.id in winnerIds) return@forEach
            match.triggers.forEach { trigger ->
                if (trigger.pattern.isEmpty()) return@forEach
                val failure = diagnoseSingleTrigger(
                    match = match,
                    trigger = trigger,
                    tail = tail,
                    packageName = packageName,
                    globallyExcludedPackages = globallyExcludedPackages,
                )
                if (failure != null) {
                    results += failure
                }
            }
        }
        return results
    }

    private fun diagnoseSingleTrigger(
        match: TextMatch,
        trigger: MatchTrigger,
        tail: String,
        packageName: String?,
        globallyExcludedPackages: Set<String>,
    ): TriggerDiagnosticCandidate? {
        if (trigger.kind != TriggerKind.TEXT) return null
        val lowerTail = tail.lowercase(Locale.ROOT)
        val lowerPat = trigger.pattern.lowercase(Locale.ROOT)
        val delimiterMode = match.options.activation == TriggerActivation.DELIMITER
        val matchesImmediate = lowerTail.endsWith(lowerPat)
        val hasTrailingDelimiter = delimiterMode &&
            tail.length > trigger.pattern.length &&
            tail.substring(0, tail.length - 1).lowercase(Locale.ROOT).endsWith(lowerPat)
        if (!matchesImmediate && !hasTrailingDelimiter) return null

        val endOffset = if (hasTrailingDelimiter) tail.length - 1 else tail.length
        val startOffset = endOffset - trigger.pattern.length
        val typed = tail.substring(startOffset, endOffset)
        val effectivePkg = packageName?.takeIf { it.isNotEmpty() }
        val reason = when {
            !match.enabled -> "Snippet is disabled"
            !match.runsOnAndroid -> "Desktop-only match (unsupported Espanso option on Android)"
            effectivePkg != null && effectivePkg in globallyExcludedPackages ->
                "App '$effectivePkg' is globally paused or excluded"
            !match.appliesToPackage(effectivePkg) ->
                "App scope restricts '$effectivePkg'"
            delimiterMode && matchesImmediate ->
                "Waiting for a delimiter character"
            delimiterMode && hasTrailingDelimiter && tail.last() !in match.options.delimiters ->
                "'${tail.last()}' is not an allowed delimiter for this snippet"
            match.options.caseSensitive && typed != trigger.pattern ->
                "Case-sensitive trigger expected '${trigger.pattern}', typed '$typed'"
            !hasWordBoundaries(tail, startOffset, endOffset, match) ->
                "Word boundary requirement failed around '$typed'"
            else -> null
        }
        return TriggerDiagnosticCandidate(
            match = match,
            trigger = trigger,
            matchedText = typed,
            failureReason = reason ?: "Outranked by a longer matching trigger or duplicate ambiguity",
        )
    }

    private fun collectLiteralsEndingAt(
        text: CharSequence,
        triggerEnd: Int,
        fullEnd: Int,
        delimiterChar: Char?,
        packageName: String?,
        globallyExcludedPackages: Set<String>,
        activationFilter: TriggerActivation,
        sink: MutableList<IndexedMatchResult>,
    ) {
        var node: TrieNode? = trieRoot
        var index = triggerEnd - 1
        while (index >= 0 && node != null) {
            val ch = text[index].lowercaseChar()
            node = node.children?.get(ch) ?: break
            val entries = node.entries
            if (entries != null) {
                for (entry in entries) {
                    val match = entry.match
                    if (match.options.activation != activationFilter) continue
                    if (delimiterChar != null && delimiterChar !in match.options.delimiters) continue
                    val pkg = packageName?.takeIf { it.isNotEmpty() }
                    if (pkg != null && pkg in globallyExcludedPackages) continue
                    if (!match.appliesToPackage(pkg)) continue
                    val start = index
                    if (!hasWordBoundaries(text, start, triggerEnd, match)) continue
                    if (match.options.caseSensitive && !regionMatchesExact(text, start, entry.trigger.pattern)) {
                        continue
                    }
                    sink += IndexedMatchResult(
                        match = match,
                        trigger = entry.trigger,
                        startIndex = start,
                        endIndex = fullEnd,
                        triggerEndIndex = triggerEnd,
                        typedTrigger = text.subSequence(start, triggerEnd).toString(),
                        hasDelimiter = delimiterChar != null,
                        delimiterChar = delimiterChar,
                    )
                }
            }
            index--
        }
    }

    private fun collectRegexMatches(
        text: CharSequence,
        cursor: Int,
        lastChar: Char,
        packageName: String?,
        globallyExcludedPackages: Set<String>,
        sink: MutableList<IndexedMatchResult>,
    ) {
        if (regexEntries.isEmpty()) return
        val windowStart = (cursor - REGEX_SCAN_WINDOW).coerceAtLeast(0)
        val immediateSlice = text.subSequence(windowStart, cursor).toString()
        val delimitedSlice = if (cursor >= 2 && lastChar in possibleDelimiters) {
            text.subSequence(windowStart, cursor - 1).toString()
        } else {
            null
        }
        val pkg = packageName?.takeIf { it.isNotEmpty() }
        if (pkg != null && pkg in globallyExcludedPackages) return

        for (entry in regexEntries) {
            val match = entry.match
            if (!match.appliesToPackage(pkg)) continue
            val delimiterMode = match.options.activation == TriggerActivation.DELIMITER
            if (delimiterMode && (delimitedSlice == null || lastChar !in match.options.delimiters)) {
                continue
            }
            val slice = if (delimiterMode) delimitedSlice!! else immediateSlice
            val regex = compiledRegex(entry.normalizedPattern, match.options.caseSensitive) ?: continue
            val suffix = regex.findAll(slice)
                .filter { it.value.isNotEmpty() && it.range.last + 1 == slice.length }
                .maxByOrNull { it.range.first }
                ?: continue
            val globalStart = windowStart + suffix.range.first
            val triggerEnd = if (delimiterMode) cursor - 1 else cursor
            if (!hasWordBoundaries(text, globalStart, triggerEnd, match)) continue
            sink += IndexedMatchResult(
                match = match,
                trigger = entry.trigger,
                startIndex = globalStart,
                endIndex = cursor,
                triggerEndIndex = triggerEnd,
                typedTrigger = suffix.value,
                hasDelimiter = delimiterMode,
                delimiterChar = if (delimiterMode) lastChar else null,
                captureGroups = suffix.groups.drop(1).map { it?.value },
                namedCaptureGroups = entry.namedGroups.associateWith { name ->
                    suffix.groups[name]?.value
                },
            )
        }
    }

    private fun compiledRegex(normalizedPattern: String, caseSensitive: Boolean): Regex? {
        val key = "${if (caseSensitive) "1" else "0"}:$normalizedPattern"
        synchronized(compiledRegexCache) {
            compiledRegexCache[key]?.let { return it }
        }
        val compiled = runCatching {
            Regex(
                normalizedPattern,
                if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE),
            )
        }.getOrNull() ?: return null
        synchronized(compiledRegexCache) {
            compiledRegexCache[key] = compiled
        }
        return compiled
    }

    private fun regionMatchesExact(text: CharSequence, start: Int, pattern: String): Boolean {
        if (start < 0 || start + pattern.length > text.length) return false
        for (i in pattern.indices) {
            if (text[start + i] != pattern[i]) return false
        }
        return true
    }

    private fun hasWordBoundaries(
        text: CharSequence,
        start: Int,
        candidateEnd: Int,
        match: TextMatch,
    ): Boolean {
        val leftOk = !match.options.leftWord || start == 0 || !isWordCodePoint(Character.codePointBefore(text, start))
        val rightOk = !match.options.rightWord || candidateEnd == text.length || !isWordCodePoint(Character.codePointAt(text, candidateEnd))
        return leftOk && rightOk
    }

    private fun isWordCodePoint(codePoint: Int): Boolean =
        codePoint == '_'.code ||
            Character.isLetterOrDigit(codePoint) ||
            Character.getType(codePoint).let { type ->
                type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.CONNECTOR_PUNCTUATION.toInt()
            } ||
            codePoint == 0x200C ||
            codePoint == 0x200D

    companion object {
        const val MAX_CACHED_REGEXES = 128
        const val REGEX_SCAN_WINDOW = 128
        const val MAX_DIAGNOSTIC_SCAN = 128
        private val PYTHON_NAMED_GROUP = Regex("""\(\?P<([A-Za-z][A-Za-z0-9_]*)>""")
        private val NAMED_GROUP = Regex("""\(\?(?:P<|<)([A-Za-z][A-Za-z0-9_]*)>""")
    }
}
