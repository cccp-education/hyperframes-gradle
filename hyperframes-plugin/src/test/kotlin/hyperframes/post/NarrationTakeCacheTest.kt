package hyperframes.post

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

/** [NarrationTakeCache] and [AtomicAudioFile]: a take is reused only for the same text and voice. */
class NarrationTakeCacheTest {
    @TempDir
    lateinit var tmp: Path

    @Test
    fun `a take is fresh only for the text and the voice it was made from`() {
        val take = tmp.resolve("narration-1.wav").toFile().apply { writeText("audio") }
        val key = NarrationTakeCache.keyFor("fish|voice-a|speech-1.6", "Bonjour")
        NarrationTakeCache.record(take, key)

        assertThat(NarrationTakeCache.isFresh(take, key)).isTrue()
        assertThat(NarrationTakeCache.isFresh(take, NarrationTakeCache.keyFor("fish|voice-a|speech-1.6", "Bonjour !"))).isFalse()
        assertThat(NarrationTakeCache.isFresh(take, NarrationTakeCache.keyFor("fish|voice-b|speech-1.6", "Bonjour"))).isFalse()
    }

    @Test
    fun `a take without sidecar is hand-made (kept), a generated or empty one is not`() {
        val key = NarrationTakeCache.keyFor("espeak||", "x")
        val handMade = tmp.resolve("narration-1.wav").toFile().apply { writeText("audio") }
        val empty = tmp.resolve("narration-2.wav").toFile().apply { writeText("") }
        val generated = tmp.resolve("narration-3.wav").toFile().apply { writeText("audio") }
        NarrationTakeCache.record(empty, key)
        NarrationTakeCache.record(generated, key)

        assertThat(NarrationTakeCache.isHandMade(handMade)).isTrue()
        assertThat(NarrationTakeCache.isFresh(handMade, key)).isFalse()
        assertThat(NarrationTakeCache.isFresh(empty, key)).isFalse()
        assertThat(NarrationTakeCache.isHandMade(generated)).isFalse()
    }

    @Test
    fun `invalidate removes the take and its sidecar`() {
        val take = tmp.resolve("narration-1.wav").toFile().apply { writeText("audio") }
        NarrationTakeCache.record(take, "k")
        NarrationTakeCache.invalidate(take)

        assertThat(take).doesNotExist()
        assertThat(NarrationTakeCache.sidecarOf(take)).doesNotExist()
    }

    @Test
    fun `atomic write publishes the bytes and leaves no part file`() {
        val take = tmp.resolve("narration-1.wav").toFile().apply { writeText("old") }

        assertThat(AtomicAudioFile.write(take, "new".toByteArray())).isTrue()
        assertThat(take).hasContent("new")
        assertThat(AtomicAudioFile.partFileFor(take)).doesNotExist()
    }

    @Test
    fun `an empty payload or a failing producer never replaces the take`() {
        val take = tmp.resolve("narration-1.wav").toFile().apply { writeText("old") }

        assertThat(AtomicAudioFile.write(take, ByteArray(0))).isFalse()
        assertThat(AtomicAudioFile.publish(take) { error("boom") }).isFalse()
        assertThat(take).hasContent("old")
        assertThat(AtomicAudioFile.partFileFor(take)).doesNotExist()
    }

    @Test
    fun `a producer that reports failure discards its partial file`() {
        val take = tmp.resolve("narration-1.wav").toFile().apply { writeText("old") }

        assertThat(
            AtomicAudioFile.publish(take) { part ->
                part.writeText("partial")
                false
            },
        ).isFalse()
        assertThat(take).hasContent("old")
        assertThat(AtomicAudioFile.partFileFor(take)).doesNotExist()
    }

    @Test
    fun `a failed synthesis leaves no partial take that would look hand-made`() {
        val dir = tmp.toFile()
        val tts =
            object : video.kernel.TextToSpeech {
                override fun synthesize(
                    text: String,
                    output: java.io.File,
                ): Boolean {
                    output.writeText("partial")
                    return false
                }
            }

        assertThat(NarrationTakeCache.synthesizeAll(listOf("A"), dir, "sig", tts)).isEqualTo(0 to 0)
        val take = java.io.File(dir, "narration-1.wav")
        assertThat(take).doesNotExist()
        assertThat(AtomicAudioFile.partFileFor(take)).doesNotExist()
        assertThat(NarrationTakeCache.isHandMade(take)).isFalse()
    }

    @Test
    fun `force regenerates a sidecar-less take`() {
        val dir = tmp.toFile()
        val take = java.io.File(dir, "narration-1.wav").apply { writeText("hand-made") }
        val tts =
            object : video.kernel.TextToSpeech {
                override fun synthesize(
                    text: String,
                    output: java.io.File,
                ): Boolean {
                    output.writeText("take:$text")
                    return true
                }
            }

        assertThat(NarrationTakeCache.synthesizeAll(listOf("A"), dir, "sig", tts, force = true)).isEqualTo(1 to 0)
        assertThat(take).hasContent("take:A")
        assertThat(NarrationTakeCache.isFresh(take, NarrationTakeCache.keyFor("sig", "A"))).isTrue()
    }

    @Test
    fun `synthesizeAll reuses unchanged takes, redoes changed ones, keeps hand-made ones and drops leftovers`() {
        val dir = tmp.toFile()
        val spoken = mutableListOf<String>()
        val tts =
            object : video.kernel.TextToSpeech {
                override fun synthesize(
                    text: String,
                    output: java.io.File,
                ): Boolean {
                    spoken += text
                    output.writeText("take:$text")
                    return true
                }
            }

        assertThat(NarrationTakeCache.synthesizeAll(listOf("A", "B", "C"), dir, "sig", tts)).isEqualTo(3 to 0)
        java.io.File(dir, "narration-4.wav").writeText("hand-made but beyond the document")
        NarrationTakeCache.record(java.io.File(dir, "narration-4.wav"), "x")
        NarrationTakeCache.invalidate(java.io.File(dir, "narration-2.wav"))
        java.io.File(dir, "narration-2.wav").writeText("my own recording")
        spoken.clear()

        assertThat(NarrationTakeCache.synthesizeAll(listOf("A", "B", "C!"), dir, "sig", tts)).isEqualTo(3 to 2)
        assertThat(spoken).containsExactly("C!")
        assertThat(java.io.File(dir, "narration-2.wav")).hasContent("my own recording")
        assertThat(java.io.File(dir, "narration-3.wav")).hasContent("take:C!")
        assertThat(java.io.File(dir, "narration-4.wav")).doesNotExist()
    }
}
