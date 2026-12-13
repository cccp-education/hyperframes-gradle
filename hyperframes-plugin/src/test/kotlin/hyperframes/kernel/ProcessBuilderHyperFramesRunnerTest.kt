package hyperframes.kernel

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * [ProcessBuilderHyperFramesRunner] must drain the CLI output while it runs:
 * a process writing more than the pipe buffer used to block forever (the
 * render task then hung until its timeout although the MP4 was written).
 */
class ProcessBuilderHyperFramesRunnerTest {
    @TempDir
    lateinit var tmp: Path

    private fun shAvailable() = File("/bin/sh").canExecute()

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    fun `a chatty process (more than the pipe buffer) completes and its output is kept`() {
        assumeTrue(shAvailable())
        val result =
            ProcessBuilderHyperFramesRunner().run(
                listOf("/bin/sh", "-c", "i=0; while [ \$i -lt 4000 ]; do echo \"progress line \$i ................................\"; i=\$((i+1)); done"),
                tmp.toFile(),
                timeoutMillis = 30_000L,
            )

        assertThat(result.timedOut).isFalse()
        assertThat(result.exitCode).isEqualTo(0)
        assertThat(result.output).contains("progress line 0 ").contains("progress line 3999 ")
        assertThat(result.output.length).isGreaterThan(128 * 1024)
    }

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    fun `a process exceeding the timeout is killed and reported`() {
        assumeTrue(shAvailable())
        val result = ProcessBuilderHyperFramesRunner().run(listOf("/bin/sh", "-c", "echo start; sleep 30"), tmp.toFile(), timeoutMillis = 500L)

        assertThat(result.timedOut).isTrue()
        assertThat(result.exitCode).isEqualTo(-1)
    }
}
