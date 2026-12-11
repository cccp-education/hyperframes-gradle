package hyperframes.reader

/**
 * HF-AK (robustness) — constructs that the published `asciidoc-kmp 0.1.5`
 * cannot preprocess.
 *
 * The adapter resolves a plain `include::path[]` by parse/splice, but the
 * line-based preprocessor (`leveloffset`, tag selection, conditionals) is not
 * in the released artifact. Reading such a deck with KMP would silently yield a
 * different scene/notes view than the AsciidoctorJ renderer, so the reader falls
 * back to `asciidoctorj` before it can drift.
 */
internal object KmpPreprocessorGuard {
    private val INCLUDE_WITH_ATTRIBUTES =
        Regex(
            """include::[^\[\n]+\[[^\]]*(?:leveloffset|tags?|lines)\s*=""",
            RegexOption.IGNORE_CASE,
        )

    private val CONDITIONAL =
        Regex("""(?m)^\s*(?:ifdef|ifndef|ifeval|endif)::""", RegexOption.IGNORE_CASE)

    /** Human-readable reasons why KMP cannot read [source] faithfully. */
    fun unsupportedConstructs(source: String): List<String> {
        val reasons = mutableListOf<String>()
        if (INCLUDE_WITH_ATTRIBUTES.containsMatchIn(source)) {
            reasons += "include:: with leveloffset/tags/lines"
        }
        if (CONDITIONAL.containsMatchIn(source)) {
            reasons += "conditional directives (ifdef/ifndef/ifeval/endif)"
        }
        return reasons
    }
}
