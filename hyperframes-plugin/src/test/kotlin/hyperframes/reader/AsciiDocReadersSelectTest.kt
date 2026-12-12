package hyperframes.reader

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * HF-AK — engine selection. `asciidoc-kmp 0.2.0` ships the line-based
 * preprocessor, so an explicit KMP request is honoured directly; the default
 * remains the AsciidoctorJ reference.
 */
class AsciiDocReadersSelectTest {
    @Test
    fun `an explicit kmp request selects kmp`() {
        val selection = AsciiDocReaders.select("kmp")

        assertThat(selection.requestedId).isEqualTo("asciidoc-kmp")
        assertThat(selection.engineId).isEqualTo("asciidoc-kmp")
    }

    @Test
    fun `the default request stays on asciidoctorj`() {
        val selection = AsciiDocReaders.select(null)

        assertThat(selection.engineId).isEqualTo("asciidoctorj")
    }

    @Test
    fun `an explicit asciidoctorj request stays on asciidoctorj`() {
        val selection = AsciiDocReaders.select("asciidoctorj")

        assertThat(selection.engineId).isEqualTo("asciidoctorj")
    }
}
