package hyperframes

import hyperframes.publish.PublishHyperframesToYouTubeTask
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin Gradle N2 pour transformer un document AsciiDoc annoté
 * en vidéo MP4 via le moteur HyperFrames (HeyGen, Apache 2.0).
 *
 * Pipeline :
 *   AsciiDoc ──→ AsciidoctorJ (parse + extract) ──→ HTML HyperFrames ──→ CLI Node.js ──→ MP4
 *
 * Usage :
 * ```kotlin
 * plugins {
 *     id("education.cccp.hyperframes")
 * }
 * hyperframes {
 *     inputDir.set(layout.projectDirectory.dir("src/docs"))
 *     outputDir.set(layout.buildDirectory.dir("hyperframes"))
 * }
 * ```
 */
public class HyperframesPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        val extension = target.extensions.create("hyperframes", HyperframesExtension::class.java)
        // HF-MUSIC-LIBRARY US-4 — nested `music { }` DSL.
        extension.music = target.objects.newInstance(MusicExtension::class.java)

        // HF-ASCIIDOC-KERNEL (HF-AK-1) — engine selection. The CLI property
        // `-Pasciidoc.engine=kmp` is a convention (an explicit DSL value still
        // wins); `asciidoctorj` is the default reference engine.
        extension.asciidocEngine.convention(
            target.providers
                .gradleProperty("asciidoc.engine")
                .orElse(target.providers.gradleProperty("hyperframes.asciidocEngine"))
                .orElse(hyperframes.reader.AsciiDocReaders.DEFAULT_ENGINE_ID),
        )

        // Tâche : génération HTML HyperFrames depuis AsciiDoc
        target.tasks.register("generateHyperframesHtml", GenerateHyperframesHtmlTask::class.java) { task ->
            task.description = "Generate HyperFrames HTML from AsciiDoc source"
            task.group = "hyperframes"
            task.inputDir.set(extension.inputDir)
            task.outputDir.set(extension.outputDir)
            task.width.set(extension.width)
            task.height.set(extension.height)
            task.fps.set(extension.fps)
            task.outputName.set(extension.outputName)
            task.asciidocEngine.set(extension.asciidocEngine)
            task.pronunciationDomain.set(extension.pronunciationDomain)
            task.chromeEnabled.set(extension.chromeEnabled)
            task.chromeTimecode.set(extension.chromeTimecode)
            task.chromeCornerMarks.set(extension.chromeCornerMarks)
            task.chromeProgressBar.set(extension.chromeProgressBar)
            task.chromeLabel.set(extension.chromeLabel)
            task.displayFont.set(extension.displayFont)
            task.monoFont.set(extension.monoFont)
            task.entrancesEnabled.set(extension.entrancesEnabled)
            task.musicLibraryFiles.from(
                extension.music.libraryFile
                    .map { listOf(it) }
                    .orElse(emptyList()),
            )
            task.musicTrack.set(extension.music.track)
            task.musicMood.set(extension.music.mood)
            task.musicVolume.set(extension.music.volume)
        }

        // HF-MUSIC-LIBRARY US-4 — place the resolved library tracks next to the
        // composition (sha256 skip). Reads the emitted HTML, so it runs after the
        // HTML task and before the render.
        target.tasks.register("resolveHyperframesBgm", ResolveHyperframesBgmTask::class.java) { task ->
            task.description = "Copy the resolved music-library tracks next to the composition (sha256 skip)"
            task.group = "hyperframes"
            task.musicLibraryFiles.from(
                extension.music.libraryFile
                    .map { listOf(it) }
                    .orElse(emptyList()),
            )
            task.audioDir.set(extension.music.audioDir)
            task.compositionHtml.from(extension.outputDir.file("index.html"))
            task.assetsDir.set(extension.outputDir.dir("assets/audio"))
            task.strict.set(extension.music.strict)
        }
        target.tasks.named("resolveHyperframesBgm") { it.dependsOn("generateHyperframesHtml") }

        // Tâche : rendu MP4 via HyperFrames CLI (ProcessBuilder → node <cliScript> render)
        target.tasks.register("renderHyperframes", RenderHyperframesTask::class.java) { task ->
            task.description = "Render HyperFrames HTML to MP4 via the HyperFrames CLI (node <cliScript> render)"
            task.group = "hyperframes"
            task.outputDir.set(extension.outputDir)
            task.outputName.set(extension.outputName)
            task.renderTimeoutMs.set(extension.renderTimeoutMs)
            task.width.set(extension.width)
            task.height.set(extension.height)
            task.ffprobeExecutable.set(extension.ffprobeExecutable)
            extension.cliScript.finalizeValueOnRead()
            task.cliScript.set(extension.cliScript)
            extension.nodeExecutable.finalizeValueOnRead()
            task.nodeExecutable.set(extension.nodeExecutable)
        }

        // Tâche : collect retrieve context for N3 runner integration
        target.tasks.register("collectHyperframesRetrieve", CollectHyperframesRetrieveTask::class.java) { task ->
            task.description = "Collect HyperFrames rendered video metadata for N3 runner integration"
            task.group = "collect"
            task.outputFile.set(target.layout.buildDirectory.file("hyperframes/composite-context.json"))
            // S-022 (dogfooding) — report the *plugin* version (jar manifest), not the
            // consumer project's version (which is `unspecified` on a typical consumer).
            task.pluginVersion.set(HyperframesVersion.value)
            task.pronunciationDomain.set(extension.pronunciationDomain)
            task.ffprobeExecutable.set(extension.ffprobeExecutable)
            task.strict.set(extension.strict)
        }

        // D-F (S-017) — pipeline ordering: generate → resolve bgm → render → collect.
        // `mustRunAfter` (not `dependsOn`) orders the tasks when they are all in
        // the graph without forcing the expensive render on a plain collect.
        // `renderHyperframes` declares the whole output directory (which holds the
        // narration takes and `index.html`) as its output: without an ordering,
        // a build running narration and render together fails Gradle's
        // implicit-dependency validation. Narration never needs the MP4.
        target.tasks.named("renderHyperframes") {
            it.mustRunAfter("generateHyperframesHtml", "resolveHyperframesBgm", "generateHyperframesNarration")
        }
        target.tasks.named("collectHyperframesRetrieve") { it.mustRunAfter("renderHyperframes") }

        // VK-4 US-4d — narration synthesis through the shared N1 TextToSpeech
        // port (second consumer of the engine-neutral narration contract).
        target.tasks.register("generateHyperframesNarration", GenerateHyperframesNarrationTask::class.java) { task ->
            task.description = "Synthesize narration audio from the enriched HTML via the shared TextToSpeech port"
            task.group = "hyperframes"
            task.htmlDir.set(extension.outputDir)
            task.outputDir.set(target.layout.buildDirectory.dir("hyperframes/narration"))
            task.ttsExecutable.set(extension.ttsExecutable)
            task.ttsVoice.set(extension.ttsVoice)
            task.ttsProvider.set(extension.ttsProvider)
            task.ttsLanguage.set(extension.ttsLanguage)
            task.piperExecutable.set(extension.piperExecutable)
            task.elevenLabsApiKey.set(extension.elevenLabsApiKey)
            task.elevenLabsVoiceId.set(extension.elevenLabsVoiceId)
            task.elevenLabsModel.set(extension.elevenLabsModel)
            task.elevenLabsOutputFormat.set(extension.elevenLabsOutputFormat)
            task.openAiApiKey.set(extension.openAiApiKey)
            task.openAiVoice.set(extension.openAiVoice)
            task.openAiModel.set(extension.openAiModel)
            task.fishAudioApiKey.set(extension.fishAudioApiKey)
            task.fishAudioVoiceId.set(extension.fishAudioVoiceId)
            task.fishAudioModel.set(extension.fishAudioModel)
            task.fishAudioTemperature.set(extension.fishAudioTemperature)
            task.fishAudioTopP.set(extension.fishAudioTopP)
            task.edgeTtsExecutable.set(extension.edgeTtsExecutable)
            task.edgeTtsVoice.set(extension.edgeTtsVoice)
            task.edgeTtsRate.set(extension.edgeTtsRate)
            task.voiceQualityEnabled.set(extension.voiceQualityEnabled)
            task.narrationForce.set(extension.narrationForce)
            task.ffmpegExecutable.set(extension.ffmpegExecutable)
        }
        target.tasks.named("generateHyperframesNarration") { it.mustRunAfter("generateHyperframesHtml") }

        // HF-SPEAKER-NOTES US-5 — mux the synthesized takes over the rendered
        // MP4, aligned on the scene timeline (opt-in: never in the default
        // pipeline; ordered after the render and the narration).
        target.tasks.register("muxHyperframesNarration", MuxHyperframesNarrationTask::class.java) { task ->
            task.description = "Mux the speaker-note narration over the rendered MP4, aligned on the scene timeline"
            task.group = "hyperframes"
            task.renderDir.set(extension.outputDir)
            task.htmlDir.set(extension.outputDir)
            // A file tree (not the directory itself): the task needs the
            // `narration-<n>.wav` files, not their parent.
            task.narrationFiles.from(
                target.fileTree(target.layout.buildDirectory.dir("hyperframes/narration")).matching { it.include("*.wav") },
            )
            task.outputDir.set(target.layout.buildDirectory.dir("hyperframes/narration-mux"))
            task.outputName.set(extension.outputName)
            task.ffmpegExecutable.set(extension.ffmpegExecutable)
            task.strict.set(extension.strict)
            task.timeoutMillis.convention(300_000L)
        }
        target.tasks.named("muxHyperframesNarration") {
            it.mustRunAfter("generateHyperframesHtml", "generateHyperframesNarration", "renderHyperframes")
        }

        // VK-4 US-4b→c — post-production (burn-in + audio post) on the rendered
        // MP4 through the shared SubtitleBurnIn / AudioPostProduction ports.
        target.tasks.register("postProcessHyperframes", PostProcessHyperframesTask::class.java) { task ->
            task.description = "Apply subtitle burn-in and audio post-production to the rendered MP4 (shared N1 ports)"
            task.group = "hyperframes"
            task.renderDir.set(extension.outputDir)
            task.outputDir.set(target.layout.buildDirectory.dir("hyperframes/post"))
            task.outputName.set(extension.outputName)
            task.subtitleFile.set(extension.subtitleFile)
            task.audioPostEnabled.set(extension.audioPostEnabled)
            task.bgmFile.set(extension.bgmFile)
            task.bgmLevelDb.set(extension.bgmLevelDb)
            task.loudnessTargetLufs.set(extension.loudnessTargetLufs)
            task.duckingEnabled.set(extension.duckingEnabled)
            task.ffmpegExecutable.set(extension.ffmpegExecutable)
        }
        target.tasks.named("postProcessHyperframes") { it.mustRunAfter("renderHyperframes") }

        // D-F (S-017) — lifecycle task running the whole pipeline in order.
        target.tasks.register("hyperframesPipeline") { task ->
            task.description = "Run the full HyperFrames pipeline: AsciiDoc → HTML → MP4 → N3 metadata"
            task.group = "hyperframes"
            task.dependsOn("generateHyperframesHtml", "resolveHyperframesBgm", "renderHyperframes", "collectHyperframesRetrieve")
            // A-5 — narration joins the pipeline only when opted in (`narration.enabled`
            // / `hyperframes { narrationEnabled = true }`); the task stays independently
            // invocable and is never forced.
            if (extension.narrationEnabled.get()) {
                task.dependsOn("generateHyperframesNarration")
            }
        }

        // HF-YOUTUBE-PUBLISH US-2 — publish the rendered MP4 to the platform
        // (YouTube) through the shared N1 VideoPublisher port. Opt-in: a no-op
        // unless `publish.enabled = true`.
        target.tasks.register("publishHyperframesToYouTube", PublishHyperframesToYouTubeTask::class.java) { task ->
            task.description = "Publish the rendered MP4 to the configured platform (YouTube OAuth 2.0; opt-in)"
            task.group = "deploy"
            task.videoFiles.from(extension.outputDir.file(extension.outputName.map { "$it.mp4" }))
            task.outputDir.set(target.layout.buildDirectory.dir("hyperframes/publish"))
            task.publishEnabled.set(extension.publishEnabled)
            task.platform.set(extension.publishPlatform)
            task.credentialsFile.set(extension.publishCredentialsFile)
            task.title.set(extension.publishTitle)
            task.publishDescription.set(extension.publishDescription)
            task.descriptionHeader.set(extension.publishDescriptionHeader)
            task.tags.set(extension.publishTags)
            task.hashtags.set(extension.publishHashtags)
            task.links.set(extension.publishLinks)
            task.nextVideo.set(extension.publishNextVideo)
            task.previousVideo.set(extension.publishPreviousVideo)
            task.thumbnailFile.set(extension.publishThumbnailFile)
            task.visibility.set(extension.publishVisibility)
            task.categoryId.set(extension.publishCategoryId)
            task.languageCode.set(extension.publishLanguageCode)
            task.madeForKids.set(extension.publishMadeForKids)
            task.publishAt.set(extension.publishAt)
            task.chapters.set(extension.publishChapters)
            task.strict.set(extension.publishStrict)
            // HF-MUSIC-LIBRARY US-7 — credit the cc-by tracks actually used.
            task.musicLibraryFiles.from(
                extension.music.libraryFile
                    .map { listOf(it) }
                    .orElse(emptyList()),
            )
            task.compositionHtml.from(extension.outputDir.file("index.html"))
        }
        target.tasks.named("publishHyperframesToYouTube") { it.mustRunAfter("renderHyperframes") }
    }
}
