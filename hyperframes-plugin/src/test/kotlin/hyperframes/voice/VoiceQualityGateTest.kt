package hyperframes.voice

import video.kernel.voice.FidelityScorer
import video.kernel.voice.SnrEstimator
import video.kernel.voice.VoiceQualityGate
import video.kernel.voice.VoiceQualityThresholds
import video.kernel.voice.VoiceQualityVerdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HF-VOICE-PROVIDER C-3 — pure quality gate over WER + SNR.
 */
class VoiceQualityGateTest {
    @Test
    fun `identical text scores a zero word error rate`() {
        val score = FidelityScorer.score("Bonjour le monde", "bonjour le monde")
        assertEquals(0.0, score.wordErrorRate)
    }

    @Test
    fun `a wrong transcription scores a positive word error rate`() {
        val score = FidelityScorer.score("Bonjour le monde", "bonjour tout")
        assertTrue(score.wordErrorRate > 0.0)
    }

    @Test
    fun `passes when every available measurement is within threshold`() {
        val score = FidelityScorer.score("Bonjour", "bonjour")
        val verdict = VoiceQualityGate.evaluate(score = score, snrDb = 30.0)
        assertEquals(VoiceQualityVerdict.Pass, verdict)
    }

    @Test
    fun `fails when the word error rate exceeds the threshold`() {
        val score = FidelityScorer.score("un deux trois quatre", "un")
        val verdict = VoiceQualityGate.evaluate(score = score, snrDb = 30.0, thresholds = VoiceQualityThresholds(maxWordErrorRate = 0.1))
        when (verdict) {
            is VoiceQualityVerdict.Fail -> assertTrue(verdict.reasons.any { it.contains("word-error-rate") })
            else -> error("expected Fail, got $verdict")
        }
    }

    @Test
    fun `fails when the snr is below the threshold`() {
        val verdict = VoiceQualityGate.evaluate(score = null, snrDb = 5.0)
        when (verdict) {
            is VoiceQualityVerdict.Fail -> assertTrue(verdict.reasons.any { it.contains("snr-db") })
            else -> error("expected Fail, got $verdict")
        }
    }

    @Test
    fun `degrades when no measurement is available`() {
        assertTrue(VoiceQualityGate.evaluate(score = null, snrDb = null) is VoiceQualityVerdict.Degraded)
    }

    @Test
    fun `the snr estimator returns zero for an empty envelope`() {
        assertEquals(0.0, SnrEstimator.estimate(DoubleArray(0)))
    }

    @Test
    fun `the snr estimator grows with a louder voice over a quiet floor`() {
        val quiet = SnrEstimator.estimate(DoubleArray(50) { 0.01 + it * 0.0001 })
        val loud = SnrEstimator.estimate(DoubleArray(50) { 0.01 + it * 0.01 })
        assertTrue(loud > quiet, "louder voice must yield a higher SNR (loud=$loud, quiet=$quiet)")
    }
}
