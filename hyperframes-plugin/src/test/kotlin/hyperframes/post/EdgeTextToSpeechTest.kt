package hyperframes.post

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * [EdgeTextToSpeech]. Hermetic: a fake [CommandRunner] stands in for both
 * `edge-tts` and `ffmpeg` (never a real binary, never the network).
 */
class EdgeTextToSpeechTest {
    @TempDir
    lateinit var tmp: Path

    private class FakeRunner(
        val edgeExit: Int = 0,
        val ffmpegExit: Int = 0,
    ) : CommandRunner {
        val calls = mutableListOf<List<String>>()
        var textSeen = ""

        override fun run(
            argv: List<String>,
            workingDir: File,
            timeoutMillis: Long,
        ): CommandResult {
            calls += argv
            return if (argv.first().endsWith("edge-tts")) {
                textSeen = File(argv[argv.indexOf("--file") + 1]).readText()
                if (edgeExit == 0) File(argv.last()).writeText("mp3")
                CommandResult(edgeExit)
            } else {
                if (ffmpegExit == 0) File(argv.last()).writeText("RIFF....WAVE")
                CommandResult(ffmpegExit)
            }
        }
    }

    @Test
    fun `synthesizes with edge-tts from a text file then converts the mp3 to a wav take`() {
        val runner = FakeRunner()
        val engine = EdgeTextToSpeech(executable = "/venv/bin/edge-tts", rate = "+5%", runner = runner)
        val output = tmp.resolve("narration-1.wav").toFile()

        assertThat(engine.synthesize("Bonjour \"le\" monde", output)).isTrue()
        assertThat(output).exists().hasContent("RIFF....WAVE")
        assertThat(runner.textSeen).isEqualTo("Bonjour \"le\" monde")
        val edge = runner.calls[0]
        assertThat(edge).startsWith("/venv/bin/edge-tts", "--voice", "fr-FR-DeniseNeural", "--rate=+5%", "--file")
        assertThat(edge).contains("--write-media")
        val ffmpeg = runner.calls[1]
        assertThat(ffmpeg).startsWith("ffmpeg").contains("pcm_s16le", "wav")
        assertThat(ffmpeg.last()).endsWith(".part")
        // No temporary file is left behind.
        assertThat(tmp.toFile().listFiles()!!.map { it.name }).containsExactly("narration-1.wav")
    }

    @Test
    fun `the default voice follows the language with a French fallback`() {
        assertThat(EdgeTextToSpeech.defaultVoiceFor("en")).isEqualTo("en-US-AriaNeural")
        assertThat(EdgeTextToSpeech.defaultVoiceFor("en-GB")).isEqualTo("en-US-AriaNeural")
        assertThat(EdgeTextToSpeech.defaultVoiceFor("fr-FR")).isEqualTo(EdgeTextToSpeech.DEFAULT_VOICE)
        assertThat(EdgeTextToSpeech.defaultVoiceFor("xx")).isEqualTo(EdgeTextToSpeech.DEFAULT_VOICE)
        assertThat(EdgeTextToSpeech.defaultVoiceFor("")).isEqualTo(EdgeTextToSpeech.DEFAULT_VOICE)
    }

    @Test
    fun `a failing edge-tts degrades to false and skips the conversion`() {
        val runner = FakeRunner(edgeExit = 1)
        val output = tmp.resolve("narration-1.wav").toFile()

        assertThat(EdgeTextToSpeech(runner = runner).synthesize("x", output)).isFalse()
        assertThat(runner.calls).hasSize(1)
        assertThat(output).doesNotExist()
    }

    @Test
    fun `a failing conversion leaves no take behind`() {
        val output = tmp.resolve("narration-1.wav").toFile()

        assertThat(EdgeTextToSpeech(runner = FakeRunner(ffmpegExit = 1)).synthesize("x", output)).isFalse()
        assertThat(tmp.toFile().listFiles()!!).isEmpty()
    }

    @Test
    fun `a blank text or voice degrades without running anything`() {
        val runner = FakeRunner()
        assertThat(EdgeTextToSpeech(runner = runner).synthesize(" ", tmp.resolve("a.wav").toFile())).isFalse()
        assertThat(EdgeTextToSpeech(voice = "", runner = runner).synthesize("x", tmp.resolve("b.wav").toFile())).isFalse()
        assertThat(runner.calls).isEmpty()
    }
}
