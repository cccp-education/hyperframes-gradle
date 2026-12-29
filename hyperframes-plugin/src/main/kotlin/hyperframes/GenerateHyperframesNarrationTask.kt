package hyperframes

import hyperframes.post.AudioEnvelopeProbe
import hyperframes.post.EdgeTextToSpeech
import hyperframes.post.ElevenLabsTextToSpeech
import hyperframes.post.EspeakTextToSpeech
import hyperframes.post.FishAudioTextToSpeech
import hyperframes.post.NarrationSilenceCheck
import hyperframes.post.NarrationTakeCache
import hyperframes.post.NarrationTrackExtractor
import hyperframes.post.OpenAiTextToSpeech
import hyperframes.post.PiperTextToSpeech
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import video.kernel.TextToSpeech
import video.kernel.voice.SnrEstimator
import video.kernel.voice.VoiceMapping
import video.kernel.voice.VoiceQualityGate
import video.kernel.voice.VoiceQualityVerdict
import video.kernel.voice.VoiceSelection
import video.kernel.voice.VoiceSelector
import java.io.File

/**
 * Synthesizes narration audio from the enriched HyperFrames HTML through the
 * shared N1 port [video.kernel.TextToSpeech] (VK-4 US-4d).
 *
 * hyperframes becomes the **second consumer** of the engine-neutral narration
 * port: each `[hyperframes-track]` narration paragraph of the generated
 * `index.html` is spoken into `narration-<n>.wav` in [outputDir], so a consumer
 * can pre-render narration locally instead of relying solely on the CLI.
 *
 * HF-SPEAKER-NOTES US-4 — when the document authors `[NOTE.speaker]` blocks,
 * the narration is the notes, one take per **scene** (their order matches the
 * scene order); a historical document keeps narrating its explicit tracks.
 *
 * Economy of ink (AGENT.adoc): a take is reused when its content key (text +
 * voice) still matches, and a synthesis that degrades (engine absent/failure)
 * is logged, never fatal — this task is opt-in and never blocks the pipeline.
 */
@DisableCachingByDefault(because = "External process/network-bound: calls TTS engines (espeak/piper/cloud/edge)")
public abstract class GenerateHyperframesNarrationTask : DefaultTask() {
    /** Generated HyperFrames HTML directory (contains `index.html`). */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val htmlDir: DirectoryProperty

    /** Narration output directory (receives `narration-<n>.wav`). */
    @get:OutputDirectory
    public abstract val outputDir: DirectoryProperty

    /** Optional espeak executable (defaults to `espeak`), resolved on the `PATH`. */
    @get:Input
    @get:Optional
    public abstract val ttsExecutable: Property<String>

    /** Optional espeak voice (e.g. `fr`, `en`); blank = the engine's default. */
    @get:Input
    @get:Optional
    public abstract val ttsVoice: Property<String>

    /**
     * A-5 — narration provider: `espeak` (default, backward compatible), `piper`
     * (neural, local), `auto` (the N1 [VoiceSelector] over the catalog, Piper
     * preferred), `elevenlabs`, `openai` or `fish` (cloud, metered, opt-in),
     * `edge` (free neural voices through the `edge-tts` tool). An unknown
     * value degrades to espeak.
     */
    @get:Input
    @get:Optional
    public abstract val ttsProvider: Property<String>

    /** A-5 — language code used to pick the voice from the catalog (default `fr`). */
    @get:Input
    @get:Optional
    public abstract val ttsLanguage: Property<String>

    /** A-5 — optional Piper executable (defaults to `piper`), resolved on the `PATH`. */
    @get:Input
    @get:Optional
    public abstract val piperExecutable: Property<String>

    /** B — ElevenLabs API key (secret: `@Internal`, never cached or logged). */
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

    /** B — ElevenLabs `output_format` (default `wav_44100`, a real WAV; WAV 44.1 kHz needs the Pro tier). */
    @get:Input
    @get:Optional
    public abstract val elevenLabsOutputFormat: Property<String>

    /** B-3 — OpenAI API key (secret: `@Internal`, never cached or logged). */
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

    /** Fish Audio API key (secret: `@Internal`, never cached or logged). */
    @get:Internal
    public abstract val fishAudioApiKey: Property<String>

    /** Fish Audio voice model id (`reference_id`, e.g. a cloned voice); blank = default voice. */
    @get:Input
    @get:Optional
    public abstract val fishAudioVoiceId: Property<String>

    /** Fish Audio model (sent in the `model` header, default `speech-1.6`). */
    @get:Input
    @get:Optional
    public abstract val fishAudioModel: Property<String>

