
import build.workspace.WorkspaceCatalogCoordinates
import java.io.File

plugins {
    `java-library`
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.plugin.publish)
    alias(libs.plugins.youtube.auth)
    // CNV-27 — ergonomic borough facade: gradle-plugin, publishing, quality,
    // lint, kover and hygiene composed from the conventions source tree.
    id("education.cccp.build.borough.plugin")
    id("education.cccp.build.functional-test")
    // GBL-019 US-6 — deliverable smoke (usable MP4, @Tag("smoke"), never in check).
    id("education.cccp.build.smoke")
}

// CNV-HYG-3 — the plugin is built autonomously (root = hyperframes-plugin) while
// the git repository root holds `.github/` and `CHANGELOG.md`.
val repositoryRoot: File =
    if (rootProject.projectDir.name == "hyperframes-plugin") {
        rootProject.projectDir.parentFile
    } else {
        rootProject.projectDir
    }
hygieneConventions {
    actionsPinned {
        enabled = true
        rootDir = repositoryRoot
    }
    changelog {
        enabled = true
        file = repositoryRoot.resolve("CHANGELOG.md").absolutePath
    }
    evals {
        enabled = true
    }
}

group = "education.cccp"
// MEM-CAT-ROLLOUT-4 (D3) — self version derived from the published workspace catalog.
version =
    ws.versions.hyperframes.plugin
        .get()

// GBL-014 — the Central BOM is a real platform; the JitPack BOM POM loses
// `dependencyManagement` (not a valid platform) so the platform coordinate is
// channel-projected (same pattern as bakery-gradle).
// PINS-BOM-5 — channel-aware workspace-bom platform derived from the `ws` catalogue.
val workspaceBomPlatform: String =
    WorkspaceCatalogCoordinates.workspaceBomNotation(
        providers.gradleProperty("channel").getOrElse("central"),
        ws.versions.workspace.bom
            .get(),
    )

// CNV-16 — the BOM is **not** deployable as a *platform* on JitPack: the POM
// rewrite drops `dependencyManagement` (it lists the constraints as plain
// dependencies) and no Gradle module metadata is served. The platform therefore
// stays on the last Maven Central release, while every plugin/library version
// comes from the JitPack-deployed workspace catalog (0.0.132).
// The literal below is the drift guard's contract (the injected value must equal it).

dependencies {
    // Issue #5 — build-time only: publishing the platform pushed its
    // kotlin-stdlib 2.5.0 constraint onto the consumer's buildscript classpath.
    compileOnly(platform(workspaceBomPlatform))
    testImplementation(platform(workspaceBomPlatform))

    // Issue #5 — the stdlib is provided by the Gradle runtime; never publish it.
    compileOnly(kotlin("stdlib-jdk8"))
    // N1 shared engine-neutral video kernel (spike — 2nd engine adapter).
    // CNV-16 — resolved from the JitPack tag `v0.9.1` (the kernel ships the
    // speaker-note grammar `video.kernel.notes.SpeakerNoteBlockParser`).
    implementation(ws.video.kernel) {
        // Issue #5 — video-kernel publishes kotlin-stdlib-jdk8:2.5.0; exclude it.
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
    }
    // N1 engine-neutral AsciiDoc reader (HF-ASCIIDOC-KERNEL, US-5): the neutral
    // model is the source of truth for the source readers; AsciidoctorJ remains
    // both the default reader engine and the renderer.
    implementation(libs.asciidoc.kernel) {
        // Issue #5 — asciidoc-kernel publishes kotlin-stdlib:2.5.0; exclude it.
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
        // PINS-BOM-5 — the kernel's api platform must not drag our BOM back to its build-time version.
        exclude(group = "education.cccp", module = "workspace-bom")
    }
    implementation(libs.asciidoctorj)
    implementation(libs.jackson.databind)
    implementation(libs.jackson.module.kotlin)

    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.slf4j.api)
    testRuntimeOnly(libs.logback.classic)
    testImplementation(gradleTestKit())

    // Cucumber BDD — HF-4c N3 contract acceptance tests
    testImplementation(libs.cucumber.java)
    testImplementation(libs.cucumber.junit.platform.engine)
    testImplementation(libs.cucumber.picocontainer)
    testImplementation(libs.junit.platform.suite)
}

tasks.withType<Test> {
    outputs.cacheIf { true }

    // D5R-2 (cross-project pattern, graphify S-029) — inject the *published*
    // workspace catalog versions resolved by Gradle from the catalog pin.
    // The publication hygiene guard must never read a neighbour repository's
    // working tree: that is racy between parallel sessions (and absent on CI).
    systemProperty(
        "hyperframes.publishedCatalog.pluginVersion",
        ws.versions.hyperframes.plugin
            .get(),
    )
    systemProperty(
        "hyperframes.publishedCatalog.bomVersion",
        ws.versions.workspace.bom
            .get(),
    )
}

