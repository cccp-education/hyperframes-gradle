// SPDX-License-Identifier: Apache-2.0
package hyperframes.smoke

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.UnexpectedBuildFailure
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * GBL-019 US-6 — deliverable smoke of the HyperFrames pipeline.
 *
 * The smoke consumes the **production tasks** (`generateHyperframesHtml`,
 * `renderHyperframes`, `muxHyperframesNarration`) on a reduced, versioned
 * three-scene fixture and asserts *usage* properties of the produced artefacts:
 *
 * * composition HTML: root stage, three sequential scene sub-compositions, a
 *   registered paused GSAP timeline per scene, offline GSAP runtime, and the
 *   domain defect (verbatim listing with fake heading + fake speaker note) is
 *   masked — two real notes become narration markers, the fake ones never do;
 * * MP4: the real HyperFrames CLI renders the composition; `ffprobe` asserts
 *   the expected duration (15 s), 1920x1080 resolution and an audio track (the
 *   narration takes are muxed by the production task); a sampled frame is
 *   measured to prove the scene is rendered, never blank (GBL-019 §4).
 *
 * The fixture carries no LLM (HyperFrames is non-LLM) and the narration takes
 * are synthesized with real `ffmpeg` as a TTS stand-in (D3 allows TTS `noop`).
 * The external binaries are **required**: when Node.js, the `hyperframes` CLI,
 * `ffmpeg` or `ffprobe` is missing the smoke records an actionable failure —
 * never a complacent `assumeTrue` skip.
 *
 * The verdict is recorded as TSV in the `smoke.checksFile` system property file
 * and written even when the harness breaks; `writeSmokeReport` derives the
 * verdict and writes `build/smoke/report.json` (GBL-019 US-1 mechanics).
 */
@Tag("smoke")
class HyperframesSmokeTest {
    @field:TempDir
    lateinit var workDir: Path

    @Test
    fun `three-scene fixture renders a usable mp4 with a conformant composition`() {
        val started = System.currentTimeMillis()
        val checks = mutableListOf<Check>()
        try {
            produceAndCheck(checks)
        } catch (e: Throwable) {
            checks += Check("smoke-harness", false, "${e.javaClass.simpleName}: ${e.message}")
        } finally {
            writeChecks(checks, System.currentTimeMillis() - started)
        }
        assertEquals(emptyList(), checks.filterNot { it.passed }, "every smoke check must pass")
    }

