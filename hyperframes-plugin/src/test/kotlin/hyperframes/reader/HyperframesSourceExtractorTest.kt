package hyperframes.reader

import asciidoc.kernel.AsciiDocReadOptions
import asciidoc.kernel.AsciiDocSource
import hyperframes.media.BackgroundImage
import hyperframes.notes.SpeakerNote
import hyperframes.sound.MusicDeclaration
import hyperframes.sound.SfxDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * HF-AK-2/HF-AK-3 — the HyperFrames DSL is extracted from the **neutral model**,
 * and both engines (`asciidoctorj`, `asciidoc-kmp`) produce the same source view.
 *
 * This is the effectiveness guarantee: a deck read by either engine yields the
 * same scenes, notes, music, sfx and background declarations.
 */
class HyperframesSourceExtractorTest {
    private val source =
        """
        = Demo document

        == First scene

        Visible content.

        [NOTE.speaker]
        --
        This scene explains the problem.
        --

        == Second scene

        [.hyperframes-music]
        ----
        mood: calm
        volume: 0.3
        ----

        [.hyperframes-sfx]
        ----
        file: assets/whoosh.mp3
        offset: 1.2
        ----

        [.hyperframes-background]
        ----
        file: assets/img/fiber.jpg
        opacity: 0.4
        ----

        Trailing content.
        """.trimIndent()

    private fun extract(engineId: String): HyperframesSource {
        val reader = AsciiDocReaders.create(engineId)
        val result = reader.read(AsciiDocSource(text = source, path = "demo.adoc"), AsciiDocReadOptions())
        return HyperframesSourceExtractor.extract(result.document, source, engineId)
    }

    @Test
    fun `extracts scenes notes music sfx and background from the model`() {
        val extracted = extract("asciidoctorj")

        assertThat(extracted.scenes.map { it.title }).containsExactly("First scene", "Second scene")

        val first = extracted.scenes[0]
        assertThat(first.notes).containsExactly(
            SpeakerNote(sceneIndex = 1, title = "First scene", text = "This scene explains the problem."),
        )
        assertThat(first.music).isNull()
        assertThat(first.background).isNull()

        val second = extracted.scenes[1]
        assertThat(second.notes).isEmpty()
        assertThat(second.music).isEqualTo(
            MusicDeclaration(trackId = "", mood = "calm", volume = 0.3),
        )
        assertThat(second.sfx).containsExactly(SfxDeclaration(file = "assets/whoosh.mp3", offsetSeconds = 1.2))
        assertThat(second.background).isEqualTo(
            BackgroundImage(file = "assets/img/fiber.jpg", opacity = 0.4),
        )
    }

    @Test
    fun `both engines produce the same hyperframes source view`() {
        val reference = extract("asciidoctorj")
        val kmp = extract("asciidoc-kmp")

        assertThat(kmp.scenes).isEqualTo(reference.scenes)
        assertThat(kmp.notes).isEqualTo(reference.notes)
        assertThat(kmp.engineId).isEqualTo("asciidoc-kmp")
    }
}
