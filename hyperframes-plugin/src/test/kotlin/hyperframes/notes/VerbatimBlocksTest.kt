package hyperframes.notes

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class VerbatimBlocksTest {
    @Test
    fun `blanks listing, literal, passthrough, comment and fenced blocks but keeps their delimiters`() {
        val source =
            listOf(
                "== Scene",
                "----",
                "== fake",
                "----",
                "....",
                "[NOTE.speaker]",
                "....",
                "++++",
                "<b>x</b>",
                "++++",
                "////",
                "comment",
                "////",
                "```kotlin",
                "val x = 1",
                "```",
                "text",
            ).joinToString("\n")

        assertThat(VerbatimBlocks.mask(source).lines()).containsExactly(
            "== Scene",
            "----",
            "",
            "----",
            "....",
            "",
            "....",
            "++++",
            "",
            "++++",
            "////",
            "",
            "////",
            "```kotlin",
            "",
            "```",
            "text",
        )
    }

    @Test
    fun `a block closes only on its own delimiter and open blocks are kept`() {
        val source = listOf("------", "----", "inside", "------", "--", "note body", "--").joinToString("\n")

        assertThat(VerbatimBlocks.mask(source).lines())
            .containsExactly("------", "", "", "------", "--", "note body", "--")
    }

    @Test
    fun `an unclosed block blanks up to the end and the line count is preserved`() {
        val source = "a\n----\nb\nc"
        val masked = VerbatimBlocks.mask(source)

        assertThat(masked).isEqualTo("a\n----\n\n")
        assertThat(masked.lines()).hasSize(source.lines().size)
    }
}
