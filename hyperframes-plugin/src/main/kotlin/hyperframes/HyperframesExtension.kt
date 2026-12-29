package hyperframes

import hyperframes.chrome.TypographyConfig
import org.gradle.api.Action
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional

/**
 * DSL d'extension [hyperframes] pour configure le pipeline HyperFrames.
 *
 * Propriétés configurables dans le bloc `hyperframes { }` du build.gradle.kts.
 */
public abstract class HyperframesExtension {
    /**
     * HF-MUSIC-LIBRARY US-4 — bibliothèque musicale (producteur newpipe) et
     * ambiance de repli : `hyperframes { music { … } }`.
     *
     * Attaché par le plugin (`objects.newInstance`) : l'extension ne porte que
     * le DSL, jamais d'I/O.
     */
    public lateinit var music: MusicExtension
        internal set

    /** DSL sugar: `music { libraryFile.set(…) }` (Kotlin and Groovy DSL). */
    public fun music(action: Action<MusicExtension>): MusicExtension = music.also(action::execute)

    /** Répertoire contenant le ou les fichiers AsciiDoc source */
    @get:InputDirectory
    public abstract val inputDir: DirectoryProperty

    /**
     * Répertoire de sortie pour le HTML intermédiaire, le MP4 final et les
     * artefacts de post-production.
     *
     * D-A (S-017) — cette propriété était annotée `@InputDirectory` par erreur
     * (elle décrit une **sortie**). Les annotations Gradle d'entrée/sortie de
     * tâche appartiennent aux **tâches**, jamais à l'extension : S-026 retire
     * l'annotation `@OutputDirectory` posée en S-017, car la consommer comme
     * entrée d'une tâche provoque l'erreur « property … declared as an output
     * property of extension … but does not have a task associated with it ».
     * L'intention (ce chemin est une sortie de pipeline) reste documentée ici.
     */
    public abstract val outputDir: DirectoryProperty

    /** Largeur de la vidéo en pixels (défaut : 1920) */
    @get:Input
    public abstract val width: Property<Int>

    /** Hauteur de la vidéo en pixels (défaut : 1080) */
    @get:Input
    public abstract val height: Property<Int>

    /** Images par seconde (défaut : 30) */
    @get:Input
    public abstract val fps: Property<Int>

    /** Nom du fichier de sortie sans extension (défaut : "output") */
    @get:Input
    public abstract val outputName: Property<String>

    /**
     * HF-ASCIIDOC-KERNEL (HF-AK-1) — engine that reads the source document.
     *
     * `asciidoctorj` (default, reference engine) or `asciidoc-kmp` (opt-in;
     * `-Pasciidoc.engine=kmp`). The renderer stays AsciidoctorJ: only the
     * neutral model used by the source readers changes.
     */
    @get:Input
    public abstract val asciidocEngine: Property<String>

    /** Timeout du rendu vidéo en millisecondes (défaut : 300000 = 5 min) */
    @get:Input
    public abstract val renderTimeoutMs: Property<Long>

    /** Chemin vers le script CLI HyperFrames (ex: node_modules/.bin/hyperframes) */
    @get:Input
    @get:Optional
    public abstract val cliScript: Property<String>

    /**
     * Chemin vers l'exécutable Node.js (utilisé en test pour bypasser
     * le download du plugin Gradle Node). Si non défini, résolu
     * automatiquement depuis `NodeExtension`.
     */
    @get:Input
    @get:Optional
    public abstract val nodeExecutable: Property<String>

    /**
     * HF-7 evolution — optional pre-built pronunciation domain loaded from
     * classpath resources (`domain/<name>.json`).
     *
     * Built-in domains cover generic video-content vocabulary:
     * - `video-fr` — French video production vocabulary
     * - `video-en` — English video production vocabulary
     *
     * When set, the domain is merged with author hints (pronunciation
     * blocks + inline hints) so that author hints override domain hints
     * on conflict (word + language). Domain-only words are injected as
     * the baseline dictionary — the whole point of the configuration.
     *
     * The plugin is a generic public OSS artefact: domain dictionaries
     * cover video vocabulary only. A consumer project with a private
     * business vocabulary injects its own dictionary via a custom domain
     * file rather than embedding it in the plugin.
     */
    @get:Input
    @get:Optional
    public abstract val pronunciationDomain: Property<String>

