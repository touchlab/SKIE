package co.touchlab.skie.util

/**
 * Index of all KDoc comments in a single source file.
 *
 * The source is scanned only once, when the index is created. Looking up the KDoc for a declaration then only needs a binary search
 * and does not copy or re-scan the part of the source that precedes the declaration, so the cost of processing a file is linear in its size
 * (plus logarithmic per declaration) instead of quadratic.
 */
internal class SourceKDocIndex(private val source: String) {

    // Non-overlapping KDoc ranges in source order, `kDocEnds` are exclusive.
    private val kDocStarts: IntArray
    private val kDocEnds: IntArray

    // Sorted positions of characters that indicate code between a KDoc and a declaration. Needed only if the file contains any KDoc.
    private val codeCharPositions: IntArray by lazy(LazyThreadSafetyMode.NONE) { findCodeCharPositions() }

    init {
        val starts = mutableListOf<Int>()
        val ends = mutableListOf<Int>()

        var searchFrom = 0
        while (true) {
            val start = source.indexOf(KDOC_OPENER, searchFrom)
            if (start < 0) break

            val closer = source.indexOf(KDOC_CLOSER, start + KDOC_OPENER.length)
            // Without a closer no later opener can be closed either.
            if (closer < 0) break

            val end = closer + KDOC_CLOSER.length
            starts.add(start)
            ends.add(end)
            searchFrom = end
        }

        kDocStarts = starts.toIntArray()
        kDocEnds = ends.toIntArray()
    }

    /**
     * Returns the Swift documentation converted from the closest KDoc that ends before [endOffset] or null if there is no such KDoc
     * or if there is any code between the KDoc and [endOffset].
     */
    fun extractSwiftDocBefore(endOffset: Int): String? {
        if (endOffset <= 0 || endOffset > source.length) return null

        // Index of the last KDoc that ends at or before the endOffset.
        val kDocIndex = upperBound(kDocEnds, endOffset) - 1
        if (kDocIndex < 0) return null

        // Make sure there are no code opening characters between the KDoc and the declaration.
        val firstCodeCharIndex = lowerBound(codeCharPositions, kDocEnds[kDocIndex])
        if (firstCodeCharIndex < codeCharPositions.size && codeCharPositions[firstCodeCharIndex] < endOffset) return null

        return source.substring(kDocStarts[kDocIndex], kDocEnds[kDocIndex])
            .rawKDocToSwiftDocumentation()
            .takeIf { it.isNotBlank() }
    }

    private fun findCodeCharPositions(): IntArray {
        var positions = IntArray(INITIAL_CODE_CHAR_CAPACITY)
        var size = 0

        for (index in source.indices) {
            val char = source[index]
            if (char == '{' || char == '}' || char == ';') {
                if (size == positions.size) {
                    positions = positions.copyOf(size * 2)
                }
                positions[size++] = index
            }
        }

        return positions.copyOf(size)
    }

    private companion object {

        const val KDOC_OPENER = "/**"
        const val KDOC_CLOSER = "*/"
        const val INITIAL_CODE_CHAR_CAPACITY = 256

        /** Index of the first element that is greater or equal to [value]. */
        fun lowerBound(sorted: IntArray, value: Int): Int {
            var low = 0
            var high = sorted.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (sorted[middle] < value) low = middle + 1 else high = middle
            }
            return low
        }

        /** Index of the first element that is greater than [value]. */
        fun upperBound(sorted: IntArray, value: Int): Int = lowerBound(sorted, value + 1)
    }
}

private fun String.rawKDocToSwiftDocumentation(): String {
    // strip *'s
    val inner = removePrefix("/**").removeSuffix("*/")
    val lines = inner.lines().map { line ->
        val stripped = line.trimStart()
        when {
            stripped.startsWith("* ") -> stripped.removePrefix("* ")
            stripped == "*" -> ""
            stripped.startsWith("*") -> stripped.removePrefix("*")
            else -> stripped
        }
    }.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }

    // identify where the content ends and the tags start
    val tagStartIndex = lines.indexOfFirst { it.trimStart().startsWith("@") }
    val mainLines = if (tagStartIndex < 0) lines else lines.subList(0, tagStartIndex)
    val tagLinesList = if (tagStartIndex < 0) emptyList() else lines.subList(tagStartIndex, lines.size)
    val mainContent = mainLines.joinToString("\n").trimEnd()

    // parse out the tags into pairs of "tag":"tagContent"
    val allTagPairs = mutableListOf<Pair<String, String>>()
    var currentTag: String? = null
    val currentTagContent = StringBuilder()
    for (line in tagLinesList) {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("@")) {
            currentTag?.let { allTagPairs.add(it to currentTagContent.toString().trim()) }
            currentTag = trimmed.substringBefore(' ').removePrefix("@")
            currentTagContent.clear()
            val rest = trimmed.substringAfter(' ', "").trimStart()
            currentTagContent.append(rest)
        } else {
            if (currentTagContent.isNotEmpty()) currentTagContent.append(" ")
            currentTagContent.append(line.trim())
        }
    }
    currentTag?.let { allTagPairs.add(it to currentTagContent.toString().trim()) }

    // swiftify tag names/format
    val convertedTags = allTagPairs.mapNotNull { (tag, tagContent) ->
        val tagName = tagContent.substringBefore(' ')
        val tagValue = tagContent.substringAfter(' ', "").trim()
        when (tag.lowercase()) {
            "param", "property" -> "- Parameter $tagName: $tagValue"
            "return", "returns" -> "- Returns: $tagContent"
            "throws", "exception" -> if (tagValue.isNotEmpty()) "- Throws: `$tagName` $tagValue" else "- Throws: $tagContent"
            else -> null
        }
    }

    return buildString {
        append(mainContent)
        if (mainContent.isNotEmpty() && convertedTags.isNotEmpty()) append("\n\n")
        append(convertedTags.joinToString("\n"))
    }.trim()
}
