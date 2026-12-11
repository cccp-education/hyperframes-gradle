package hyperframes

import hyperframes.media.BackgroundImage
import hyperframes.reader.HyperframesSource
import hyperframes.reader.SourceScene
import hyperframes.sound.MusicDeclaration
import hyperframes.sound.SfxDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * HF-AK-2 — wiring the neutral-model source is **behaviour-preserving**.
 *
 * The same scene declarations (music/sfx/background) produce the exact same
 * composition whether they are parsed from the rendered HTML (historical path)
 * or taken from the engine-neutral model (`withSource`).
 */
class HyperframesSourceProcessorParityTest {
    private val processor = HyperframesHtmlProcessor(1920, 1080, 30, "parity")

    private fun document(sections: String): String =
        """
        <!DOCTYPE html>
        <html>
        <body class="article">
        <div id="content">
        $sections
        </div>
        </body>
        </html>
        """.trimIndent()

    private fun section(
        id: String,
        duration: Int,
        extra: String = "",
    ): String = """<div class="sect1" data-duration="$duration"><h2 id="$id">$id</h2><p>body</p>$extra</div>"""

    private fun listing(
        role: String,
        listing: String,
    ): String = """<div class="listingblock $role"><div class="content"><pre>${listing.trimIndent()}</pre></div></div>"""

    @Test
    fun `model-sourced declarations produce the same composition as html parsing`() {
        val html =
            document(
                section("one", 4) +
                    section(
                        "two",
                        6,
                        listing("hyperframes-music", "file: assets/calm.mp3\nvolume: 0.3") +
                            listing("hyperframes-sfx", "file: assets/whoosh.mp3\noffset: 1.2") +
                            listing("hyperframes-background", "file: assets/img/fiber.jpg\nopacity: 0.4"),
                    ),
            )
        val source =
            HyperframesSource(
                engineId = "asciidoctorj",
                scenes =
                    listOf(
                        SourceScene(title = "one"),
                        SourceScene(
                            title = "two",
                            music = MusicDeclaration(file = "assets/calm.mp3", volume = 0.3),
                            sfx = listOf(SfxDeclaration(file = "assets/whoosh.mp3", offsetSeconds = 1.2)),
                            background = BackgroundImage(file = "assets/img/fiber.jpg", opacity = 0.4),
                        ),
                    ),
            )

        val historical = processor.enhance(html)
        val modelSourced = processor.withSource(source).enhance(html)

        assertThat(modelSourced).isEqualTo(historical)
        assertThat(modelSourced).contains("""src="assets/calm.mp3"""")
        assertThat(modelSourced).contains("""src="assets/whoosh.mp3"""")
        assertThat(modelSourced).contains("""<img class="hf-bg-media" src="assets/img/fiber.jpg"""")
    }
}