    /**
     * D-C (S-017) — chemin vers l'exécutable `ffprobe` utilisé pour mesurer la
     * durée réelle du MP4 produit (descripteur d'issue N3 `durationSeconds`).
     * Défaut : `ffprobe` résolu sur le `PATH`. Absent → dégradation silencieuse
     * (`durationSeconds = 0.0`), jamais un échec de build.
     */
    @get:Input
    @get:Optional
    public abstract val ffprobeExecutable: Property<String>

    /**
     * D-F (S-017) — `strict` transforme les dégradations silencieuses en échec.
     * Par défaut `false` (dégradé, backward-compatible). Quand `true`, une
     * collecte sans artefacts rendus (MP4/HTML) échoue la tâche au lieu de
     * seulement journaliser.
     */
    @get:Input
    public abstract val strict: Property<Boolean>

    /**
     * VK-4 US-4c — optional subtitle file (SRT/VTT) burned into the rendered MP4
     * by `postProcessHyperframes` through the shared `SubtitleBurnIn` port.
     */
    @get:Input
    @get:Optional
    public abstract val subtitleFile: Property<String>

    /** VK-4 US-4b — enable audio post-production in `postProcessHyperframes`. */
    @get:Input
    public abstract val audioPostEnabled: Property<Boolean>

    /** Optional background-music file mixed under the voice track. */
    @get:Input
    @get:Optional
    public abstract val bgmFile: Property<String>

    /** Background-music level under the voice, in dB (default `-18.0`). */
    @get:Input
    public abstract val bgmLevelDb: Property<Double>

    /** Target loudness for normalization, in LUFS (default `-16.0`). */
    @get:Input
    public abstract val loudnessTargetLufs: Property<Double>

    /** Lower the background bed while the voice speaks. */
    @get:Input
    public abstract val duckingEnabled: Property<Boolean>

    /** Optional `ffmpeg` executable for post-production (default: PATH). */
    @get:Input
    @get:Optional
    public abstract val ffmpegExecutable: Property<String>

    /** VK-4 US-4d — optional TTS executable for narration (default: `espeak`). */
    @get:Input
    @get:Optional
    public abstract val ttsExecutable: Property<String>

    /** Optional narration voice (e.g. `fr`, `en`); blank = engine default. */
    @get:Input
    @get:Optional
    public abstract val ttsVoice: Property<String>

    /** A-5 — narration engine: `espeak` (default) / `piper` / `auto` (catalog selection) / `elevenlabs` / `openai` / `fish` / `edge`. */
    @get:Input
    public abstract val ttsProvider: Property<String>

    /** A-5 — language code used to pick the voice from the catalog (default blank). */
    @get:Input
    @get:Optional
    public abstract val ttsLanguage: Property<String>

    /** A-5 — Piper executable (default `piper`), resolved on the `PATH`. */
    @get:Input
    @get:Optional
    public abstract val piperExecutable: Property<String>

    /** A-5 — run narration synthesis as part of `hyperframesPipeline` (opt-in). */
    @get:Input
    public abstract val narrationEnabled: Property<Boolean>

    /** C-3 — run the narration quality gate (SNR) on the produced takes (opt-in). */
    @get:Input
    public abstract val voiceQualityEnabled: Property<Boolean>

    /** Regenerate every narration take, including sidecar-less takes from an older plugin version (one-shot migration). */
    @get:Input
    public abstract val narrationForce: Property<Boolean>

    /** B — ElevenLabs API key (secret: env / git-ignored; never logged or cached). */
    @get:Internal
    public abstract val elevenLabsApiKey: Property<String>

    /** B — ElevenLabs voice id (used by the `elevenlabs` narration provider). */
    @get:Input
    @get:Optional
    public abstract val elevenLabsVoiceId: Property<String>

