package hyperframes.reader

/**
 * Title canonicalisation across engines.
 *
 * AsciidoctorJ applies the `quotes` substitution to section titles (a straight
 * `'` becomes `&#8217;`, `--` becomes `&#8212;`, …); `asciidoc-kmp` keeps the
 * source characters. The neutral model therefore carries engine-specific inline
 * text — a documented contract limitation. HyperFrames compares titles with the
 * **raw source scan** (speaker-note mapping, real-deck parity), so it
 * canonicalises the model title back to the source-like plain text.
 *
 * Idempotent on already-plain text (the KMP side is unchanged).
 */
internal object PlainTitles {
    private val ENTITIES =
        mapOf(
            "&#8217;" to "'",
            "&#8216;" to "'",
            "&#8220;" to "\"",
            "&#8221;" to "\"",
            "&#8212;" to "--",
            "&#8211;" to "-",
            "&#8230;" to "...",
            "&amp;" to "&",
            "&lt;" to "<",
            "&gt;" to ">",
            "&quot;" to "\"",
            "&apos;" to "'",
        )

    private val NUMERIC = Regex("""&#(x?[0-9a-fA-F]+);""")

    fun normalize(title: String): String {
        var result = title
        ENTITIES.forEach { (entity, replacement) -> result = result.replace(entity, replacement) }
        result =
            NUMERIC.replace(result) { match ->
                val token = match.groupValues[1]
                val code =
                    if (token.startsWith("x", ignoreCase = true)) {
                        token.drop(1).toIntOrNull(16)
                    } else {
                        token.toIntOrNull()
                    }
                code?.let { String(Character.toChars(it)) } ?: match.value
            }
        return result.trim()
    }
}