    /** Fish Audio sampling temperature (optional, service default when absent). */
    @get:Input
    @get:Optional
    public abstract val fishAudioTemperature: Property<Double>

    /** Fish Audio nucleus sampling `top_p` (optional, service default when absent). */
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

    /** Optional `ffmpeg` executable used to probe the narration envelope (default: PATH). */
    @get:Input
    @get:Optional
    public abstract val ffmpegExecutable: Property<String>

    /** C-3 — run the SNR quality gate on the produced takes (opt-in, default false). */
    @get:Input
    public abstract val voiceQualityEnabled: Property<Boolean>

    /** Regenerate every take, including sidecar-less takes from an older plugin version (one-shot migration). */
    @get:Input
    public abstract val narrationForce: Property<Boolean>

    @TaskAction
    public fun synthesizeNarration() {
        val htmlFile = File(htmlDir.asFile.get(), "index.html")
        require(htmlFile.exists()) {
            "No enriched HTML found at ${htmlFile.absolutePath}. Run generateHyperframesHtml first."
        }
        val outDir = outputDir.asFile.get().apply { mkdirs() }
        val narrations = NarrationTrackExtractor.extractNarration(htmlFile.readText())
        if (narrations.isEmpty()) {
            logger.lifecycle("generateHyperframesNarration: no narration tracks found — nothing to synthesize")
            return
        }

        val tts: TextToSpeech = resolveTts()

        val (produced, reused) =
            NarrationTakeCache.synthesizeAll(
                narrations,
                outDir,
                engineSignature(),
                tts,
                force = narrationForce.getOrElse(false),
            )
        if (produced < narrations.size) {
            logger.warn(
                "generateHyperframesNarration: {} of {} narration tracks available (TTS unavailable/failed)",
                produced,
                narrations.size,
            )
        }

        // VK-4 US-4e — a mute take is a content defect: use the shared N1
        // silence detector on every produced narration file. The probe is N2
        // (ffmpeg); when it is unavailable the check is skipped, never read as
        // clean.
        val narrationFiles =
            narrations.indices
                .map { File(outDir, "narration-${it + 1}.wav") }
                .filter { it.isFile && it.length() > 0L }
        val probe = AudioEnvelopeProbe(ffmpegPath = ffmpegExecutable.getOrElse("ffmpeg"))
        val silent = NarrationSilenceCheck.silentFiles(narrationFiles) { probe.probe(it) }
        silent.forEach { file ->
            logger.warn(
                "generateHyperframesNarration: narration is silent (check the TTS output): {}",
                file.name,
            )
        }

        // HF-VOICE-PROVIDER C-3 — opt-in SNR quality gate on the produced takes.
        // The WER half needs ASR (US-C-2); without it the gate is Degraded, never
        // read as clean.
        if (voiceQualityEnabled.getOrElse(false)) {
            narrationFiles.forEach { file ->
                val snrDb = probe.probe(file)?.let { SnrEstimator.estimate(it) }
                when (val verdict = VoiceQualityGate.evaluate(score = null, snrDb = snrDb)) {
                    is VoiceQualityVerdict.Pass -> logger.lifecycle("quality {}: pass (snr={} dB)", file.name, snrDb)
                    is VoiceQualityVerdict.Fail -> logger.warn("quality {}: fail {}", file.name, verdict.reasons)
                    is VoiceQualityVerdict.Degraded -> logger.warn("quality {}: degraded — {}", file.name, verdict.reason)
                }
            }
        }

        logger.lifecycle(
            "generateHyperframesNarration: {} narration file(s) in {} ({} reused), {} silent",
            produced,
            outDir.absolutePath,
            reused,
            silent.size,
        )
    }

    /**
     * A-5 — resolves the narration engine:
     * `espeak` (default, backward compatible — `ttsExecutable`/`ttsVoice` as-is),
     * `piper` (neural), or `auto` (the N1 [VoiceSelector] over
     * [VoiceMapping.voiceCatalog], Piper preferred).
     */
    private fun resolveTts(): TextToSpeech =
        when (ttsProvider.orNull?.ifBlank { null }?.lowercase()) {
            "piper" -> piperEngine(narrationLanguage())
            "elevenlabs", "eleven-labs" -> elevenLabsEngine()
            "openai", "open-ai" -> openAiEngine()
            "fish", "fish-audio", "fishaudio" -> fishAudioEngine()
            "edge", "edge-tts", "edgetts" -> edgeEngine()
            "auto" -> selectFromCatalog(narrationLanguage())
            else -> espeakEngine()
        }

