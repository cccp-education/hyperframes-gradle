package hyperframes.voice

/**
 * Fidelity of one synthesised take against its expected text
 * (HF-VOICE-PROVIDER C-1/C-3).
 *
 * @param wordErrorRate        edit distance / reference word count (>= 0).
 * @param distance             word-level edit distance.
 * @param referenceWordCount   number of words in the expected (normalised) text.
 * @param hypothesisWordCount  number of words in the (normalised) transcription.
 */
data class VoiceScore(
    val wordErrorRate: Double,
    val distance: Int,
    val referenceWordCount: Int,
    val hypothesisWordCount: Int,
) {
    /** Extra transcribed words (a hallucination signal) — may be negative. */
    val surplus: Int get() = hypothesisWordCount - referenceWordCount
}

/**
 * Scores a take's fidelity from the expected text and an ASR transcription
 * (HF-VOICE-PROVIDER C-1/C-3).
 *
 * Both sides are normalised ([TextNormalizer]) and aligned word by word
 * ([WordAligner]); the `wordErrorRate` is the distance divided by the reference
 * word count. Deliberate N2 duplication of capsule's `capsule.voice.FidelityScorer`
 * (S-162). Pure — no I/O, no ASR: the transcription is given as a string.
 */
object FidelityScorer {
    fun score(
        expected: String,
        transcribed: String,
    ): VoiceScore =
        score(
            TextNormalizer.normalize(expected),
            TextNormalizer.normalize(transcribed),
        )

    fun score(
        referenceWords: List<String>,
        hypothesisWords: List<String>,
    ): VoiceScore {
        val alignment = WordAligner.align(referenceWords, hypothesisWords)
        val referenceCount = referenceWords.size
        val wordErrorRate = alignment.distance.toDouble() / maxOf(1, referenceCount)
        return VoiceScore(
            wordErrorRate = wordErrorRate,
            distance = alignment.distance,
            referenceWordCount = referenceCount,
            hypothesisWordCount = hypothesisWords.size,
        )
    }
}
