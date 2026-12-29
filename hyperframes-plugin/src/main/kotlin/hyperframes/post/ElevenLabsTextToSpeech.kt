package hyperframes.post

import video.kernel.voice.TtsHttpTransport
import java.io.File
import java.net.URLEncoder

/**
 * ElevenLabs cloud [video.kernel.TextToSpeech] engine (HF-VOICE-PROVIDER EPIC B
 * US-B-1) — the first mainstream cloud voice, **metered** and opt-in.
 *
 * POSTs `{"text":…,"model_id":…}` to `…/v1/text-to-speech/{voiceId}` with the
 * `xi-api-key` header and an `output_format` query, retries a bounded number of
 * times, and writes the audio bytes. The default output format is `wav_44100`,
 * so the pipeline's `narration-<n>.wav` take is a real WAV (ElevenLabs' default
 * MP3 would otherwise be stored under a `.wav` name). Never throws (the port
 * contract): a blank key/voice/text, an exhausted retry, or a transport failure
 * degrades to `false`.
 *
 * The API key is a **secret**: it is never logged, and it reaches the engine only
 * through configuration (env / git-ignored file) — never committed. Rotation and
 * quota (US-B-2) are left to the `api-key-pool` N0 contract, adopted later.
 *
 * @property apiKey     the `xi-api-key` (blank → engine unavailable).
 * @property voiceId    the ElevenLabs voice id.
 * @property modelId    the model (default `eleven_multilingual_v2`).
 * @property outputFormat ElevenLabs `output_format` (default `wav_44100`; the
 *   WAV/PCM 44.1 kHz formats require the Pro tier or above).
 * @property endpoint   base endpoint (default the public API).
 * @property transport  the binary HTTP seam (a fake in tests).
 * @property maxAttempts total attempts, the first call included.
 */
public class ElevenLabsTextToSpeech(
    private val apiKey: String,
    private val voiceId: String,
    private val modelId: String = "eleven_multilingual_v2",
    private val outputFormat: String = DEFAULT_OUTPUT_FORMAT,
    private val endpoint: String = "https://api.elevenlabs.io/v1/text-to-speech",
    private val transport: TtsHttpTransport = JdkTtsHttpTransport(),
    private val maxAttempts: Int = 3,
) : video.kernel.TextToSpeech {
    /** `true` when a key and a voice are configured. */
    public fun isAvailable(): Boolean = apiKey.isNotBlank() && voiceId.isNotBlank()

    public fun name(): String = "elevenlabs"

    override fun synthesize(
        text: String,
        output: File,
    ): Boolean {
        if (!isAvailable() || text.isBlank()) return false
        val format = outputFormat.ifBlank { DEFAULT_OUTPUT_FORMAT }
        val url = "$endpoint/$voiceId?output_format=${URLEncoder.encode(format, Charsets.UTF_8)}"
        val body = """{"text":"${escape(text)}","model_id":"${escape(modelId)}"}""".toByteArray(Charsets.UTF_8)
        val headers =
            mapOf(
                "xi-api-key" to apiKey,
                "content-type" to "application/json",
                "accept" to
                    when {
                        format.startsWith("mp3") -> "audio/mpeg"
                        format.startsWith("wav") -> "audio/wav"
                        else -> "audio/*"
                    },
            )
        var attempt = 0
        while (attempt < maxAttempts.coerceAtLeast(1)) {
            attempt++
            val response = transport.post(url, headers, body)
            if (response.isSuccess && response.body.isNotEmpty()) {
                // Atomic: a reader never sees a half-written take.
                return AtomicAudioFile.write(output, response.body)
            }
        }
        return false
    }

    private fun escape(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

    public companion object {
        /** ElevenLabs output format that yields a real WAV take. */
        public const val DEFAULT_OUTPUT_FORMAT: String = "wav_44100"
    }
}
