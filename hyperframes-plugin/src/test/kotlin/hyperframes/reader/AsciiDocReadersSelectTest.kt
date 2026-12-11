package hyperframes.reader

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * HF-AK (robustness) — the opt-in KMP reader must not silently drift when the
 * source relies on the line-based preprocessor that `asciidoc-kmp 0.1.5` does
 * not publish. Those decks fall back to the AsciidoctorJ reference.
 */
class AsciiDocReadersSelectTest {
    @Test
    fun `plain source keeps the requested kmp engine`() {
        val selection = AsciiDocReaders.select("== Scene\n\nText.\n\ninclude::other.adoc[]\n", "kmp")

        assertThat(selection.engineId).isEqualTo("asciidoc-kmp")
        assertThat(selection.isFallback).isFalse()
    }

    @Test
    fun `include with leveloffset falls back to asciidoctorj`() {
        val selection = AsciiDocReaders.select("include::chapter.adoc[leveloffset=+1]\n", "asciidoc-kmp")

        assertThat(selection.engineId).isEqualTo("asciidoctorj")
        assertThat(selection.isFallback).isTrue()
        assertThat(selection.fallbackReason).contains("leveloffset")
    }

    @Test
    fun `include with tags falls back to asciidoctorj`() {
        val selection = AsciiDocReaders.select("include::chapter.adoc[tags=intro]\n", "kmp")

        assertThat(selection.engineId).isEqualTo("asciidoctorj")
        assertThat(selection.fallbackReason).contains("tags")
    }

    @Test
    fun `conditional directives fall back to asciidoctorj`() {
        val selection = AsciiDocReaders.select("ifdef::backend-html5[]\n== A\nendif::[]\n", "kmp")

        assertThat(selection.engineId).isEqualTo("asciidoctorj")
        assertThat(selection.fallbackReason).contains("conditional")
    }

    @Test
    fun `default request stays on asciidoctorj`() {
        val selection = AsciiDocReaders.select("include::chapter.adoc[leveloffset=+1]\n", null)

        assertThat(selection.engineId).isEqualTo("asciidoctorj")
        assertThat(selection.isFallback).isFalse()
    }

    @Test
    fun `an explicit kmp request on an unsupported deck still falls back`() {
        val selection = AsciiDocReaders.select("ifndef::env[]\n== A\nendif::[]\n", "asciidoc-kmp")

        assertThat(selection.requestedId).isEqualTo("asciidoc-kmp")
        assertThat(selection.engineId).isEqualTo("asciidoctorj")
    }
}
