package hyperframes.publish

import com.fasterxml.jackson.databind.ObjectMapper
import hyperframes.sound.MusicAssetPlanner
import hyperframes.sound.MusicAttribution
import hyperframes.sound.MusicLibraryManifestLoader
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import video.kernel.publish.ChapterLineParser
import video.kernel.publish.VideoDescriptionComposer
import video.kernel.publish.VideoLink
import video.kernel.publish.VideoLinks
import video.kernel.publish.VideoPublication
import video.kernel.publish.VideoPublicationResult
import video.kernel.publish.VideoPublicationValidator
import video.kernel.publish.VideoVisibility
import java.io.File

/**
 * `publishHyperframesToYouTube` — publishes the rendered MP4 to the configured
 * YouTube channel via the shared N1 [video.kernel.publish.VideoPublisher] port
 * (HF-YOUTUBE-PUBLISH US-2).
 *
 * Opt-in (`publish.enabled = false` by default): the task is a no-op unless
 * publishing is explicitly enabled. The description is assembled by the neutral
 * [VideoDescriptionComposer] (chapters + links + hashtags), the publication is
 * validated by [VideoPublicationValidator] **before** any network call, then
 * handed to the publisher resolved by [HyperframesPublisherResolver].
 *
 * Economy of ink / fail-soft (AGENT.adoc): a degraded publisher (disabled,
 * credentials absent) never fails the build; `strict = true` promotes a
 * validation failure or an API refusal to a build failure.
 *
 * Writes `publication.json` (outcome + reasons) into [outputDir] for N3
 * traceability.
 */
@DisableCachingByDefault(because = "Publishes over the network (side effect): never cacheable")
public abstract class PublishHyperframesToYouTubeTask : DefaultTask() {
    /** The rendered MP4 to publish. Tolerant: a missing file degrades, never fails validation. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val videoFiles: ConfigurableFileCollection

    /** Report directory (receives `publication.json`). */
    @get:OutputDirectory
    public abstract val outputDir: DirectoryProperty

    @get:Input
    public abstract val publishEnabled: Property<Boolean>

    @get:Input
    public abstract val platform: Property<String>

    @get:Input
    public abstract val credentialsFile: Property<String>

    @get:Input
    @get:Optional
    public abstract val title: Property<String>

    @get:Input
    @get:Optional
    public abstract val publishDescription: Property<String>

    @get:Input
    @get:Optional
    public abstract val descriptionHeader: Property<String>

    @get:Input
    public abstract val tags: ListProperty<String>

    @get:Input
    public abstract val hashtags: ListProperty<String>

    /** Identity links as `Label=url` entries. */
    @get:Input
    public abstract val links: ListProperty<String>

    @get:Input
    @get:Optional
    public abstract val nextVideo: Property<String>

    @get:Input
    @get:Optional
    public abstract val previousVideo: Property<String>

    @get:Input
    @get:Optional
    public abstract val thumbnailFile: Property<String>

    @get:Input
    @get:Optional
    public abstract val visibility: Property<String>

    @get:Input
    @get:Optional
    public abstract val categoryId: Property<String>

    @get:Input
    @get:Optional
    public abstract val languageCode: Property<String>

    @get:Input
    public abstract val madeForKids: Property<Boolean>

    @get:Input
    @get:Optional
    public abstract val publishAt: Property<String>

    /** Chapter lines (`M:SS Title`) rendered into the description timeline. */
    @get:Input
    public abstract val chapters: ListProperty<String>

    @get:Input
    public abstract val strict: Property<Boolean>

    // ── HF-MUSIC-LIBRARY US-7 — music credits (licence compliance) ───────────

