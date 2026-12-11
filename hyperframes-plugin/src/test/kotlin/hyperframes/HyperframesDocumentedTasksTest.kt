package hyperframes

import org.assertj.core.api.Assertions.assertThat
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.text.Charsets.UTF_8

/**
 * HF-DOC-ALIGN — documentation/code consistency gate.
 *
 * The `AGENT.adoc` task table used to list `transformHyperframesContent` and
 * `deployHyperframes`, neither of which is registered (their capabilities are
 * already covered by `collectHyperframesRetrieve` / `renderHyperframes`). This
 * gate turns that drift into a build failure: every `./gradlew <task>` cited in
 * `AGENT.adoc` must exist in the applied plugin.
 */
class HyperframesDocumentedTasksTest {
    private val pluginDir = File(System.getProperty("user.dir")).absoluteFile

    @Test
    fun `every task documented in AGENT is registered by the plugin`() {
        val project = ProjectBuilder.builder().withProjectDir(pluginDir).build()
        // `check` is a lifecycle task provided by the base plugin (a real
        // consumer always has it); the plugin under test only adds its own.
        project.pluginManager.apply("base")
        project.pluginManager.apply(HyperframesPlugin::class.java)

        val documented = documentedTasks(pluginDir.resolve("AGENT.adoc").readText(UTF_8))

        assertThat(documented)
            .withFailMessage("AGENT.adoc must document at least one task")
            .isNotEmpty()
        assertThat(project.tasks.names)
            .withFailMessage("AGENT.adoc cites tasks that are not registered by the plugin: %s", documented)
            .containsAll(documented)
    }

    private fun documentedTasks(content: String): List<String> =
        Regex("""\./gradlew\s+([A-Za-z][A-Za-z0-9]*)""")
            .findAll(content)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
}
