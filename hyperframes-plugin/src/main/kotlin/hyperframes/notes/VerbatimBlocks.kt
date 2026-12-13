package hyperframes.notes

/**
 * Blanks the content of AsciiDoc **verbatim** delimited blocks before the
 * line-based speaker-note scan.
 *
 * The note grammar ([video.kernel.notes.SpeakerNoteBlockParser]) and the raw
 * heading scan read the source line by line. A listing that *shows* AsciiDoc —
 * typically a scene explaining the DSL with an `== Heading` and a
 * `[NOTE.speaker]` example — was read as real scenes and notes: every
 * narration after it was attached to the wrong scene, or lost.
 *
 * Delimited blocks whose content is never prose are blanked: listing (`----`),
 * literal (`....`), passthrough (`++++`), comment (`////`) and fenced code
 * (```` ``` ````). A block closes on the same delimiter line it opened with.
 * Delimiters and line count are kept, so positions stay stable; an unclosed
 * block blanks up to the end, as Asciidoctor renders it. Open blocks (`--`) and
 * example blocks are **not** blanked: speaker notes live in them.
 *
 * Pure.
 */
object VerbatimBlocks {
    private val DELIMITER = Regex("""^(-{4,}|\.{4,}|\+{4,}|/{4,}|```.*)$""")

    fun mask(source: String): String {
        if (source.isEmpty()) return source
        var open: String? = null
        return source.lines().joinToString("\n") { line ->
            val trimmed = line.trimEnd()
            val current = open
            when {
                current == null && DELIMITER.matches(trimmed) -> {
                    open = if (trimmed.startsWith("```")) "```" else trimmed
                    line
                }
                current != null && closes(current, trimmed) -> {
                    open = null
                    line
                }
                current != null -> ""
                else -> line
            }
        }
    }

    private fun closes(
        delimiter: String,
        line: String,
    ): Boolean = if (delimiter == "```") line == "```" else line == delimiter
}
