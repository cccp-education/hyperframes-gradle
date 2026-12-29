package hyperframes.post

import video.kernel.voice.TtsHttpTransport
import java.io.File

/**
 * OpenAI cloud [video.kernel.TextToSpeech] engine (HF-VOICE-PROVIDER EPIC B
 * US-B-3) — a second mainstream cloud voice, **metered** and opt-in.
 *
 * POSTs `{"model":…,"input":…,"voice":…,"response_format":"wav"}` to
 * `…/v1/audio/speech` with a `Bearer` token, retries a bounded number of times,
 * and writes the audio bytes. Never throws (the port contract): a blank
 * key/voice/text, an exhausted retry, or a transport failure degrades to `false`.
 *
 * The API key is a **secret**: it is never logged, and it reaches the engine only
 * through configuration (env / git-ignored file) — never committed. Rotation and
 * quota (US-B-2) are left to the `api-key-pool` N0 contract, adopted later.
 *
 * @property apiKey     the OpenAI API key (blank → engine unavailable).
 * @property voice      the OpenAI voice (default `alloy`).
 * @property model      the TTS model (default `gpt-4o-mini-tts`).
 * @property endpoint   the synthesis endpoint (default the public API).
 * @property responseFormat the audio container (default `wav`, matching the
 *   pipeline's `narration-<n>.wav` takes; `mp3` would store MP3 bytes under a `.wav` name).
 * @property transport  the binary HTTP seam (a fake in tests).
 * @property maxAttempts total attempts, the first call included.
 */
public class OpenAiTextToSpeech(
    private val apiKey: String,
    private val voice: String = "alloy",
    private val model: String = "gpt-4o-mini-tts",
    private val endpoint: String = "https://api.openai.com/v1/audio/speech",
    private val responseFormat: String = "wav",
    private val transport: TtsHttpTransport = JdkTtsHttpTransport(),
    private val maxAttempts: Int = 3,
) : video.kernel.TextToSpeech {
    /** `true` when a key and a voice are configured. */
    public fun isAvailable(): Boolean = apiKey.isNotBlank() && voice.isNotBlank()

    public fun name(): String = "openai"

    override fun synthesize(
        text: String,
        output: File,
    ): Boolean {
        if (!isAvailable() || text.isBlank()) return false
        val body =
            """{"model":"${escape(
                model,
            )}","input":"${escape(text)}","voice":"${escape(voice)}","response_format":"${escape(responseFormat.ifBlank { "wav" })}"}"""
                .toByteArray(Charsets.UTF_8)
        val headers =
            mapOf(
                "authorization" to "Bearer $apiKey",
                "content-type" to "application/json",
                "accept" to if (responseFormat == "mp3") "audio/mpeg" else "audio/*",
            )
        var attempt = 0
        while (attempt < maxAttempts.coerceAtLeast(1)) {
            attempt++
            val response = transport.post(endpoint, headers, body)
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
}
