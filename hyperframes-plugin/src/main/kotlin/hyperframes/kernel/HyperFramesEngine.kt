package hyperframes.kernel

import video.kernel.VideoDurationProbe
import video.kernel.VideoEngine
import video.kernel.VideoOutcome
import video.kernel.VideoRenderRequest
import video.kernel.VideoRenderResult
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Seam over the external HyperFrames CLI process (test-injectable).
 */
public fun interface HyperFramesRenderRunner {
    public fun run(
        argv: List<String>,
        workingDir: File,
        timeoutMillis: Long,
    ): HyperFramesProcessResult
}

/** Outcome of an external CLI invocation. */
public data class HyperFramesProcessResult(
    val exitCode: Int,
    val output: String = "",
    val timedOut: Boolean = false,
)

/**
 * Adapter configuration (engine wiring, not part of the shared contract).
 *
 * @property nodeExecutable resolved `node` binary.
 * @property cliScript      the HyperFrames CLI script (npm package).
 * @property timeoutMillis  default CLI timeout.
 * @property durationProbe  US-4 (S-021/S-195) — measures the produced video
 *                          duration in seconds so [VideoOutcome.durationSeconds]
 *                          is filled (the CLI does not report it). Shared N1
 *                          port ([VideoDurationProbe]); defaults to unknown
 *                          (`0.0`).
 */
public data class HyperFramesEngineConfig(
    val nodeExecutable: String,
    val cliScript: String,
    val timeoutMillis: Long = 300_000L,
    val width: Int = 0,
    val height: Int = 0,
    val codec: String = "h264",
    val durationProbe: VideoDurationProbe = VideoDurationProbe { 0.0 },
)

/**
 * Detailed outcome of one engine render (adapter-level diagnostics).
 *
 * [result] is the neutral port result; [process] carries the raw CLI outcome
 * (exit code / timeout / output) so a Gradle task can turn it into an actionable
 * failure message while the shared port stays contract-pure.
 */
public data class HyperFramesRenderOutcome(
    val result: VideoRenderResult,
    val process: HyperFramesProcessResult,
)

/**
 * SPIKE (video-kernel 0.0.2 falsification) — HyperFrames as the **2nd engine**
 * behind the shared [VideoEngine] port.
 *
 * This is deliberately a **whole-document** engine: it renders the enriched
 * `index.html` (the [VideoRenderRequest.visual]) into one MP4 via the HyperFrames
 * CLI. It has **no** notion of segments, durations, viewport or parallelism —
 * exactly the capabilities the thinned kernel no longer imposes.
 *
 * US-3 (S-018) — this adapter is now the **production** render path:
 * `RenderHyperframesTask` delegates to [renderDetailed] instead of running the
 * CLI itself (no duplicated CLI code).
 */
public open class HyperFramesEngine(
    private val config: HyperFramesEngineConfig,
    private val runner: HyperFramesRenderRunner = ProcessBuilderHyperFramesRunner(),
) : VideoEngine {
    override fun name(): String = "hyperframes"

    override fun isAvailable(): Boolean = File(config.cliScript).exists() && File(config.nodeExecutable).exists()

    /**
     * US-3 (S-018) — the shared port entry point. Delegates to [renderDetailed]
     * and returns the neutral result.
     */
    override fun render(request: VideoRenderRequest): VideoRenderResult = renderDetailed(request).result

    /**
     * US-3 (S-018) — renders the whole document and keeps the raw CLI process
     * outcome for adapter-level diagnostics (the Gradle task maps it to
     * actionable messages: timeout, non-zero exit, output).
     */
    public fun renderDetailed(request: VideoRenderRequest): HyperFramesRenderOutcome {
        val htmlFile = request.visual.file
        val outputDir = request.outputDir.apply { mkdirs() }
        val outputMp4 = outputDir.resolve("${request.name}.mp4")
        val timeout = if (request.timeoutMillis > 0) request.timeoutMillis else config.timeoutMillis

        // S-022 (dogfooding) — the real CLI is `hyperframes render [DIR] -o <out>`:
        // DIR is the project directory containing `index.html` (no `--input` flag).
        val projectDir = htmlFile.parentFile ?: outputDir
        val argv =
            listOf(
                config.nodeExecutable,
                config.cliScript,
                "render",
                projectDir.absolutePath,
                "--output",
                outputMp4.absolutePath,
            )
        val process = runner.run(argv, outputDir, timeout)
        val produced =
            if (process.exitCode == 0 && outputMp4.exists() && outputMp4.length() > 0L) {
                outputMp4
            } else {
                null
            }
        val outcome =
            produced?.let {
                // US-4 (S-021) — the CLI does not report the duration; the injected
                // probe measures it so the neutral outcome is complete for a generic
                // orchestrator (parity with capsule's reveal adapter).
                VideoOutcome(
                    durationSeconds = config.durationProbe.probeSeconds(it),
                    width = config.width,
                    height = config.height,
                    sizeBytes = it.length(),
                    codec = config.codec,
                )
            }
        return HyperFramesRenderOutcome(
            result = VideoRenderResult(produced = produced, outcome = outcome),
            process = process,
        )
    }

    override fun close() {}
}

/**
 * Default [HyperFramesRenderRunner] — spawns the CLI via [ProcessBuilder],
 * bounded by [HyperFramesEngineConfig.timeoutMillis].
 *
 * The CLI output is **drained while the process runs**. Reading it only after
 * `waitFor` deadlocks as soon as the CLI writes more than the OS pipe buffer
 * (~64 KiB, easily reached by a long render's progress log): the CLI blocks on
 * its next write, never exits, and the task waits until the timeout although
 * the MP4 is already written. On timeout the whole process tree is killed
 * (the CLI spawns helper processes).
 */
public class ProcessBuilderHyperFramesRunner : HyperFramesRenderRunner {
    override fun run(
        argv: List<String>,
        workingDir: File,
        timeoutMillis: Long,
    ): HyperFramesProcessResult {
        val process =
            ProcessBuilder(argv)
                .directory(workingDir)
                .redirectErrorStream(true)
                .start()
        val output = StringBuilder()
        val drain =
            Thread {
                try {
                    process.inputStream.bufferedReader().use { reader ->
                        val buffer = CharArray(DRAIN_BUFFER)
                        while (true) {
                            val read = reader.read(buffer)
                            if (read < 0) break
                            synchronized(output) { output.append(buffer, 0, read) }
                        }
                    }
                } catch (_: Throwable) {
                    // Drain failures are non-fatal: the process exit code decides.
                }
            }.apply {
                isDaemon = true
                name = "hyperframes-cli-output"
                start()
            }
        val completed = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
        if (!completed) {
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
            drain.join(DRAIN_JOIN_MILLIS)
            return HyperFramesProcessResult(exitCode = -1, output = synchronized(output) { output.toString() }, timedOut = true)
        }
        // A helper the CLI left behind may keep the pipe open: never wait on it forever.
        drain.join(DRAIN_JOIN_MILLIS)
        return HyperFramesProcessResult(exitCode = process.exitValue(), output = synchronized(output) { output.toString() })
    }

    private companion object {
        const val DRAIN_BUFFER = 8192
        const val DRAIN_JOIN_MILLIS = 5_000L
    }
}
