package hyperframes.post

import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Keeps a synthesized take only while it still matches what it was made from.
 *
 * Before, `generateHyperframesNarration` reused any existing non-empty
 * `narration-<n>.wav` ("economy of ink"): after the author corrected a sentence,
 * or switched voice/provider, the build silently kept the **old** audio — the
 * video then said the uncorrected text.
 *
 * Each take now gets a sidecar `narration-<n>.wav.key` holding a SHA-256 of the
 * narration text and the engine signature (provider, voice, model — never a
 * secret). A take is reused only when the sidecar matches; otherwise it is
 * deleted and synthesized again, so a failed re-synthesis can never leave the
 * stale take in place either.
 *
 * A take **without** a sidecar was not produced by this cache: it is a
 * hand-made recording dropped in by the author (or a take from an older plugin
 * version). It is kept as-is, never overwritten — delete it to re-synthesize.
 * Set `force = true` for a one-shot migration that regenerates those takes too.
 */
public object NarrationTakeCache {
    private val TAKE_NAME = Regex("""narration-(\d+)\.wav""")

    /**
     * Synthesizes `narration-<n>.wav` for each of [narrations] into [outDir],
     * reusing a take only when it is fresh (same text, same voice) or hand-made,
     * and removing generated takes left over from a longer previous document
     * (they would otherwise be muxed after the last scene). Hand-made takes are
     * never deleted.
     *
     * @param force regenerate every take, including hand-made/sidecar-less
     *   takes (one-shot migration after an upgrade); a failed synthesis still
     *   leaves no take behind.
     * @return the number of takes available, and how many of them were reused.
     */
    public fun synthesizeAll(
        narrations: List<String>,
        outDir: File,
        engineSignature: String,
        tts: video.kernel.TextToSpeech,
        force: Boolean = false,
    ): Pair<Int, Int> {
        var produced = 0
        var reused = 0
        narrations.forEachIndexed { index, text ->
            val take = File(outDir, "narration-${index + 1}.wav")
            val key = keyFor(engineSignature, text)
            if (!force && (isFresh(take, key) || isHandMade(take))) {
                produced++
                reused++
            } else {
                // Text or voice changed: never keep the old take, even if the
                // new synthesis fails.
                invalidate(take)
                val synthesized = AtomicAudioFile.publish(take) { part -> tts.synthesize(text, part) }
                if (synthesized && record(take, key)) {
                    produced++
                } else {
                    // A partial take without a sidecar would be mistaken for a
                    // hand-made recording on the next run: remove it.
                    invalidate(take)
                }
            }
        }
        outDir
            .listFiles { f -> TAKE_NAME.matches(f.name) }
            ?.filter { TAKE_NAME.matchEntire(it.name)!!.groupValues[1].toInt() > narrations.size && !isHandMade(it) }
            ?.forEach { invalidate(it) }
        return produced to reused
    }

    /** The cache key of [text] spoken by the engine described by [engineSignature]. */
    public fun keyFor(
        engineSignature: String,
        text: String,
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(engineSignature.toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(text.toByteArray(Charsets.UTF_8))
        return digest.digest().joinToString("") { String.format(Locale.ROOT, "%02x", it) }
    }

    /** The sidecar file of [take]. */
    public fun sidecarOf(take: File): File = File(take.parentFile ?: File("."), take.name + ".key")

    /** `true` when [take] exists, is non-empty and was produced for [key]. */
    public fun isFresh(
        take: File,
        key: String,
    ): Boolean {
        if (!take.isFile || take.length() == 0L) return false
        val sidecar = sidecarOf(take)
        return sidecar.isFile && runCatching { sidecar.readText().trim() }.getOrNull() == key
    }

    /** `true` when [take] exists without a sidecar: a hand-made take, kept untouched. */
    public fun isHandMade(take: File): Boolean = take.isFile && take.length() > 0L && !sidecarOf(take).exists()

    /** Removes a stale [take] and its sidecar before it is synthesized again. */
    public fun invalidate(take: File) {
        take.delete()
        sidecarOf(take).delete()
    }

    /** Records that [take] was produced for [key]; `false` when it cannot be persisted. Never throws. */
    public fun record(
        take: File,
        key: String,
    ): Boolean =
        AtomicAudioFile.publish(sidecarOf(take)) { part ->
            part.writeText(key + "\n", Charsets.UTF_8)
            true
        }
}
