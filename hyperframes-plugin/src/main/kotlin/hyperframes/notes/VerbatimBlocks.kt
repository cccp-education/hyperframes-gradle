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
 * (```` ``` ````). As Asciidoctor does, a delimited block closes on a line of at
 * least four of its delimiter character (the opener may be longer), while a
 * fenced code block is normalized to three backticks and closes on exactly that
 * fence. Delimiters and line count are kept, so positions stay stable; an
 * unclosed block blanks up to the end, as Asciidoctor renders it. Open blocks
 * (`--`) and example blocks are **not** blanked: speaker notes live in them.
 *
 * Pure.
 */
public object VerbatimBlocks {
    private val DELIMITER = Regex("""^(-{4,}|\.{4,}|\+{4,}|/{4,}|```.*)$""")

    public fun mask(source: String): String {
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
    ): Boolean =
        when (delimiter) {
            "```" -> line == "```"
            else -> line.length >= MIN_DELIMITER && line.all { it == delimiter[0] }
        }

    private const val MIN_DELIMITER = 4
}