    /** `music-library.json`; an unset library means credits cannot be verified. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val musicLibraryFiles: ConfigurableFileCollection

    /** The composition HTML: the `<audio data-track-id>` clips prove which tracks are used. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val compositionHtml: ConfigurableFileCollection

    private val mapper = ObjectMapper()

    @TaskAction
    public fun publish() {
        val outDir = outputDir.asFile.get().apply { mkdirs() }
        val reportFile = File(outDir, "publication.json")

        if (!publishEnabled.get()) {
            logger.lifecycle("publishHyperframesToYouTube: disabled (publish.enabled=false) — skipping")
            writeReport(reportFile, skipped = true, reason = "publication disabled", url = null)
            return
        }

        val video =
            videoFiles.files.firstOrNull { it.extension.equals("mp4", ignoreCase = true) }
                ?: videoFiles.files.firstOrNull()
        val base = buildPublication(video)
        val composition = compositionHtml.files.firstOrNull { it.isFile }
        val requests = composition?.readText()?.let(MusicAssetPlanner::requests).orEmpty()
        val library =
            musicLibraryFiles.files
                .filter { it.isFile }
                .minByOrNull { it.path }
                ?.let(MusicLibraryManifestLoader::load)
        val credits =
            when {
                requests.isEmpty() -> emptyList()
                library == null -> {
                    logger.warn(
                        "publishHyperframesToYouTube: the composition uses library music but no music library " +
                            "is configured — credits cannot be verified (set music.libraryFile)",
                    )
                    emptyList()
                }
                else -> MusicAttribution.lines(requests, library)
            }
        credits.forEach { logger.lifecycle("publishHyperframesToYouTube: music credit — $it") }
        val description =
            MusicAttribution.append(
                VideoDescriptionComposer.compose(base, descriptionHeader.orNull.orEmpty()),
                credits,
            )
        val publication = base.copy(description = description)

        val validation = VideoPublicationValidator.validate(publication)
        if (!validation.valid) {
            val message = "publication invalid: ${validation.reasons.joinToString("; ")}"
            writeReport(reportFile, skipped = false, reason = message, url = null, description = description)
            if (strict.get()) throw GradleException("publishHyperframesToYouTube: $message")
            logger.warn("publishHyperframesToYouTube: $message")
            return
        }

        val publisher =
            HyperframesPublisherResolver.resolve(
                enabled = true,
                platform = platform.get(),
                credentialsFile = File(credentialsFile.get()),
                onLog = { logger.lifecycle("publishHyperframesToYouTube: $it") },
            )

        when (val result = publisher.publish(publication)) {
            is VideoPublicationResult.Published -> {
                logger.lifecycle("publishHyperframesToYouTube: published ${result.url}")
                writeReport(reportFile, skipped = false, reason = "published", url = result.url, videoId = result.videoId, description = description)
            }
            is VideoPublicationResult.Degraded -> {
                logger.warn("publishHyperframesToYouTube: degraded — ${result.reason}")
                writeReport(reportFile, skipped = true, reason = result.reason, url = null, description = description)
            }
            is VideoPublicationResult.Failed -> {
                writeReport(reportFile, skipped = false, reason = result.reason, url = null, description = description)
                if (strict.get()) throw GradleException("publishHyperframesToYouTube: ${result.reason}")
                logger.warn("publishHyperframesToYouTube: failed — ${result.reason}")
            }
        }
    }

    private fun buildPublication(video: File?): VideoPublication {
        val thumbnail =
            thumbnailFile.orNull
                ?.takeIf { it.isNotBlank() }
                ?.let(::File)
                ?.takeIf { it.exists() }
        return VideoPublication(
            videoFile = video ?: File(""),
            title = title.orNull.orEmpty(),
            description = publishDescription.orNull.orEmpty(),
            tags = tags.getOrElse(emptyList()),
            hashtags = hashtags.getOrElse(emptyList()),
            chapters = ChapterLineParser.parse(chapters.getOrElse(emptyList())),
            links =
                VideoLinks(
                    entries = links.getOrElse(emptyList()).mapNotNull(::parseLink),
                    nextVideo = nextVideo.orNull.orEmpty(),
                    previousVideo = previousVideo.orNull.orEmpty(),
                ),
            visibility = parseVisibility(visibility.orNull),
            categoryId = categoryId.orNull.orEmpty(),
            languageCode = languageCode.orNull.orEmpty(),
            madeForKids = madeForKids.get(),
            thumbnailFile = thumbnail,
            publishAt = publishAt.orNull?.takeIf { it.isNotBlank() },
        )
    }

    private fun parseLink(raw: String): VideoLink? {
        val separator = raw.indexOf('=')
        if (separator <= 0) return null
        val label = raw.substring(0, separator).trim()
        val url = raw.substring(separator + 1).trim()
        if (label.isEmpty() || url.isEmpty()) return null
        return VideoLink(label, url)
    }

    private fun parseVisibility(value: String?): VideoVisibility =
        when (value?.trim()?.lowercase()) {
            "public" -> VideoVisibility.PUBLIC
            "unlisted" -> VideoVisibility.UNLISTED
            else -> VideoVisibility.PRIVATE
        }

    private fun writeReport(
        file: File,
        skipped: Boolean,
        reason: String,
        url: String?,
        videoId: String? = null,
        description: String? = null,
    ) {
        val node = mapper.createObjectNode()
        node.put("skipped", skipped)
        node.put("reason", reason)
        url?.let { node.put("url", it) }
        videoId?.let { node.put("videoId", it) }
        description?.takeIf { it.isNotBlank() }?.let { node.put("description", it) }
        file.writeText(mapper.writerWithDefaultPrettyPrinter().writeValueAsString(node))
    }
}
