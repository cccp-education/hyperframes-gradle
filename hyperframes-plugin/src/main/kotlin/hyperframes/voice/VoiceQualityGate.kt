package hyperframes.voice

/**
 * Verdict of the narration quality gate (HF-VOICE-PROVIDER C-3).
 *
 * - [Pass] — every available measurement is within its threshold.
 * - [Fail] — at least one measurement is outside its threshold (`reasons`).
 * - [Degraded] — nothing could be measured (no ASR, no audio envelope); the
 *   take is never silently reported as clean.
 */
sealed interface VoiceQualityVerdict {
    data object Pass : VoiceQualityVerdict

    data class Fail(
        val reasons: List<String>,
    ) : VoiceQualityVerdict

    data class Degraded(
        val reason: String,
    ) : VoiceQualityVerdict
}

/** Thresholds of the quality gate (defaults = the `prepa` reference tuning). */
data class VoiceQualityThresholds(
    val maxWordErrorRate: Double = 0.15,
    val minSnrDb: Double = 20.0,
)

/**
 * Pure quality gate over a take's word error rate and SNR (HF-VOICE-PROVIDER
 * C-3). Both measurements are optional: a missing ASR transcription or audio
 * envelope never fabricates a "clean" verdict — the gate degrades declaratively.
 */
object VoiceQualityGate {
    fun evaluate(
        score: VoiceScore?,
        snrDb: Double?,
        thresholds: VoiceQualityThresholds = VoiceQualityThresholds(),
    ): VoiceQualityVerdict {
        if (score == null && snrDb == null) {
            return VoiceQualityVerdict.Degraded("no measurement (ASR and audio envelope unavailable)")
        }
        val reasons = mutableListOf<String>()
        score?.let {
            if (it.wordErrorRate > thresholds.maxWordErrorRate) {
                reasons += "word-error-rate=${it.wordErrorRate} > ${thresholds.maxWordErrorRate}"
            }
        }
        snrDb?.let {
            if (it < thresholds.minSnrDb) {
                reasons += "snr-db=$it < ${thresholds.minSnrDb}"
            }
        }
        return if (reasons.isEmpty()) VoiceQualityVerdict.Pass else VoiceQualityVerdict.Fail(reasons)
    }
}
