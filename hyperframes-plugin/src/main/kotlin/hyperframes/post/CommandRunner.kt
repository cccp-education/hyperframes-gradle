package hyperframes.post

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Seam over an external command process — test-injectable (pattern
 * [hyperframes.contract.ProbeRunner]).
 *
 * Returns the exit code and the captured output; any failure (missing
 * executable, timeout) yields a non-zero exit code so the caller degrades
 * instead of throwing (the shared N1 ports never throw).
 */
public fun interface CommandRunner {
    public fun run(
        argv: List<String>,
        workingDir: File,
        timeoutMillis: Long,
    ): CommandResult

    /**
     * Variant that feeds [stdin] to the process (Piper reads the text on stdin,
     * unlike espeak which takes it as an argv). The default ignores [stdin] and
     * delegates to [run] so a lambda-based fake stays valid (SAM preserved — the
     * only abstract method remains [run]); [ProcessBuilderCommandRunner]
     * overrides it to actually pipe the text.
     */
    public fun runWithStdin(
        argv: List<String>,
        workingDir: File,
        timeoutMillis: Long,
        stdin: String,
    ): CommandResult = run(argv, workingDir, timeoutMillis)
}

/** Outcome of an external command invocation. */
public data class CommandResult(
    val exitCode: Int,
    val output: String = "",
    val timedOut: Boolean = false,
)

/** Default [CommandRunner] — spawns the process via [ProcessBuilder]. */
public class ProcessBuilderCommandRunner : CommandRunner {
    override fun run(
        argv: List<String>,
        workingDir: File,
        timeoutMillis: Long,
    ): CommandResult = spawn(argv, workingDir, timeoutMillis, stdin = null)

    override fun runWithStdin(
        argv: List<String>,
        workingDir: File,
        timeoutMillis: Long,
        stdin: String,
    ): CommandResult = spawn(argv, workingDir, timeoutMillis, stdin)

    private fun spawn(
        argv: List<String>,
        workingDir: File,
        timeoutMillis: Long,
        stdin: String?,
    ): CommandResult =
        try {
            val process =
                ProcessBuilder(argv)
                    .directory(workingDir)
                    .redirectErrorStream(true)
                    .start()
            if (stdin != null) {
                process.outputStream.bufferedWriter().use { it.write(stdin) }
            } else {
                process.outputStream.close()
            }
            val completed = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
            if (!completed) {
                process.destroyForcibly()
                CommandResult(exitCode = -1, output = "", timedOut = true)
            } else {
                CommandResult(exitCode = process.exitValue(), output = process.inputStream.bufferedReader().use { it.readText() })
            }
        } catch (e: Exception) {
            CommandResult(exitCode = -1, output = e.message ?: "")
        }
}
