package hyperframes.post

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * HF-VOICE-PROVIDER A-5 — [PiperTextToSpeech] (neural, local). Hermetic: a fake
 * [CommandRunner] captures the argv and the stdin (Piper reads the text on
 * stdin) — never a real Piper binary.
 */
class PiperTextToSpeechTest {
    @TempDir
    lateinit var tmp: Path

    /** Fake runner that records the piper argv + stdin and writes the WAV output. */
    private fun recordingRunner(captured: (List<String>, String) -> Unit): CommandRunner =
        object : CommandRunner {
            override fun run(
                argv: List<String>,
                workingDir: File,
                timeoutMillis: Long,
            ): CommandResult = CommandResult(exitCode = 1)

            override fun runWithStdin(
                argv: List<String>,
                workingDir: File,
                timeoutMillis: Long,
                stdin: String,
            ): CommandResult {
                captured(argv, stdin)
                File(argv.last()).apply { parentFile?.mkdirs() }.writeText("wav")
                return CommandResult(exitCode = 0)
            }
        }

    @Test
    fun `synthesizes through piper with the model and the text on stdin`() {
        var capturedArgv: List<String> = emptyList()
        var capturedStdin = ""
        val engine =
            PiperTextToSpeech(
                executable = "piper",
                model = "fr_FR-siwis-medium",
                runner =
                    recordingRunner { argv, stdin ->
                        capturedArgv = argv
                        capturedStdin = stdin
                    },
            )
        val output = tmp.resolve("narration-1.wav").toFile()

        assertThat(engine.synthesize("Bonjour le monde", output)).isTrue()
        assertThat(output).exists()
        assertThat(capturedArgv)
            .containsExactly("piper", "--model", "fr_FR-siwis-medium", "--output_file", output.absolutePath)
        assertThat(capturedStdin).isEqualTo("Bonjour le monde")
    }

    @Test
    fun `blank text degrades to false`() {
        assertThat(
            PiperTextToSpeech(
                model = "fr_FR-siwis-medium",
                runner =
                    recordingRunner {
                        _,
                        _,
                        ->
                    },
            ).synthesize(" ", tmp.resolve("a.wav").toFile()),
        ).isFalse()
    }

    @Test
    fun `blank model degrades to false`() {
        assertThat(PiperTextToSpeech(model = "", runner = recordingRunner { _, _ -> }).synthesize("Bonjour", tmp.resolve("b.wav").toFile())).isFalse()
    }

    @Test
    fun `a command failure degrades to false`() {
        val failing = CommandRunner { _, _, _ -> CommandResult(exitCode = 1, output = "boom") }
        assertThat(PiperTextToSpeech(model = "fr_FR-siwis-medium", runner = failing).synthesize("Bonjour", tmp.resolve("c.wav").toFile())).isFalse()
    }
}
