package hyperframes.post

import video.kernel.TextToSpeech
import java.io.File

/**
 * `edge-tts`-backed [TextToSpeech] — **free** neural voices (Microsoft Edge
 * read-aloud), no API key, through the `edge-tts` command-line tool
 * (`pip install edge-tts`).
 *
 * `edge-tts` only writes MP3, while the narration pipeline expects
 * `narration-<n>.wav` takes; the MP3 is therefore converted with `ffmpeg`
 * (mono 44.1 kHz PCM) and the WAV is published atomically (see
 * [AtomicAudioFile]). The narration text is passed through a UTF-8 file
 * (`--file`), never on the command line, so long texts and quotes are safe.
 *
 * Never throws (the port contract): a blank text/voice, a missing tool, or a
 * failed conversion degrades to `false`.
 *
 * Operational note: the service sometimes rejects old `edge-tts` releases
 * (HTTP 403). Point [executable] at an up-to-date install (for example a
 * virtualenv's `bin/edge-tts`) when that happens.
 *
 * @property executable the `edge-tts` executable (default: PATH).
 * @property voice      the voice short name (default `fr-FR-DeniseNeural`; the
 *   task derives it from `ttsLanguage`, see [defaultVoiceFor]).
 * @property rate       optional speaking rate, e.g. `+5%` / `-10%` (blank → service default).
 * @property ffmpegPath the `ffmpeg` executable used for the MP3 → WAV conversion.
 */
public class EdgeTextToSpeech(
    private val executable: String = "edge-tts",
    private val voice: String = DEFAULT_VOICE,
    private val rate: String = "",
    private val ffmpegPath: String = "ffmpeg",
    private val runner: CommandRunner = ProcessBuilderCommandRunner(),
    private val timeoutMillis: Long = 120_000L,
) : TextToSpeech {
    public fun name(): String = "edge"

    override fun synthesize(
        text: String,
        output: File,
    ): Boolean {
        if (text.isBlank() || voice.isBlank()) return false
        val workDir = output.parentFile ?: File(".")
        workDir.mkdirs()
        val textFile = File(workDir, output.name + ".txt.part")
        val mp3 = File(workDir, output.name + ".mp3.part")
        return try {
            textFile.writeText(text, Charsets.UTF_8)
            mp3.delete()
            val tts = runner.run(buildArgv(textFile, mp3), workDir, timeoutMillis)
            if (tts.exitCode != 0 || !mp3.isFile || mp3.length() == 0L) return false
            AtomicAudioFile.publish(output) { part ->
                val conversion = runner.run(buildConvertArgv(mp3, part), workDir, timeoutMillis)
                conversion.exitCode == 0
            }
        } catch (e: Exception) {
            false
        } finally {
            textFile.delete()
            mp3.delete()
        }
    }

    internal fun buildArgv(
        textFile: File,
        mp3: File,
    ): List<String> =
        buildList {
            add(executable)
            add("--voice")
            add(voice)
            if (rate.isNotBlank()) add("--rate=$rate")
            add("--file")
            add(textFile.absolutePath)
            add("--write-media")
            add(mp3.absolutePath)
        }

    internal fun buildConvertArgv(
        mp3: File,
        wav: File,
    ): List<String> =
        listOf(
            ffmpegPath,
            "-y",
            "-loglevel",
            "error",
            "-i",
            mp3.absolutePath,
            "-ac",
            "1",
            "-ar",
            "44100",
            "-c:a",
            "pcm_s16le",
            "-f",
            "wav",
            wav.absolutePath,
        )

    public companion object {
        /** Default French neural voice (also the unknown-language fallback). */
        public const val DEFAULT_VOICE: String = "fr-FR-DeniseNeural"

        private val DEFAULT_VOICES =
            mapOf(
                "fr" to DEFAULT_VOICE,
                "en" to "en-US-AriaNeural",
                "es" to "es-ES-ElviraNeural",
                "de" to "de-DE-KatjaNeural",
                "it" to "it-IT-ElsaNeural",
                "pt" to "pt-BR-FranciscaNeural",
                "nl" to "nl-NL-ColetteNeural",
                "pl" to "pl-PL-ZofiaNeural",
                "ru" to "ru-RU-SvetlanaNeural",
                "ar" to "ar-SA-ZariyahNeural",
                "zh" to "zh-CN-XiaoxiaoNeural",
                "ja" to "ja-JP-NanamiNeural",
                "ko" to "ko-KR-SunHiNeural",
                "tr" to "tr-TR-EmelNeural",
                "hi" to "hi-IN-SwaraNeural",
            )

        /** The default neural voice for a language code (`fr`, `fr-FR`, `fr_FR`), French fallback. */
        public fun defaultVoiceFor(language: String): String {
            val code =
                language
                    .trim()
                    .lowercase()
                    .substringBefore('-')
                    .substringBefore('_')
            return DEFAULT_VOICES[code] ?: DEFAULT_VOICE
        }
    }
}
