package hyperframes

import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HyperframesPluginTest {
    @TempDir
    lateinit var tempDir: Path
    private lateinit var projectDir: File

    @BeforeEach
    fun setUp() {
        projectDir = tempDir.toFile()
    }

    @Test
    fun `plugin registers generateHyperframesHtml and renderHyperframes tasks`() {
        // Arrange
        writeBuildFiles(projectDir)

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks", "--group=hyperframes")
                .build()

        // Assert
        val output = result.output
        assertContains(output, "generateHyperframesHtml")
        assertContains(output, "renderHyperframes")
    }

    @Test
    fun `generateHyperframesHtml produces output with valid AsciiDoc`() {
        // Arrange
        writeBuildFiles(projectDir)

        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            """
            = Test Document HyperFrames
            :hyperframes-width: 1920
            :hyperframes-height: 1080

            == Introduction

            Ceci est un document de test pour le pipeline HyperFrames.

            == Contenu

            Le parse AsciidoctorJ convertit cet AsciiDoc en HTML.
            """.trimIndent(),
        )

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert
        assertContains(result.output, "generateHyperframesHtml")
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
            "Task generateHyperframesHtml should succeed",
        )

        // Vérifie que le fichier HTML a été généré
        val htmlFile = projectDir.resolve("build/hyperframes/index.html")
        assertTrue(htmlFile.exists(), "Generated index.html should exist")
        assertContains(htmlFile.readText(), "Test Document HyperFrames")
    }

    @Test
    fun `generateHyperframesHtml works with the asciidoc-kmp reader opt-in`() {
        // Arrange
        writeBuildFiles(projectDir)

        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            """
            = Test Document HyperFrames
            :hyperframes-width: 1920
            :hyperframes-height: 1080

            == Introduction

            Ceci est un document de test pour le pipeline HyperFrames.

            [NOTE.speaker]
            --
            Note lue par le moteur opt-in.
            --

            [.hyperframes-background]
            ----
            file: assets/img/fiber.jpg
            ----

            == Contenu

            Le reader `asciidoc-kmp` enumere les scenes du modele neutre.
            """.trimIndent(),
        )

        // Act — the renderer stays AsciidoctorJ, the reader is the opt-in KMP engine.
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "-Pasciidoc.engine=kmp", "--info")
                .build()

        // Assert
        assertContains(result.output, "generateHyperframesHtml")
        val htmlFile = projectDir.resolve("build/hyperframes/index.html")
        assertTrue(htmlFile.exists(), "Generated index.html should exist with the KMP reader")
        assertContains(htmlFile.readText(), "Introduction")
        assertContains(htmlFile.readText(), "Contenu")
    }

    @Test
    fun `renderHyperframes fails without prior generation`() {
        // Arrange
        writeBuildFiles(projectDir)

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("renderHyperframes", "--info")
                .buildAndFail()

        // Assert
        assertContains(result.output, "No HyperFrames HTML found")
    }

    // ──────────────────────────────────────────────────
    // HF-2 Tests : Bridge CLI via ProcessBuilder
    // ──────────────────────────────────────────────────

    @Test
    fun `renderHyperframes invokes mock CLI and produces MP4`() {
        // Arrange
        val mockCli = createMockCliScript(projectDir, exitCode = 0)
        writeBuildFiles(projectDir, cliScript = mockCli.absolutePath)
        createFakeHtml(projectDir)

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("renderHyperframes", "--info")
                .build()

        // Assert
        assertContains(result.output, "HyperFrames CLI completed")
        val mp4File = projectDir.resolve("build/hyperframes/test-video.mp4")
        assertTrue(mp4File.exists(), "MP4 output should exist after successful render")
        assertContains(mp4File.readText(), "MOCK-MP4")
    }

    @Test
    fun `renderHyperframes fails when CLI returns non-zero exit code`() {
        // Arrange
        val mockCli = createMockCliScript(projectDir, exitCode = 1)
        writeBuildFiles(projectDir, cliScript = mockCli.absolutePath)
        createFakeHtml(projectDir)

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("renderHyperframes", "--info")
                .buildAndFail()

        // Assert
        assertContains(result.output, "HyperFrames CLI failed")
        assertContains(result.output, "exit code 1")
    }

    @Test
    fun `renderHyperframes fails when CLI script does not exist`() {
        // Arrange
        writeBuildFiles(projectDir, cliScript = "/nonexistent/hyperframes-cli.js")
        createFakeHtml(projectDir)

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("renderHyperframes", "--info")
                .buildAndFail()

        // Assert
        assertContains(result.output, "HyperFrames CLI script not found")
    }

    @Test
    fun `renderHyperframes respects timeout and fails on timeout`() {
        // Arrange
        val mockCli = createSlowMockCliScript(projectDir, delayMs = 5000)
        writeBuildFiles(
            projectDir,
            cliScript = mockCli.absolutePath,
            renderTimeoutMs = "500",
        )
        createFakeHtml(projectDir)

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("renderHyperframes", "--info")
                .buildAndFail()

        // Assert
        assertContains(result.output, "timed out")
    }

    // ──────────────────────────────────────────────────
    // HF-3 Tests : DSL AsciiDoc → HTML enrichi
    // ──────────────────────────────────────────────────

    @Test
    fun `generateHyperframesHtml adds stage div with data attributes`() {
        // Arrange
        writeBuildFiles(projectDir)
        writeDocWithComposition(
            projectDir,
            compositionBody =
                """
                == Test
                Simple content.
                """.trimIndent(),
        )

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, """id="stage"""")
        assertContains(html, """data-width="1920"""")
        assertContains(html, """data-height="1080"""")
        assertContains(html, """data-fps="30"""")
    }

    @Test
    fun `generateHyperframesHtml turns the heading id into a scene clip id`() {
        // Arrange
        writeBuildFiles(projectDir)
        writeDocWithComposition(
            projectDir,
            compositionBody =
                buildString {
                    // Syntaxe AsciiDoc : [role#id] avant le heading
                    appendLine("[.hyperframes-composition#intro]")
                    appendLine("== Introduction")
                    append("Content for intro.")
                },
        )

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, """class="scene clip" id="intro"""")
    }

    @Test
    fun `generateHyperframesHtml keeps track content in a scene and strips reserved timing attributes`() {
        // Arrange
        writeBuildFiles(projectDir)
        writeDocWithComposition(
            projectDir,
            compositionBody =
                buildString {
                    appendLine("[.hyperframes-composition#tracked]")
                    appendLine("== Tracked")
                    appendLine()
                    appendLine("[.hyperframes-track]")
                    append("Track content here.")
                },
        )

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, "Track content here.")
        assertContains(html, """class="scene clip" id="tracked"""")
        assertTrue(
            !html.contains("hyperframes-track\" data-track-index"),
            "the nested legacy track wrapper must not keep the reserved timing attributes",
        )
    }

    @Test
    fun `generateHyperframesHtml loads the vendored GSAP as an offline external script`() {
        // Arrange
        writeBuildFiles(projectDir)
        writeDocWithComposition(
            projectDir,
            compositionBody =
                buildString {
                    appendLine("== Test")
                    append("Simple content.")
                },
        )

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert — HF-CR4: vendored GSAP written beside the page, loaded offline, no CDN.
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, """<script src="gsap-3.12.5.min.js"></script>""")
        assertTrue(
            projectDir.resolve("build/hyperframes/gsap-3.12.5.min.js").exists(),
            "the vendored GSAP runtime must be written next to the composition",
        )
        assertFalse(html.contains("cdnjs.cloudflare.com"), "the CDN must no longer be referenceable")
    }

    @Test
    fun `generateHyperframesHtml with full DSL produces valid HyperFrames HTML`() {
        // Arrange — DSL complet avec composition + tracks + animation
        writeBuildFiles(projectDir)
        writeFullDslDoc(projectDir)

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()

        // Stage
        assertContains(html, """id="stage"""")
        assertContains(html, """data-output="test-video.mp4"""")

        // Composition
        assertContains(html, """class="scene clip" id="intro"""")

        // Tracks
        assertContains(html, """data-track-index""")
        assertContains(html, """data-duration""")

        // GSAP (vendored, external offline sibling — HF-CR4)
        assertContains(html, """gsap-3.12.5.min.js""")
        assertFalse(html.contains("cdnjs.cloudflare.com"), "the CDN must no longer be referenceable")

        // Animation script
        assertContains(html, """__timelines""")
    }

    // ──────────────────────────────────────────────────
    // HF-5a Tests : Title-card template expansion
    // ──────────────────────────────────────────────────

    @Test
    fun `generateHyperframesHtml expands title-card template into composition with fade-in`() {
        // Arrange
        writeBuildFiles(projectDir)
        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            buildString {
                appendLine("= Title-card demo")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                appendLine("[.hyperframes-title-card#intro]")
                appendLine("== My Presentation")
                appendLine()
                append("Module 01")
            },
        )

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, "class=\"scene clip\" id=\"intro\"")
        assertContains(html, "hf-title-card-title\">My Presentation</span>")
        assertContains(html, "hf-title-card-subtitle\">Module 01</span>")
        assertContains(html, "gsap.timeline")
        assertContains(html, "window.__timelines")
    }

    @Test
    fun `generateHyperframesHtml title-card without subtitle renders only title`() {
        // Arrange
        writeBuildFiles(projectDir)
        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            buildString {
                appendLine("= Title-card demo")
                appendLine()
                appendLine("[.hyperframes-title-card#solo]")
                append("== Solo Title")
            },
        )

        // Act
        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        // Assert
        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, "hf-title-card-title\">Solo Title</span>")
        assertFalse(html.contains("hf-title-card-subtitle\""), "No subtitle span when subtitle is absent")
    }

    // ──────────────────────────────────────────────────
    // Helpers — HF-2
    // ──────────────────────────────────────────────────

    /**
     * Creates a mock CLI script that simulates HyperFrames render.
     * Writes a fake MP4 and exits with given code.
     */
    private fun createMockCliScript(
        projectDir: File,
        exitCode: Int,
    ): File {
        val script = projectDir.resolve("mock-hyperframes-cli.sh")
        val dollar = "${'$'}"
        script.writeText(
            """
            #!/bin/bash
            # Mock HyperFrames CLI pour tests HF-2
            OUTPUT_FILE=""
            while [[ $dollar# -gt 0 ]]; do
                case ${dollar}1 in
                    --output) OUTPUT_FILE="${dollar}2"; shift 2 ;;
                    *) shift ;;
                esac
            done
            if [[ -n "${dollar}OUTPUT_FILE" ]]; then
                echo "MOCK-MP4" > "${dollar}OUTPUT_FILE"
            fi
            echo "Mock HyperFrames CLI: render complete"
            exit $exitCode
            """.trimIndent(),
        )
        script.setExecutable(true)
        return script
    }

    /**
     * Creates a slow mock CLI that delays before exiting.
     */
    private fun createSlowMockCliScript(
        projectDir: File,
        delayMs: Long,
    ): File {
        val script = projectDir.resolve("mock-hyperframes-slow.sh")
        val dollar = "${'$'}"
        script.writeText(
            """
            #!/bin/bash
            # Mock slow CLI pour test timeout
            sleep $dollar(( $delayMs / 1000 + 1 ))
            echo "Mock slow CLI: done (too late)"
            exit 0
            """.trimIndent(),
        )
        script.setExecutable(true)
        return script
    }

    /**
     * Creates a fake index.html in the output directory.
     */
    private fun createFakeHtml(projectDir: File) {
        val htmlFile = projectDir.resolve("build/hyperframes/index.html")
        htmlFile.parentFile.mkdirs()
        htmlFile.writeText("<html><body>Test HyperFrames</body></html>")
    }

    // ──────────────────────────────────────────────────
    // Helpers — HF-3
    // ──────────────────────────────────────────────────

    /**
     * Écrit un document AsciiDoc avec contenu additionnel dans src/docs/index.adoc.
     */
    private fun writeDocWithComposition(
        projectDir: File,
        compositionBody: String,
    ) {
        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        // Construit l'AsciiDoc sans trimIndent pour éviter les problèmes d'indentation
        val doc =
            buildString {
                appendLine("= Test HyperFrames DSL")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                appendLine(compositionBody.trimStart())
            }
        srcDir.resolve("index.adoc").writeText(doc)
    }

    /**
     * Écrit un document AsciiDoc avec le DSL HyperFrames complet.
     */
    private fun writeFullDslDoc(projectDir: File) {
        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        val doc =
            buildString {
                appendLine("= Test HyperFrames DSL Complet")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                appendLine("[.hyperframes-composition#intro]")
                appendLine("== Introduction")
                appendLine()
                appendLine("[.hyperframes-track]")
                appendLine("Ceci est un track de test.")
                appendLine()
                appendLine("[.hyperframes-animation]")
                appendLine("----")
                appendLine("const tl = gsap.timeline({ paused: true });")
                appendLine("tl.from(\"#title\", { opacity: 0, y: 40, duration: 0.8 }, 1);")
                appendLine("----")
            }
        srcDir.resolve("index.adoc").writeText(doc)
    }

    private fun writeBuildFiles(
        projectDir: File,
        cliScript: String = "",
        renderTimeoutMs: String = "300000",
        pronunciationDomain: String = "",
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
            rootProject.name = "test-hyperframes"
            """.trimIndent(),
        )

        projectDir.resolve("build.gradle.kts").writeText(
            """
            plugins {
                id("education.cccp.hyperframes")
            }

            hyperframes {
                inputDir.set(layout.projectDirectory.dir("src/docs"))
                outputDir.set(layout.buildDirectory.dir("hyperframes"))
                width.set(1920)
                height.set(1080)
                fps.set(30)
                outputName.set("test-video")
                ${if (cliScript.isNotEmpty()) """cliScript.set("$cliScript")""" else ""}
                ${if (cliScript.isNotEmpty()) """nodeExecutable.set("$cliScript")""" else ""}
                renderTimeoutMs.set($renderTimeoutMs)
                ${if (pronunciationDomain.isNotEmpty()) """pronunciationDomain.set("$pronunciationDomain")""" else ""}
            }
            """.trimIndent(),
        )
    }

    // ──────────────────────────────────────────────────
    // HF-7 evolution Tests — Pronunciation domain wiring
    // ──────────────────────────────────────────────────

    @Test
    fun `generateHyperframesHtml with pronunciationDomain video-fr injects domain hints without author block`() {
        writeBuildFiles(projectDir, pronunciationDomain = "video-fr")

        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            buildString {
                appendLine("= Domain baseline demo")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                appendLine("== Introduction")
                appendLine()
                append("Le rendu de la narration.")
            },
        )

        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, """<script type="application/json" id="hf-pronunciation">""")
        assertContains(html, """"word":"narration"""")
        assertContains(html, """"phonetic":"na-ra-syon"""")
    }

    @Test
    fun `generateHyperframesHtml with pronunciationDomain merges author block over domain`() {
        writeBuildFiles(projectDir, pronunciationDomain = "video-fr")

        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            buildString {
                appendLine("= Domain merge demo")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                appendLine("[.hyperframes-pronunciation]")
                appendLine("----")
                appendLine("narration: my-override")
                appendLine("----")
            },
        )

        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, """"word":"narration"""")
        assertContains(html, """"phonetic":"my-override"""")
        assertFalse(
            html.contains(""""phonetic":"na-ra-syon""""),
            "author hint should override the domain phonetic for 'narration'",
        )
        assertContains(html, """"word":"transition"""")
        assertContains(html, """"phonetic":"tran-zi-syon"""")
    }

    @Test
    fun `generateHyperframesHtml without pronunciationDomain produces no JSON island when no author block`() {
        writeBuildFiles(projectDir)

        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            buildString {
                appendLine("= No domain demo")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                append("Le rendu de la narration.")
            },
        )

        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertFalse(
            html.contains("id=\"hf-pronunciation\""),
            "no JSON island without domain and without author block",
        )
    }

    @Test
    fun `generateHyperframesHtml emits a transition overlay for a scene role`() {
        writeBuildFiles(projectDir)

        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(
            buildString {
                appendLine("= Transition demo")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                appendLine("[#one.hyperframes-composition.hf-transition-grid]")
                appendLine("== One")
                appendLine()
                appendLine("First scene.")
                appendLine()
                appendLine("[#two.hyperframes-composition]")
                appendLine("== Two")
                appendLine()
                appendLine("Second scene.")
            },
        )

        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, """class="hf-transition hf-transition-grid" id="hf-transition-1"""")
        assertContains(html, """class="hf-transition-cell"""")
        assertContains(html, """window.__timelines["root"] = rootTl;""")
    }

    @Test
    fun `generateHyperframesHtml copies referenced assets and emits audio cues`() {
        writeBuildFiles(projectDir)

        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("logo.png").writeBytes(byteArrayOf(1, 2, 3, 4))
        srcDir.resolve("assets").mkdirs()
        srcDir.resolve("assets/tone.mp3").writeBytes(byteArrayOf(5, 6, 7))
        srcDir.resolve("index.adoc").writeText(
            buildString {
                appendLine("= Media demo")
                appendLine(":hyperframes-width: 1920")
                appendLine(":hyperframes-height: 1080")
                appendLine(":hyperframes-fps: 30")
                appendLine()
                appendLine("[#one.hyperframes-composition]")
                appendLine("== One")
                appendLine()
                appendLine("[.hyperframes-audio]")
                appendLine("----")
                appendLine("bgm: assets/tone.mp3 volume=0.2")
                appendLine("----")
                appendLine()
                appendLine("image::logo.png[]")
            },
        )

        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml", "--info")
                .build()

        assertTrue(
            result
                .task(":generateHyperframesHtml")
                ?.outcome
                ?.toString()
                ?.contains("SUCCESS") == true,
        )
        val html = projectDir.resolve("build/hyperframes/index.html").readText()
        assertContains(html, """<audio""")
        assertContains(html, """src="assets/tone.mp3"""")
        assertContains(html, """src="logo.png"""")
        assertTrue(
            projectDir.resolve("build/hyperframes/logo.png").exists(),
            "the referenced image must be copied next to the composition",
        )
        assertTrue(
            projectDir.resolve("build/hyperframes/assets/tone.mp3").exists(),
            "the referenced audio must be copied next to the composition",
        )
    }
}