    /** B — ElevenLabs model id (default `eleven_multilingual_v2`). */
    @get:Input
    @get:Optional
    public abstract val elevenLabsModel: Property<String>

    /** B — ElevenLabs `output_format` (default `wav_44100`; WAV 44.1 kHz needs the Pro tier). */
    @get:Input
    @get:Optional
    public abstract val elevenLabsOutputFormat: Property<String>

    /** B-3 — OpenAI API key (secret: env / git-ignored; never logged or cached). */
    @get:Internal
    public abstract val openAiApiKey: Property<String>

    /** B-3 — OpenAI TTS voice (used by the `openai` narration provider, default `alloy`). */
    @get:Input
    @get:Optional
    public abstract val openAiVoice: Property<String>

    /** B-3 — OpenAI TTS model id (default `gpt-4o-mini-tts`). */
    @get:Input
    @get:Optional
    public abstract val openAiModel: Property<String>

    /** Fish Audio API key (secret: env / git-ignored; never logged or cached). */
    @get:Internal
    public abstract val fishAudioApiKey: Property<String>

    /** Fish Audio voice model id (`reference_id`, e.g. a cloned voice); blank = default voice. */
    @get:Input
    @get:Optional
    public abstract val fishAudioVoiceId: Property<String>

    /** Fish Audio model (default `speech-1.6`). */
    @get:Input
    @get:Optional
    public abstract val fishAudioModel: Property<String>

    /** Fish Audio sampling temperature (optional). */
    @get:Input
    @get:Optional
    public abstract val fishAudioTemperature: Property<Double>

    /** Fish Audio nucleus sampling `top_p` (optional). */
    @get:Input
    @get:Optional
    public abstract val fishAudioTopP: Property<Double>

    /** `edge-tts` executable (default `edge-tts`, resolved on the `PATH`). */
    @get:Input
    @get:Optional
    public abstract val edgeTtsExecutable: Property<String>

    /** `edge-tts` voice (default `fr-FR-DeniseNeural`). */
    @get:Input
    @get:Optional
    public abstract val edgeTtsVoice: Property<String>

    /** `edge-tts` speaking rate, e.g. `+5%` (optional). */
    @get:Input
    @get:Optional
    public abstract val edgeTtsRate: Property<String>

    // ── HF-DEMO-QUALITY US-4 — studio chrome + typography ─────────────────────

    /** Enable the studio chrome on every scene (default `false`, backward compatible). */
    @get:Input
    public abstract val chromeEnabled: Property<Boolean>

    /** Render the per-scene `HH:MM:SS:FF` timecode (default `true`). */
    @get:Input
    public abstract val chromeTimecode: Property<Boolean>

    /** Render the four corner registration marks (default `true`). */
    @get:Input
    public abstract val chromeCornerMarks: Property<Boolean>

    /** Render the global bottom progress bar (default `true`). */
    @get:Input
    public abstract val chromeProgressBar: Property<Boolean>

    /** Optional programme label displayed before the scene counter. */
    @get:Input
    @get:Optional
    public abstract val chromeLabel: Property<String>

    /** CSS font stack used for display headings (default: League Gothic stack). */
    @get:Input
    public abstract val displayFont: Property<String>

    /** CSS font stack used for code, captions and chrome (default: IBM Plex Mono stack). */
    @get:Input
    public abstract val monoFont: Property<String>

    /**
     * Enable choreographed per-scene entrances (default `false`): content atoms
     * are hidden at load and revealed with a deterministic stagger (US-5).
     */
    @get:Input
    public abstract val entrancesEnabled: Property<Boolean>

    // ── HF-YOUTUBE-PUBLISH US-2 — publish block (opt-in) ──────────────────────

    /** Enable publication to the platform (default `false` — backward compatible). */
    @get:Input
    public abstract val publishEnabled: Property<Boolean>