    private fun produceAndCheck(checks: MutableList<Check>) {
        val node = resolveExecutable("HF_NODE", "node")
        val cli = resolveCli()
        val ffmpeg = resolveExecutable("HF_FFMPEG", "ffmpeg")
        val ffprobe = resolveExecutable("HF_FFPROBE", "ffprobe")
        val missing =
            listOf(
                "node" to node,
                "hyperframes-cli" to cli,
                "ffmpeg" to ffmpeg,
                "ffprobe" to ffprobe,
            ).filter { it.second == null }.map { it.first }
        checks +=
            Check(
                id = "render-prerequisites",
                passed = missing.isEmpty(),
                detail =
                    if (missing.isEmpty()) {
                        "node=$node cli=$cli ffmpeg=$ffmpeg ffprobe=$ffprobe"
                    } else {
                        "missing=${missing.joinToString(",")} — install Node.js 26 and " +
                            "`npm install hyperframes@0.8.157` in hyperframes-plugin, plus ffmpeg/ffprobe (apt-get)"
                    },
            )
        if (node == null || cli == null || ffmpeg == null || ffprobe == null) return

        val fixture = fixture("smoke/smoke-deck.adoc")
        val fixtureText = fixture.readText()
        val defectCarried =
            fixtureText.contains("Fake Heading Inside Listing") &&
                fixtureText.contains("fake note must never be spoken") &&
                fixtureText.contains("[NOTE.speaker]")
        checks +=
            Check(
                id = "fixture-carries-defect",
                passed = defectCarried,
                detail = "verbatim listing carries a fake heading and a fake speaker note",
            )

        val projectDir = workDir.resolve("consumer").toFile().apply { mkdirs() }
        writeBuildFiles(projectDir, cli, node, ffmpeg, ffprobe)
        val srcDir = projectDir.resolve("src/docs").apply { mkdirs() }
        srcDir.resolve("index.adoc").writeText(fixtureText)

        val generateRender =
            try {
                GradleRunner
                    .create()
                    .withProjectDir(projectDir)
                    .withPluginClasspath()
                    .withArguments("generateHyperframesHtml", "renderHyperframes", "--console=plain")
                    .build()
            } catch (e: UnexpectedBuildFailure) {
                checks += Check("pipeline-build", false, "generate+render failed: ${outputTail(e)}")
                return
            }
        checks +=
            Check(
                id = "pipeline-build",
                passed = generateRender.task(":renderHyperframes") != null,
                detail = "generateHyperframesHtml + renderHyperframes succeeded",
            )

        val htmlFile = projectDir.resolve("build/hyperframes/index.html")
        val html = if (htmlFile.isFile) htmlFile.readText() else ""
        val htmlSize = if (htmlFile.isFile) htmlFile.length() else 0L
        val htmlOk =
            htmlSize > MIN_HTML_BYTES &&
                html.contains("The opening scene proves the deliverable renders real text.") &&
                !html.contains("include::")
        checks += Check("html-non-blank", htmlOk, "bytes=$htmlSize")

        val stageTag = Regex("""<div id="stage"[^>]*>""").find(html)?.value.orEmpty()
        val stageOk =
            stageTag.contains("""data-composition-id="root"""") &&
                stageTag.contains("""data-width="1920"""") &&
                stageTag.contains("""data-height="1080"""") &&
                stageTag.contains("""data-duration="15"""")
        val scenes =
            Regex("""<div class="scene clip" id="([^"]+)"[^>]*data-start="([0-9.]+)"[^>]*>""")
                .findAll(html)
                .map { it.groupValues[1] to it.groupValues[2] }
                .toList()
        val expectedScenes = listOf("intro" to "0", "body" to "5", "outro" to "10")
        val scenesOk = stageOk && scenes == expectedScenes
        checks +=
            Check(
                id = "composition-scenes",
                passed = scenesOk,
                detail = "stage=$stageOk scenes=${scenes.map { "${it.first}@${it.second}" }} expected=3",
            )

        val gsapFile = projectDir.resolve("build/hyperframes/gsap-3.12.5.min.js")
        val timelineOk =
            html.contains("""window.__timelines["root"]""") &&
                html.contains("""window.__timelines["intro"]""") &&
                html.contains("""window.__timelines["body"]""") &&
                html.contains("""window.__timelines["outro"]""") &&
                html.contains("gsap.timeline({ paused: true })") &&
                html.contains("gsap-3.12.5.min.js") &&
                !html.contains("cdnjs.cloudflare.com")
        checks +=
            Check(
                id = "composition-timeline",
                passed = timelineOk && gsapFile.isFile && gsapFile.length() > MIN_GSAP_BYTES,
                detail = "offlineGsap=${if (gsapFile.isFile) gsapFile.length() else 0} bytes timeline=$timelineOk",
            )

        val narrationMarkers =
            Regex("""<div[^>]*class="hyperframes-track hyperframes-narration"[^>]*>.*?</div>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(html)
                .map { it.value }
                .toList()
        val fakeLeak = narrationMarkers.any { it.contains("fake note must never be spoken", ignoreCase = true) }
        val notesOk =
            !html.contains("admonitionblock") &&
                narrationMarkers.size == 2 &&
                !fakeLeak &&
                narrationMarkers.any { it.contains("First real speaker note") } &&
                narrationMarkers.any { it.contains("Second real note after the verbatim defect") } &&
                html.contains("""data-narration-scene="intro"""") &&
                html.contains("""data-narration-scene="body"""") &&
                !html.contains("""data-narration-scene="outro"""")
        checks +=
            Check(
                id = "speaker-notes-defect",
                passed = notesOk,
                detail = "markers=${narrationMarkers.size} fakeLeak=$fakeLeak admonition=${html.contains("admonitionblock")}",
            )

        val renderedMp4 = projectDir.resolve("build/hyperframes/smoke-deck.mp4")
        val renderedOk = renderedMp4.isFile && renderedMp4.length() > 0L
        checks += Check("mp4-produced", renderedOk, "bytes=${if (renderedMp4.isFile) renderedMp4.length() else 0}")
        if (!renderedOk) return

        val narrationDir = projectDir.resolve("build/hyperframes/narration").apply { mkdirs() }
        val takeOne = synthesizeTake(ffmpeg, narrationDir.resolve("narration-1.wav"))
        val takeTwo = synthesizeTake(ffmpeg, narrationDir.resolve("narration-2.wav"))
        checks +=
            Check(
                id = "narration-take-standin",
                passed = takeOne && takeTwo,
                detail = "TTS stand-in takes synthesized with real ffmpeg: narration-1.wav=$takeOne narration-2.wav=$takeTwo",
            )

        try {
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("muxHyperframesNarration", "--console=plain")
                .build()
        } catch (e: UnexpectedBuildFailure) {
            checks += Check("narration-mux", false, "muxHyperframesNarration failed: ${outputTail(e)}")
            return
        }
        val muxedMp4 = projectDir.resolve("build/hyperframes/narration-mux/smoke-deck.mp4")
        val muxedOk = muxedMp4.isFile && muxedMp4.length() > 0L
        checks += Check("narration-mux", muxedOk, "muxedBytes=${if (muxedMp4.isFile) muxedMp4.length() else 0}")
        val finalMp4 = if (muxedOk) muxedMp4 else renderedMp4

        val duration = probeDuration(ffprobe, finalMp4)
        val durationOk = duration > 0.0 && abs(duration - EXPECTED_DURATION_SECONDS) <= DURATION_TOLERANCE_SECONDS
        checks +=
            Check(
                id = "mp4-duration",
                passed = durationOk,
                detail =
                    "duration=${formatDouble(duration)}s expected=${formatDouble(EXPECTED_DURATION_SECONDS)}s " +
                        "tolerance=±${formatDouble(DURATION_TOLERANCE_SECONDS)}s",
            )

        val size = probeVideoSize(ffprobe, finalMp4)
        val resolutionOk = size != null && size.first == EXPECTED_WIDTH && size.second == EXPECTED_HEIGHT
        checks +=
            Check(
                id = "mp4-resolution",
                passed = resolutionOk,
                detail = "resolution=${size?.let { "${it.first}x${it.second}" } ?: "unmeasured"} expected=1920x1080",
            )

        val audioPresent = hasAudioStream(ffprobe, finalMp4)
        checks +=
            Check(
                id = "mp4-audio-track",
                passed = audioPresent,
                detail = "audio stream ${if (audioPresent) "present" else "missing"} in ${finalMp4.name}",
            )

        checkFrame(checks, ffmpeg, finalMp4, 2.5, "scene-not-blank-intro")
        checkFrame(checks, ffmpeg, finalMp4, 7.5, "scene-not-blank-body")
    }

    private fun checkFrame(
        checks: MutableList<Check>,
        ffmpeg: String,
        video: File,
        seconds: Double,
        checkId: String,
    ) {
        val frame = workDir.resolve("$checkId.png").toFile()
        val extracted = extractFrame(ffmpeg, video, seconds, frame)
        val stats = if (extracted) luminanceStats(frame) else null
        val passed =
            stats != null &&
                stats.stddev > MIN_LUMINANCE_STDDEV &&
                stats.brightFraction > MIN_BRIGHT_FRACTION
        checks +=
            Check(
                id = checkId,
                passed = passed,
                detail =
                    if (stats == null) {
                        "frame extraction failed at t=${formatDouble(seconds)}s"
                    } else {
                        "t=${formatDouble(seconds)}s stddev=${formatDouble(stats.stddev)} " +
                            "(min ${formatDouble(MIN_LUMINANCE_STDDEV)}) bright=${formatDouble(stats.brightFraction)} " +
                            "(min ${formatDouble(MIN_BRIGHT_FRACTION)})"
                    },
            )
    }

    private fun writeBuildFiles(
        projectDir: File,
        cli: String,
        node: String,
        ffmpeg: String,
        ffprobe: String,
    ) {
        projectDir.resolve("settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories {
                    mavenLocal()
                    gradlePluginPortal()
                    mavenCentral()
                }
            }
            rootProject.name = "hyperframes-smoke"
            """.trimIndent(),
        )
        projectDir.resolve("build.gradle.kts").writeText(
            """
            plugins { id("education.cccp.hyperframes") }

            hyperframes {
                inputDir.set(layout.projectDirectory.dir("src/docs"))
                outputDir.set(layout.buildDirectory.dir("hyperframes"))
                width.set(1920)
                height.set(1080)
                fps.set(30)
                outputName.set("smoke-deck")
                cliScript.set("${escapeKotlinString(cli)}")
                nodeExecutable.set("${escapeKotlinString(node)}")
                ffmpegExecutable.set("${escapeKotlinString(ffmpeg)}")
                ffprobeExecutable.set("${escapeKotlinString(ffprobe)}")
            }
            """.trimIndent(),
        )
    }

    private fun fixture(path: String): File {
        val resource = javaClass.classLoader.getResource(path) ?: fail("fixture not found on the classpath: $path")
        return File(resource.toURI())
    }

    private fun resolveCli(): String? {
        System.getenv("HF_HYPERFRAMES_CLI")?.trim()?.takeIf { it.isNotEmpty() }?.let { value ->
            val file = File(value)
            if (file.isFile && file.canExecute()) return file.absolutePath
            findOnPath(value)?.let { return it }
        }
        val local = File(System.getProperty("user.dir")).resolve("node_modules/.bin/hyperframes")
        if (local.isFile && local.canExecute()) return local.absolutePath
        return findOnPath("hyperframes")
    }

    private fun resolveExecutable(
        envName: String,
        command: String,
    ): String? {
        System.getenv(envName)?.trim()?.takeIf { it.isNotEmpty() }?.let { value ->
            val file = File(value)
            if (file.isFile && file.canExecute()) return file.absolutePath
            findOnPath(value)?.let { return it }
        }
        return findOnPath(command)
    }

    private fun findOnPath(command: String): String? {
        val path = System.getenv("PATH") ?: return null
        return path
            .split(File.pathSeparatorChar)
            .asSequence()
            .map { File(it, command) }
            .firstOrNull { it.isFile && it.canExecute() }
            ?.absolutePath
    }

    private fun synthesizeTake(
        ffmpeg: String,
        target: File,
    ): Boolean {
        val result =
            runCommand(
                listOf(
                    ffmpeg,
                    "-y",
                    "-v",
                    "error",
                    "-f",
                    "lavfi",
                    "-i",
                    "sine=frequency=440:sample_rate=48000:duration=0.8",
                    "-c:a",
                    "pcm_s16le",
                    target.absolutePath,
                ),
            )
        return result.exitCode == 0 && target.isFile && target.length() > 0L
    }

    private fun probeDuration(
        ffprobe: String,
        file: File,
    ): Double {
        val result =
            runCommand(
                listOf(
                    ffprobe,
                    "-v",
                    "error",
                    "-show_entries",
                    "format=duration",
                    "-of",
                    "default=noprint_wrappers=1:nokey=1",
                    file.absolutePath,
                ),
            )
        return result.output.trim().toDoubleOrNull() ?: 0.0
    }

    private fun probeVideoSize(
        ffprobe: String,
        file: File,
    ): Pair<Int, Int>? {
        val result =
            runCommand(
                listOf(
                    ffprobe,
                    "-v",
                    "error",
                    "-select_streams",
                    "v:0",
                    "-show_entries",
                    "stream=width,height",
                    "-of",
                    "csv=s=x:p=0",
                    file.absolutePath,
                ),
            )
        val parts = result.output.trim().split('x')
        if (parts.size != 2) return null
        val width = parts[0].trim().toIntOrNull() ?: return null
        val height = parts[1].trim().toIntOrNull() ?: return null
        return width to height
    }

    private fun hasAudioStream(
        ffprobe: String,
        file: File,
    ): Boolean {
        val result =
            runCommand(
                listOf(
                    ffprobe,
                    "-v",
                    "error",
                    "-select_streams",
                    "a",
                    "-show_entries",
                    "stream=codec_type",
                    "-of",
                    "csv=p=0",
                    file.absolutePath,
                ),
            )
        return result.exitCode == 0 && result.output.contains("audio")
    }

    private fun extractFrame(
        ffmpeg: String,
        video: File,
        seconds: Double,
        target: File,
    ): Boolean {
        val result =
            runCommand(
                listOf(
                    ffmpeg,
                    "-y",
                    "-v",
                    "error",
                    "-ss",
                    formatDouble(seconds),
                    "-i",
                    video.absolutePath,
                    "-frames:v",
                    "1",
                    "-update",
                    "1",
                    target.absolutePath,
                ),
            )
        return result.exitCode == 0 && target.isFile && target.length() > 0L
    }

    private fun luminanceStats(png: File): LuminanceStats? {
        val image: BufferedImage = ImageIO.read(png) ?: return null
        var samples = 0L
        var sum = 0.0
        var sumSquares = 0.0
        var bright = 0L
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val rgb = image.getRGB(x, y)
                val red = (rgb shr 16) and 0xFF
                val green = (rgb shr 8) and 0xFF
                val blue = rgb and 0xFF
                val luminance = (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255.0
                sum += luminance
                sumSquares += luminance * luminance
                if (luminance > BRIGHT_LUMINANCE) bright++
                samples++
                x += LUMINANCE_SAMPLE_STEP
            }
            y += LUMINANCE_SAMPLE_STEP
        }
        if (samples == 0L) return null
        val mean = sum / samples
        val variance = maxOf(sumSquares / samples - mean * mean, 0.0)
        return LuminanceStats(stddev = sqrt(variance), brightFraction = bright.toDouble() / samples)
    }

    private fun runCommand(argv: List<String>): CommandResult {
        val process = ProcessBuilder(argv).redirectErrorStream(true).start()
        val output = StringBuilder()
        val drain =
            Thread {
                try {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line -> synchronized(output) { output.appendLine(line) } }
                    }
                } catch (_: Exception) {
                    // Drain failures are non-fatal: the process exit code decides.
                }
            }.apply {
                isDaemon = true
                start()
            }
        val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!finished) {
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
        }
        drain.join(DRAIN_JOIN_MILLIS)
        val exitCode = if (finished) process.exitValue() else -1
        return CommandResult(exitCode, synchronized(output) { output.toString() })
    }

