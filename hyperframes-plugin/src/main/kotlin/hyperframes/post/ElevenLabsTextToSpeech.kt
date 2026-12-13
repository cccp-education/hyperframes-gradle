package hyperframes.post

import video.kernel.voice.TtsHttpResponse
import video.kernel.voice.TtsHttpTransport
import java.io.File

/**
 * ElevenLabs cloud [video.kernel.TextToSpeech] engine (HF-VOICE-PROVIDER EPIC B
 * US-B-1) — the first mainstream cloud voice, **metered** and opt-in.
 *
 * POSTs `{"text":…,"model_id":…}` to `…/v1/text-to-speech/{voiceId}` with the
 * `xi-api-key` header, retries a bounded number of times, and writes the audio
 * bytes. Never throws (the port contract): a blank key/voice/text, an exhausted
 * retry, or a transport failure degrades to `false`.
 *
 * The API key is a **secret**: it is never logged, and it reaches the engine only
 * through configuration (env / git-ignored file) — never committed. Rotation and
 * quota (US-B-2) are left to the `api-key-pool` N0 contract, adopted later.
 *
 * @property apiKey     the `xi-api-key` (blank → engine unavailable).
 * @property voiceId    the ElevenLabs voice id.
 * @property modelId    the model (default `eleven_multilingual_v2`).
 * @property endpoint   base endpoint (default the public API).
 * @property transport  the binary HTTP seam (a fake in tests).
 * @property maxAttempts total attempts, the first call included.
 */
class ElevenLabsTextToSpeech(
    private val apiKey: String,
    private val voiceId: String,
    private val modelId: String = "eleven_multilingual_v2",
    private val endpoint: String = "https://api.elevenlabs.io/v1/text-to-speech",
    private val transport: TtsHttpTransport = JdkTtsHttpTransport(),
    private val maxAttempts: Int = 3,
) : video.kernel.TextToSpeech {
    /** `true` when a key and a voice are configured. */
    fun isAvailable(): Boolean = apiKey.isNotBlank() && voiceId.isNotBlank()

    fun name(): String = "elevenlabs"

    override fun synthesize(
        text: String,
        output: File,
    ): Boolean {
        if (!isAvailable() || text.isBlank()) return false
        val url = "$endpoint/$voiceId"
        val body = """{"text":"${escape(text)}","model_id":"${escape(modelId)}"}""".toByteArray(Charsets.UTF_8)
        val headers =
            mapOf(
                "xi-api-key" to apiKey,
                "content-type" to "application/json",
                "accept" to "audio/mpeg",
            )
        var attempt = 0
        while (attempt < maxAttempts.coerceAtLeast(1)) {
            attempt++
            val response = transport.post(url, headers, body)
            if (response.isSuccess && response.body.isNotEmpty()) {
                return runCatching {
                    output.parentFile?.mkdirs()
                    output.writeBytes(response.body)
                    output.exists() && output.length() > 0L
                }.getOrDefault(false)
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
}
