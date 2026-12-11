package hyperframes

import com.fasterxml.jackson.databind.ObjectMapper
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.assertContains

/**
 * HF-TEMPLATES-GOLDEN — the four `examples/<template>/example.adoc` render into
 * the markers declared by their `golden.json` (HF-5 acceptance criterion).
 *
 * Hermetic TestKit: `generateHyperframesHtml` only (no Node, no Chromium). The
 * reference MP4 is produced by the `real-render-hyperframes.yml` workflow and
 * uploaded as an artifact — never committed.
 */
class HyperframesTemplatesGoldenFunctionalTest {
    @TempDir
    lateinit var tempDir: Path

    private val examplesDir = File(System.getProperty("user.dir")).resolve("examples")
    private val mapper = ObjectMapper()

    @Test
    fun `each template example matches its golden descriptor`() {
        for (template in TEMPLATES) {
            val exampleDir = examplesDir.resolve(template)
            val adoc = exampleDir.resolve("example.adoc").readText()
            val golden = mapper.readTree(exampleDir.resolve("golden.json").readText())

            val projectDir = project(template, adoc)
            GradleRunner
                .create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateHyperframesHtml")
                .build()

            val html = projectDir.resolve("build/hyperframes/index.html").readText()

            assertContains(html, """data-composition-id="${golden["sceneId"].asText()}"""")
            assertContains(html, """data-duration="${golden["trackDuration"].asText()}"""")
            golden["markers"].forEach { marker ->
                assertContains(html, marker.asText(), message = "template '$template' is missing marker '${marker.asText()}'")
            }
        }
    }

    private fun project(
        template: String,
        adoc: String,
    ): File {
        val projectDir = File(tempDir.toFile(), template)
        projectDir.mkdirs()
        projectDir.resolve("settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories { mavenLocal(); gradlePluginPortal(); mavenCentral() }
            }
            rootProject.name = "templates-golden-$template"
            """.trimIndent(),
        )
        projectDir.resolve("build.gradle.kts").writeText(
            """
            plugins { id("education.cccp.hyperframes") }

            hyperframes {
                inputDir.set(layout.projectDirectory.dir("src/docs"))
                outputDir.set(layout.buildDirectory.dir("hyperframes"))
            }
            """.trimIndent(),
        )
        val srcDir = projectDir.resolve("src/docs")
        srcDir.mkdirs()
        srcDir.resolve("index.adoc").writeText(adoc)
        return projectDir
    }

    private companion object {
        val TEMPLATES = listOf("title-card", "code-diff", "data-chart", "kinetic-captions")
    }
}