    private fun narrationLanguage(): String = ttsLanguage.orNull?.ifBlank { null } ?: ttsVoice.orNull?.ifBlank { null } ?: "fr"

    /** Backward-compatible espeak: exactly `ttsExecutable` + `ttsVoice` as authored. */
    private fun espeakEngine(): TextToSpeech = EspeakTextToSpeech(executable = ttsExecutable.orNull ?: "espeak", voice = ttsVoice.orNull ?: "")

    private fun espeakEngine(languageCode: String): TextToSpeech =
        EspeakTextToSpeech(
            executable = ttsExecutable.orNull ?: "espeak",
            voice = VoiceMapping.espeakVoice(languageCode) ?: (ttsVoice.orNull ?: ""),
        )

    private fun piperEngine(languageCode: String): TextToSpeech =
        PiperTextToSpeech(
            executable = piperExecutable.orNull ?: "piper",
            model = VoiceMapping.piperModel(languageCode) ?: "",
        )

    private fun elevenLabsEngine(): TextToSpeech =
        ElevenLabsTextToSpeech(
            apiKey = elevenLabsApiKey.orNull ?: "",
            voiceId = elevenLabsVoiceId.orNull ?: "",
            modelId = elevenLabsModel.orNull ?: "eleven_multilingual_v2",
            outputFormat = elevenLabsOutputFormat.orNull?.ifBlank { null } ?: ElevenLabsTextToSpeech.DEFAULT_OUTPUT_FORMAT,
        )

    private fun openAiEngine(): TextToSpeech =
        OpenAiTextToSpeech(
            apiKey = openAiApiKey.orNull ?: "",
            voice = openAiVoice.orNull ?: "alloy",
            model = openAiModel.orNull ?: "gpt-4o-mini-tts",
        )

    private fun fishAudioEngine(): TextToSpeech =
        FishAudioTextToSpeech(
            apiKey = fishAudioApiKey.orNull ?: "",
            referenceId = fishAudioVoiceId.orNull ?: "",
            model = fishAudioModel.orNull?.ifBlank { null } ?: FishAudioTextToSpeech.DEFAULT_MODEL,
            temperature = fishAudioTemperature.orNull,
            topP = fishAudioTopP.orNull,
        )

    private fun edgeEngine(): TextToSpeech =
        EdgeTextToSpeech(
            executable = edgeTtsExecutable.orNull?.ifBlank { null } ?: "edge-tts",
            voice = edgeTtsVoice.orNull?.ifBlank { null } ?: EdgeTextToSpeech.defaultVoiceFor(narrationLanguage()),
            rate = edgeTtsRate.orNull ?: "",
            ffmpegPath = ffmpegExecutable.getOrElse("ffmpeg"),
        )

    /**
     * Describes the voice that produced a take (never a secret), so a change of
     * provider, voice or model invalidates the cached takes.
     */
    private fun engineSignature(): String {
        val provider = ttsProvider.orNull?.ifBlank { null }?.lowercase() ?: "espeak"
        val details =
            when (provider) {
                "piper", "auto" -> listOf(narrationLanguage(), piperExecutable.orNull)
                "elevenlabs", "eleven-labs" ->
                    listOf(elevenLabsVoiceId.orNull, elevenLabsModel.orNull, elevenLabsOutputFormat.orNull)
                "openai", "open-ai" -> listOf(openAiVoice.orNull, openAiModel.orNull)
                "fish", "fish-audio", "fishaudio" ->
                    listOf(fishAudioVoiceId.orNull, fishAudioModel.orNull, fishAudioTemperature.orNull, fishAudioTopP.orNull)
                "edge", "edge-tts", "edgetts" ->
                    listOf(
                        edgeTtsVoice.orNull?.ifBlank { null } ?: EdgeTextToSpeech.defaultVoiceFor(narrationLanguage()),
                        edgeTtsRate.orNull,
                    )
                else -> listOf(ttsExecutable.orNull, ttsVoice.orNull)
            }
        return (listOf(provider) + details.map { it?.toString() ?: "" }).joinToString("|")
    }

    private fun selectFromCatalog(languageCode: String): TextToSpeech =
        when (val selection = VoiceSelector.select(VoiceMapping.voiceCatalog(), languageCode = languageCode)) {
            is VoiceSelection.Selected -> if (selection.voice.provider == "piper") piperEngine(languageCode) else espeakEngine(languageCode)
            is VoiceSelection.Rejected -> espeakEngine()
        }
}