    /**
     * Target platform (default `youtube`).
     *
     * `mock` selects an offline publisher (no network, deterministic published
     * outcome) for dogfooding the publish pipeline while the real upload is
     * frozen (HF-YOUTUBE-PUBLISH US-4b stand-in).
     */
    @get:Input
    @get:Optional
    public abstract val publishPlatform: Property<String>

    /** Credentials file, gitignored (default `youtube.yaml`). */
    @get:Input
    @get:Optional
    public abstract val publishCredentialsFile: Property<String>

    /** Video title (≤ 100 characters). */
    @get:Input
    @get:Optional
    public abstract val publishTitle: Property<String>

    /** Base description body (before chapters/links/hashtags are appended). */
    @get:Input
    @get:Optional
    public abstract val publishDescription: Property<String>

    /** Description header line prepended by the composer. */
    @get:Input
    @get:Optional
    public abstract val publishDescriptionHeader: Property<String>

    /** Keyword tags. */
    @get:Input
    public abstract val publishTags: ListProperty<String>

    /** Hashtags rendered in the description. */
    @get:Input
    public abstract val publishHashtags: ListProperty<String>

    /** Identity links as `Label=url` entries. */
    @get:Input
    public abstract val publishLinks: ListProperty<String>

    /** URL of the next video in the series. */
    @get:Input
    @get:Optional
    public abstract val publishNextVideo: Property<String>

    /** URL of the previous video in the series. */
    @get:Input
    @get:Optional
    public abstract val publishPreviousVideo: Property<String>

    /** Optional thumbnail image file path. */
    @get:Input
    @get:Optional
    public abstract val publishThumbnailFile: Property<String>

    /** Visibility: `private` (default), `unlisted` or `public`. */
    @get:Input
    @get:Optional
    public abstract val publishVisibility: Property<String>

    /** Platform category id (e.g. `27` = Education). */
    @get:Input
    @get:Optional
    public abstract val publishCategoryId: Property<String>

    /** BCP-47 language tag (e.g. `fr`). */
    @get:Input
    @get:Optional
    public abstract val publishLanguageCode: Property<String>

    /** Declared made-for-kids audience flag. */
    @get:Input
    public abstract val publishMadeForKids: Property<Boolean>

    /** Optional ISO-8601 instant to schedule the publication. */
    @get:Input
    @get:Optional
    public abstract val publishAt: Property<String>

    /** Chapter lines (`M:SS Title`) rendered into the description timeline. */
    @get:Input
    public abstract val publishChapters: ListProperty<String>

    /** Promote a validation failure or API refusal to a build failure. */
    @get:Input
    public abstract val publishStrict: Property<Boolean>

    init {
        width.convention(1920)
        height.convention(1080)
        fps.convention(30)
        outputName.convention("output")
        asciidocEngine.convention(hyperframes.reader.AsciiDocReaders.DEFAULT_ENGINE_ID)
        renderTimeoutMs.convention(300_000L)
        strict.convention(false)
        audioPostEnabled.convention(false)
        bgmLevelDb.convention(-18.0)
        loudnessTargetLufs.convention(-16.0)
        duckingEnabled.convention(false)
        ttsProvider.convention("espeak")
        narrationEnabled.convention(false)
        voiceQualityEnabled.convention(false)
        narrationForce.convention(false)
        elevenLabsModel.convention("eleven_multilingual_v2")
        elevenLabsOutputFormat.convention("wav_44100")
        openAiModel.convention("gpt-4o-mini-tts")
        openAiVoice.convention("alloy")
        chromeEnabled.convention(false)
        chromeTimecode.convention(true)
        chromeCornerMarks.convention(true)
        chromeProgressBar.convention(true)
        displayFont.convention(TypographyConfig.DEFAULT_DISPLAY_FONT)
        monoFont.convention(TypographyConfig.DEFAULT_MONO_FONT)
        entrancesEnabled.convention(false)
        publishEnabled.convention(false)
        publishPlatform.convention("youtube")
        publishCredentialsFile.convention("youtube.yaml")
        publishMadeForKids.convention(false)
        publishStrict.convention(false)
    }
}
