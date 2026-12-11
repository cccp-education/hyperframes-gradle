package hyperframes.reader

import asciidoc.kernel.AsciiDocEngineException
import asciidoc.kernel.AsciiDocReadOptions
import asciidoc.kernel.AsciiDocSection
import asciidoc.kernel.AsciiDocSource
import asciidoc.kernel.plainText
import hyperframes.notes.SpeakerNote
import hyperframes.notes.SpeakerNotesExtractor
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/**
 * HF-ASCIIDOC-KERNEL (HF-AK-1) — the reader port selects the N1 engine
 * explicitly (`asciidoctorj` default, `asciidoc-kmp` opt-in) and rejects an
 * unknown id instead of silently degrading.
 */
class AsciiDocReaderTest {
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

        [NOTE.speaker]
        --
        This scene shows the fix.
        --
        """.trimIndent()

    @Test
    fun `defaults to the reference engine`() {
        val reader = AsciiDocReaders.create(null) as KernelAsciiDocReader

        assertThat(reader.engineId).isEqualTo(AsciiDocReaders.DEFAULT_ENGINE_ID)
    }

    @Test
    fun `canonicalises the CLI spellings`() {
        assertThat(AsciiDocReaders.canonical(null)).isEqualTo("asciidoctorj")
        assertThat(AsciiDocReaders.canonical("")).isEqualTo("asciidoctorj")
        assertThat(AsciiDocReaders.canonical("asciidoctorj")).isEqualTo("asciidoctorj")
        assertThat(AsciiDocReaders.canonical("kmp")).isEqualTo("asciidoc-kmp")
        assertThat(AsciiDocReaders.canonical("asciidoc.kmp")).isEqualTo("asciidoc-kmp")
        assertThat(AsciiDocReaders.canonical("  KMP  ")).isEqualTo("asciidoc-kmp")
    }

    @Test
    fun `exposes both engines`() {
        assertThat(AsciiDocReaders.availableEngineIds())
            .containsExactlyInAnyOrder("asciidoctorj", "asciidoc-kmp")
    }

    @Test
    fun `rejects an unknown engine explicitly`() {
        assertThatThrownBy { AsciiDocReaders.create("nope") }
            .isInstanceOf(AsciiDocEngineException::class.java)
            .hasMessageContaining("nope")
    }

    @Test
    fun `reads the neutral document with the reference engine`() {
        val document =
            AsciiDocReaders.create(null)
                .read(AsciiDocSource(text = source, path = "demo.adoc"), AsciiDocReadOptions())
                .document

        val sections = document.blocks.filterIsInstance<AsciiDocSection>()
        assertThat(sections.map { it.title.plainText() }).containsExactly("First scene", "Second scene")
    }

    @Test
    fun `reads the same document with the kmp engine`() {
        val document =
            AsciiDocReaders.create("kmp")
                .read(AsciiDocSource(text = source, path = "demo.adoc"), AsciiDocReadOptions())
                .document

        val sections = document.blocks.filterIsInstance<AsciiDocSection>()
        assertThat(sections.map { it.title.plainText() }).containsExactly("First scene", "Second scene")
    }

    @Test
    fun `the neutral model drives the speaker-note scene mapping on both engines`() {
        val raw = SpeakerNotesExtractor.extract(source)
        val engines = listOf(AsciiDocReaders.create(null), AsciiDocReaders.create("kmp"))

        engines.forEach { reader ->
            val document =
                reader
                    .read(AsciiDocSource(text = source, path = "demo.adoc"), AsciiDocReadOptions())
                    .document
            val notes = SpeakerNotesExtractor.extract(document, source).notes
            assertThat(notes)
                .containsExactly(
                    SpeakerNote(sceneIndex = 1, title = "First scene", text = "This scene explains the problem."),
                    SpeakerNote(sceneIndex = 2, title = "Second scene", text = "This scene shows the fix."),
                )
            assertThat(notes).isEqualTo(raw.notes)
        }
    }
}
