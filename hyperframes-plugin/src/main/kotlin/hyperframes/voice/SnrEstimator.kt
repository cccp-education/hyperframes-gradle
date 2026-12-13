package hyperframes.voice

/**
 * Estimates the background-noise headroom (SNR) of a take (HF-VOICE-PROVIDER
 * C-1/C-3).
 *
 * The noise floor is the quietest frame's RMS, the voice level is the RMS of
 * every frame at or above the 60th percentile, and the estimate is
 * `20·log10(voice / floor)` in dB. Deliberate N2 duplication of capsule's
 * `capsule.voice.SnrEstimator` (S-162). Pure — no I/O: the caller extracts the
 * per-frame RMS (the ASR/envelope adapter does the I/O).
 */
object SnrEstimator {
    private const val FLOOR = 1e-9

    /** @return the estimated SNR in dB, or 0.0 when [frameRms] is empty. */
    fun estimate(frameRms: DoubleArray): Double {
        if (frameRms.isEmpty()) return 0.0

        val noiseFloor = frameRms.min()
        val sorted = frameRms.sortedArray()
        val percentileIndex = ((sorted.size - 1) * VOICE_PERCENTILE).toInt().coerceIn(0, sorted.size - 1)
        val threshold = sorted[percentileIndex]

        var sumSquares = 0.0
        var count = 0
        for (rms in frameRms) {
            if (rms >= threshold) {
                sumSquares += rms * rms
                count++
            }
        }
        if (count == 0) return 0.0
        val voice = kotlin.math.sqrt(sumSquares / count)
        return 20.0 * kotlin.math.log10(voice / maxOf(noiseFloor, FLOOR))
    }

    /** Frames at or above this quantile form the "voice" level. */
    const val VOICE_PERCENTILE: Double = 0.6
}
