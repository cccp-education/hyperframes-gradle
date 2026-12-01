import org.gradle.plugin.compatibility.compatibility

plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.plugin.publish)
    alias(libs.plugins.youtube.auth)
    id("education.cccp.build.gradle-plugin") version "0.0.21"
    id("education.cccp.build.publishing") version "0.0.21"
    id("education.cccp.build.functional-test") version "0.0.21"
    id("education.cccp.build.lint") version "0.0.21"
}

group = "education.cccp"
// MEM-CAT-ROLLOUT-4 (D3) — self version derived from the published workspace catalog.
version =
    ws.versions.hyperframes.plugin
        .get()

// GBL-014 — the Central BOM is a real platform; the JitPack BOM POM loses
// `dependencyManagement` (not a valid platform) so the platform coordinate is
// channel-projected (same pattern as bakery-gradle).
val centralChannel = providers.gradleProperty("channel").getOrElse("central") == "central"

repositories {
    mavenCentral()
    gradlePluginPortal()
    // CNV-16 — JitPack channel (Central suspended until 2026-12-01): the N1
    // video kernel is consumed from `video-kernel-gradle:v0.9.1`.
    maven("https://jitpack.io")
}

// CNV-16 — the BOM is **not** deployable as a *platform* on JitPack: the POM
// rewrite drops `dependencyManagement` (it lists the constraints as plain
// dependencies) and no Gradle module metadata is served. The platform therefore
// stays on the last Maven Central release, while every plugin/library version
// comes from the JitPack-deployed workspace catalog (0.0.132).
// The literal below is the drift guard's contract (the injected value must equal it).

dependencies {
    // GBL-014 — channel-projected platform (Central = real platform, JitPack = POM-only).
    if (centralChannel) {
        implementation(platform("education.cccp:workspace-bom:0.0.136"))
    } else {
        implementation(platform("com.github.cccp-education.workspace-bom:workspace-bom:0.0.136"))
    }

    implementation(kotlin("stdlib-jdk8"))
    // N1 shared engine-neutral video kernel (spike — 2nd engine adapter).
    // CNV-16 — resolved from the JitPack tag `v0.9.1` (the kernel ships the
    // speaker-note grammar `video.kernel.notes.SpeakerNoteBlockParser`).
    implementation(ws.video.kernel)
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

    // D5R-2 (cross-borough pattern, graphify S-029) — inject the *published*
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
            description = "Plugin Gradle N2 transformant un document AsciiDoc annote en video MP4 via le moteur HyperFrames (HeyGen, Apache 2.0)."
            tags.set(listOf("asciidoc", "hyperframes", "video", "mp4", "kotlin"))
            compatibility {
                features {
                    configurationCache.set(false)
                    isolatedProjects.set(false)
                }
            }
        }
    }
    website = "https://github.com/cccp-education/hyperframes-gradle"
    vcsUrl = "https://github.com/cccp-education/hyperframes-gradle.git"
}

publishingConventions {
    publicationType = "PLUGIN"
}

// RELOCATION : garde comme echappatoire future.
// Activable avec -Prem relocationGroup="<futur-namespace>"

publishing {
    publications.withType<MavenPublication> {
        pom {
            name.set("HyperFrames Gradle Plugin")
            description.set("Plugin Gradle N2 transformant un document AsciiDoc annote en video MP4 via le moteur HyperFrames (HeyGen, Apache 2.0).")
        }
    }
    repositories {
        mavenCentral()
    }
}
