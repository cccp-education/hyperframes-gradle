package hyperframes

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Publication guard for issue #5 (rollout): `hyperframes-plugin` published the
 * workspace BOM platform (its `kotlin-stdlib 2.5.0` constraint), a direct
 * `kotlin-stdlib-jdk8`, and the stdlib transitives of `video-kernel` /
 * `asciidoc-kernel`. The BOM is build-time only, the stdlib is compileOnly, and
 * the kernel transitives are excluded.
 */
class PublishedKotlinStdBoundaryTest {
    private val build = File(System.getProperty("user.dir")).resolve("build.gradle.kts").readText()

    @Test
    fun `the workspace BOM is build-time only, never published`() {
        assertTrue(build.contains("compileOnly(platform("), "the workspace BOM must stay compileOnly (issue #5)")
        assertFalse(build.contains("implementation(platform("), "publishing the BOM leaks its kotlin-stdlib constraint")
    }

    @Test
    fun `the Kotlin stdlib is compileOnly and the kernels' stdlib is excluded`() {
        assertTrue(build.contains("compileOnly(kotlin(\"stdlib-jdk8\"))"), "kotlin-stdlib-jdk8 must stay compileOnly")
        assertTrue(
            build.contains("exclude(group = \"org.jetbrains.kotlin\", module = \"kotlin-stdlib\")"),
            "video-kernel / asciidoc-kernel stdlib transitives must be excluded",
        )
    }
}
