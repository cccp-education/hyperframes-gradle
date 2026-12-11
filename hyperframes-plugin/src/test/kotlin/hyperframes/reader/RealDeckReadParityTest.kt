package hyperframes.reader

import asciidoc.kernel.AsciiDocReadOptions
import asciidoc.kernel.AsciiDocSource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * HF-AK-3 — effectiveness on the five real workspace decks.
 *
 * Both engines (`asciidoctorj` reference, `asciidoc-kmp` opt-in) are read through
 * the HyperFrames reader port; the resulting [HyperframesSource] must be equal.
 * The decks are not reachable on an isolated CI checkout, so the test is
 * skip-guarded (never a false success).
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

    private fun read(
        engineId: String,
        deck: File,
    ): HyperframesSource {
        val text = deck.readText()
        val result =
            AsciiDocReaders
                .create(engineId)
                .read(AsciiDocSource(text = text, path = deck.path, baseDir = deck.parentFile), AsciiDocReadOptions())
        return HyperframesSourceExtractor.extract(result.document, text, engineId)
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
}