    private fun outputTail(failure: UnexpectedBuildFailure): String =
        failure.buildResult.output
            .takeLast(OUTPUT_TAIL_CHARS)
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun writeChecks(
        checks: List<Check>,
        durationMs: Long,
    ) {
        val target = System.getProperty("smoke.checksFile") ?: return
        val file = File(target)
        file.parentFile?.mkdirs()
        file.writeText(
            buildString {
                appendLine("artifact=mp4")
                appendLine("durationMs=$durationMs")
                checks.forEach { check ->
                    val detail = check.detail.replace(Regex("""\s+"""), " ").trim()
                    appendLine("${if (check.passed) "PASS" else "FAIL"}\t${check.id}\t$detail")
                }
            },
        )
    }

    private fun escapeKotlinString(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun formatDouble(value: Double): String = String.format(Locale.US, "%.2f", value)

    private data class Check(
        val id: String,
        val passed: Boolean,
        val detail: String,
    )

    private data class LuminanceStats(
        val stddev: Double,
        val brightFraction: Double,
    )

    private data class CommandResult(
        val exitCode: Int,
        val output: String,
    )

    private companion object {
        const val EXPECTED_DURATION_SECONDS = 15.0
        const val DURATION_TOLERANCE_SECONDS = 1.0
        const val EXPECTED_WIDTH = 1920
        const val EXPECTED_HEIGHT = 1080
        const val MIN_HTML_BYTES = 2_000L
        const val MIN_GSAP_BYTES = 10_000L
        const val BRIGHT_LUMINANCE = 0.5
        const val MIN_LUMINANCE_STDDEV = 0.04
        const val MIN_BRIGHT_FRACTION = 0.001
        const val LUMINANCE_SAMPLE_STEP = 2
        const val COMMAND_TIMEOUT_SECONDS = 180L
        const val DRAIN_JOIN_MILLIS = 3_000L
        const val OUTPUT_TAIL_CHARS = 800
    }
}
