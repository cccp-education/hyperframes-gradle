package hyperframes.voice

import java.text.Normalizer

/**
 * Normalises text for voice-quality comparison (HF-VOICE-PROVIDER C-1/C-3).
 *
 * Lower-case, fold `œ`/`æ`, strip diacritics, turn apostrophes and hyphens into
 * spaces, drop every non `[a-z0-9 ]` character, then split on whitespace — the
 * form under which an expected narration and an ASR transcription are compared,
 * so accents, case and punctuation never produce a false difference.
 *
 * Deliberate **N2 duplication** of capsule's `capsule.voice.TextNormalizer`
 * (doctrine S-162): the kernel carries the model, each engine carries its QC.
 * Pure — no I/O.
 */
object TextNormalizer {
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NON_ALPHANUMERIC = Regex("[^a-z0-9 ]")
    private val WHITESPACE = Regex("\\s+")

    fun normalize(text: String): List<String> {
        var s =
            text
                .lowercase()
                .replace("œ", "oe")
                .replace("æ", "ae")
        s = Normalizer.normalize(s, Normalizer.Form.NFD)
        s = DIACRITICS.replace(s, "")
        s = s.replace("'", " ").replace("-", " ")
        s = NON_ALPHANUMERIC.replace(s, " ")
        return s.split(WHITESPACE).filter { it.isNotEmpty() }
    }
}