// Cucumber BDD — features in src/test/resources/features, steps in src/test/kotlin/hyperframes/scenarios
sourceSets.test {
    resources.srcDir("src/test/resources/features")
}

val cucumberTest =
    tasks.register<Test>("cucumberTest") {
        description = "Runs Cucumber BDD tests"
        group = "verification"
        testClassesDirs =
            sourceSets.test
                .get()
                .output.classesDirs
        classpath = configurations.testRuntimeClasspath.get() +
            sourceSets.test.get().output +
            sourceSets.main.get().output +
            files(
                tasks
                    .named("jar")
                    .get()
                    .outputs.files,
            )

        dependsOn(tasks.classes)
        useJUnitPlatform {
            excludeEngines("junit-jupiter")
        }
        // HF-CR3 — restrict the hermetic run to the aggregate runner so the
        // dedicated integration runner (Cr3RealRenderCucumberRunner) is never
        // discovered here (a 0-scenario suite would fail with
        // NoTestsDiscoveredException — same pitfall as capsule S-082).
        filter {
            includeTestsMatching("hyperframes.scenarios.CucumberRunner")
        }
        systemProperty("cucumber.junit-platform.naming-strategy", "long")
        val cucumberTags =
            project.findProperty("cucumber.tags")?.toString()
                ?: "not @wip and not @integration"
        systemProperty("cucumber.filter.tags", cucumberTags)
    }

// HF-CR3-3 — dedicated runner for the real-render acceptance feature.
// Skip-guarded (`assumeTrue`) and *not* part of `check`: it needs Node.js, the
// `hyperframes` npm package and `ffprobe`. The non-blocking
// `.github/workflows/real-render-hyperframes.yml` drives it (HF-CR3-2).
val cucumberTestCr3RealRender =
    tasks.register<Test>("cucumberTestCr3RealRender") {
        description = "Runs the real HyperFrames CLI render acceptance (skip-guarded; needs Node + the hyperframes npm package)"
        group = "verification"
        testClassesDirs =
            sourceSets.test
                .get()
                .output.classesDirs
        classpath = configurations.testRuntimeClasspath.get() +
            sourceSets.test.get().output +
            sourceSets.main.get().output +
            files(
                tasks
                    .named("jar")
                    .get()
                    .outputs.files,
            )
        dependsOn(tasks.classes)
        useJUnitPlatform {
            excludeEngines("junit-jupiter")
        }
        filter {
            includeTestsMatching("hyperframes.scenarios.Cr3RealRenderCucumberRunner")
        }
        systemProperty("cucumber.junit-platform.naming-strategy", "long")
        systemProperty("cucumber.filter.tags", "@real-render and not @wip")
    }

tasks.named("check") { dependsOn(cucumberTest) }

// S-022 (dogfooding) — expose the plugin artefact version in the jar manifest so the
// N3 contract reports the plugin version, not the consumer project's `version`.
tasks.named<Jar>("jar") {
    manifest {
        attributes["Implementation-Version"] = project.version
    }
}

gradlePlugin {
    plugins {
        create("hyperframes") {
            id = "education.cccp.hyperframes"
            implementationClass = "hyperframes.HyperframesPlugin"
            displayName = "HyperFrames Plugin"
            description = "Gradle N2 plugin transforming an annotated AsciiDoc document into an MP4 video through the HyperFrames engine (HeyGen, Apache 2.0)."
            tags.set(listOf("asciidoc", "hyperframes", "video", "mp4", "kotlin"))
        }
    }
    website = "https://github.com/cccp-education/hyperframes-gradle"
    vcsUrl = "https://github.com/cccp-education/hyperframes-gradle.git"
}

publishingConventions {
    publicationType = "PLUGIN"
    // CNV-20.7 — published-pin guard from conventions; the expected version is
    // injected from the published workspace catalogue.
    publishedPinArtifact = "hyperframes-plugin"
    publishedPinExpectedVersion =
        ws.versions.hyperframes.plugin
            .get()
    publishedPinPluginId = "education.cccp.hyperframes"
    pomName = "HyperFrames Gradle Plugin"
    pomDescription = "Gradle N2 plugin transforming an annotated AsciiDoc document into an MP4 video through the HyperFrames engine (HeyGen, Apache 2.0)."
}

// GBL-019 US-6 — the deliverable is a *usable* MP4 whose composition proves the
// fixture defect was masked (verbatim listing ignored) and whose rendered frame
// is never blank, proven by the @Tag("smoke") HyperframesSmokeTest. Declaring
// the deliverable enables `verifySmokeCoverage` on `check`; `smokeTest` stays
// out of `check` (the smoke needs real Node + HyperFrames CLI + ffmpeg/ffprobe).
smoke {
    deliverable = "mp4"
}

// RELOCATION : garde comme echappatoire future.
// Activable avec -Prem relocationGroup="<futur-namespace>"
