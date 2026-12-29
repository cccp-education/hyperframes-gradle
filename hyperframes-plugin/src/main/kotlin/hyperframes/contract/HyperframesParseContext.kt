package hyperframes.contract

/**
 * N3 contract — context exported by hyperframes-gradle for runner-gradle.
 *
 * Single source of truth for the `metadata.json` format exchanged between
 * the N2 plugin (hyperframes) and the N3 orchestrator (runner).
 *
 * @property plugin id of the emitting plugin (always "hyperframes-gradle")
 * @property version version of the emitting plugin
 * @property engine producing engine identity (US-2, S-019) — matches the neutral
 *        `VideoEngine.name()` (`"hyperframes"`).
 * @property output descriptor of the produced MP4 video
 * @property source descriptor of the original AsciiDoc document
 * @property segments neutral-model view of the document (US-2, S-019): one entry per
 *        composition boundary. A whole-document engine has no narration/scene segments.
 * @property pronunciation optional descriptor of the TTS pronunciation dictionary
 * @property speakerNotes HF-SPEAKER-NOTES — the scenes that speak (empty when
 *        the document authors no `[NOTE.speaker]`; additive field)
 * @property renderedAt ISO-8601 render timestamp
 * @property renderDurationMs render duration in milliseconds
 */
public data class HyperframesParseContext(
    val plugin: String = "hyperframes-gradle",
    val version: String,
    val engine: String = ENGINE,
    val output: HyperframesVideoOutput,
    val source: HyperframesAsciidocSource,
    val segments: List<HyperframesSegment> = emptyList(),
    val pronunciation: HyperframesPronunciationContext? = null,
    val speakerNotes: List<HyperframesSpeakerNoteContext> = emptyList(),
    val renderedAt: String,
    val renderDurationMs: Long,
) {
    public companion object {
        public const val PLUGIN_ID: String = "hyperframes-gradle"

        /** US-2 (S-019) — neutral engine identity (matches `VideoEngine.name()`). */
        public const val ENGINE: String = "hyperframes"
    }
}

/**
 * US-2 (S-019) — neutral-model segment exposing a whole-document composition
 * boundary. HyperFrames produces a single continuous render; the neutral model
 * still needs addressable units, so each composition becomes one segment.
 *
 * @property index zero-based ordered index
 * @property id the composition id (from `data-composition-id`)
 */
public data class HyperframesSegment(
    val index: Int,
    val id: String,
)

/**
 * Descriptor of the produced MP4 video rendered by HyperFrames.
 *
 * @property video MP4 file name (relative to outputDir)
 * @property path absolute path of the MP4 file
 * @property sizeBytes file size in bytes
 * @property durationSeconds duration in seconds (0.0 if unknown)
 * @property width width in pixels
 * @property height height in pixels
 * @property fps frames per second
 * @property codec video codec (default "h264")
 */
public data class HyperframesVideoOutput(
    val video: String,
    val path: String,
    val sizeBytes: Long,
    val durationSeconds: Double,
    val width: Int,
    val height: Int,
    val fps: Int,
    val codec: String = "h264",
)

/**
 * Descriptor of the original AsciiDoc source document.
 *
 * @property asciidoc name of the source AsciiDoc file
 * @property compositions list of detected composition ids
 * @property tracks number of detected tracks
 */
public data class HyperframesAsciidocSource(
    val asciidoc: String,
    val compositions: List<String>,
    val tracks: Int,
)

/**
 * HF-7f — Descriptor of the TTS pronunciation dictionary embedded in the N3
 * metadata.json for traceability and audit.
 *
 * @property domain the domain dictionary name if any (e.g. "video-fr"), or null
 * @property hintsCount number of hints in the dictionary
 * @property hints list of pronunciation hints
 */
public data class HyperframesPronunciationContext(
    val domain: String? = null,
    val hintsCount: Int,
    val hints: List<HyperframesPronunciationEntry>,
)

/**
 * One pronunciation hint entry in the N3 metadata.json.
 *
 * @property word the word to correct (normalized lowercase)
 * @property phonetic the phonetic approximation the TTS should speak
 * @property language optional language tag for disambiguation
 */
public data class HyperframesPronunciationEntry(
    val word: String,
    val phonetic: String,
    val language: String? = null,
)

/**
 * HF-SPEAKER-NOTES US-6 — one scene that carries a speaker note, exposed in the
 * N3 metadata.json so the augmented context knows which scenes speak.
 *
 * @property sceneId the composition id of the speaking scene
 * @property title the title of the enclosing section
 */
public data class HyperframesSpeakerNoteContext(
    val sceneId: String,
    val title: String,
)
