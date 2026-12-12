package hyperframes.reader

import asciidoc.kernel.AsciiDocAdmonition
import asciidoc.kernel.AsciiDocBlock
import asciidoc.kernel.AsciiDocContainer
import asciidoc.kernel.AsciiDocDescriptionList
import asciidoc.kernel.AsciiDocParagraph
import asciidoc.kernel.AsciiDocReadOptions
import asciidoc.kernel.AsciiDocResult
import asciidoc.kernel.AsciiDocSection
import asciidoc.kernel.AsciiDocSource
import asciidoc.kernel.plainText
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * HF-AK-3 — effectiveness on the five real workspace decks.
 *
 * Both engines (`asciidoctorj` reference, `asciidoc-kmp` opt-in) are read through
 * the HyperFrames reader port; the resulting [HyperframesSource] must be equal.
 * The neutral text contract is **author text** (source characters, no typographic
 * replacement), so the paragraph text is compared too. The decks are not reachable
 * on an isolated CI checkout, so the tests are skip-guarded (never a false success).
 */
class RealDeckReadParityTest {
    private fun decks(): List<File> {
        val dir = File("../../../../office/slides/misc")
        assumeTrue(dir.isDirectory, "workspace decks not reachable at ${dir.absolutePath}")
        val files =
            dir
                .listFiles { file -> file.isFile && file.extension == "adoc" }
                .orEmpty()
                .sortedBy { it.name }
                .take(5)
        assumeTrue(files.isNotEmpty(), "no deck found in ${dir.absolutePath}")
        return files
    }

    private fun readDocument(
        engineId: String,
        deck: File,
    ): AsciiDocResult {
        val text = deck.readText()
        return AsciiDocReaders
            .create(engineId)
            .read(AsciiDocSource(text = text, path = deck.path, baseDir = deck.parentFile), AsciiDocReadOptions())
    }

    private fun read(
        engineId: String,
        deck: File,
    ): HyperframesSource {
        val text = deck.readText()
        return HyperframesSourceExtractor.extract(readDocument(engineId, deck).document, text, engineId)
    }

    /** Author text of every paragraph, in document order (nested blocks included). */
    private fun paragraphs(blocks: List<AsciiDocBlock>): List<String> =
        blocks.flatMap { block ->
            when (block) {
                is AsciiDocParagraph -> listOf(block.inlines.plainText())
                is AsciiDocSection -> paragraphs(block.blocks)
                is AsciiDocContainer -> paragraphs(block.blocks)
                is AsciiDocAdmonition -> paragraphs(block.blocks)
                is AsciiDocDescriptionList -> block.items.flatMap { paragraphs(it.blocks) }
                else -> emptyList()
            }
        }

    @Test
    fun `both engines produce the same hyperframes source view on the real decks`() {
        decks().forEach { deck ->
            val reference = read("asciidoctorj", deck)
            val kmp = read("asciidoc-kmp", deck)

            assertThat(kmp.scenes.map { it.title })
                .withFailMessage(
                    "scene titles drift on ${deck.name}\n" +
                        "asciidoctorj: ${reference.scenes.map { it.title }}\n" +
                        "asciidoc-kmp: ${kmp.scenes.map { it.title }}",
                ).isEqualTo(reference.scenes.map { it.title })
            assertThat(kmp.scenes)
                .withFailMessage("scenes (notes/sound/background) drift on ${deck.name}")
                .isEqualTo(reference.scenes)
            assertThat(kmp.notes)
                .withFailMessage("speaker notes drift on ${deck.name}")
                .isEqualTo(reference.notes)
        }
    }

    @Test
    fun `both engines produce the same paragraph text on the real decks`() {
        decks().forEach { deck ->
            val reference = paragraphs(readDocument("asciidoctorj", deck).document.blocks)
            val kmp = paragraphs(readDocument("asciidoc-kmp", deck).document.blocks)

            assertThat(kmp)
                .withFailMessage(
                    "paragraph text drifts on ${deck.name}\n" +
                        "asciidoctorj: $reference\n" +
                        "asciidoc-kmp: $kmp",
                ).isEqualTo(reference)
        }
    }
}
