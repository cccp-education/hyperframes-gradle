package hyperframes.post

import video.kernel.voice.TtsHttpTransport
import java.io.File

/**
 * Fish Audio cloud [video.kernel.TextToSpeech] engine (HF-VOICE-PROVIDER EPIC B)
 * — a **metered**, opt-in cloud voice whose main strength is voice cloning: a
 * `referenceId` points to a voice model (a cloned voice or one of the public
 * library), so a whole series keeps the same narrator.
 *
 * POSTs `{"text":…,"reference_id":…,"format":"wav",…}` to `…/v1/tts` with a
 * `Bearer` token and the `model` header (default `speech-1.6`), retries a bounded
 * number of times, and writes the audio **atomically** (see [AtomicAudioFile]).
 * The answer is a real WAV container, matching the `narration-<n>.wav` takes.
 * Never throws (the port contract): a blank key/text, an exhausted retry, or a
 * transport failure degrades to `false`.
 *
 * A blank `referenceId` uses Fish Audio's default voice.
 *
 * Narration tip (French): numbers are read more naturally when the source text
 * writes decimals with a comma (`1,5`) — a decimal point (`1.5`) may be read as
 * two separate numbers.
 *
 * The API key is a **secret**: it is never logged, and it reaches the engine only
 * through configuration (env / git-ignored file) — never committed.
 *
 * @property apiKey      the Fish Audio API key (blank → engine unavailable).
 * @property referenceId the voice model id (blank → the service's default voice).
 * @property model       the synthesis model, sent in the `model` header.
 * @property temperature sampling temperature (Fish default 0.7; `null` → omitted).
 * @property topP        nucleus sampling (Fish default 0.7; `null` → omitted).
 * @property endpoint    the synthesis endpoint (default the public API).
 * @property transport   the binary HTTP seam (a fake in tests).
 * @property maxAttempts total attempts, the first call included.
 */
class FishAudioTextToSpeech(
    private val apiKey: String,
    private val referenceId: String = "",
    private val model: String = DEFAULT_MODEL,
    private val temperature: Double? = null,
    private val topP: Double? = null,
    private val endpoint: String = "https://api.fish.audio/v1/tts",
    private val transport: TtsHttpTransport = JdkTtsHttpTransport(),
    private val maxAttempts: Int = 3,
) : video.kernel.TextToSpeech {
    /** `true` when a key is configured (the voice may fall back to the default one). */
    fun isAvailable(): Boolean = apiKey.isNotBlank()

    fun name(): String = "fish"

    override fun synthesize(
        text: String,
        output: File,
    ): Boolean {
        if (!isAvailable() || text.isBlank()) return false
        val body = requestBody(text).toByteArray(Charsets.UTF_8)
        val headers =
            mapOf(
                "authorization" to "Bearer $apiKey",
                "content-type" to "application/json",
                "model" to model.ifBlank { DEFAULT_MODEL },
            )
        var attempt = 0
        while (attempt < maxAttempts.coerceAtLeast(1)) {
            attempt++
            val response = transport.post(endpoint, headers, body)
            if (response.isSuccess && response.body.isNotEmpty()) {
                return AtomicAudioFile.write(output, response.body)
            }
            // A 4xx other than 429 is a request/credential problem: retrying
            // the same payload would only spend more quota.
            if (response.statusCode in CLIENT_ERRORS && response.statusCode != TOO_MANY_REQUESTS) return false
        }
        return false
    }

    internal fun requestBody(text: String): String =
        buildString {
            append("{\"text\":\"").append(escape(text)).append('"')
            if (referenceId.isNotBlank()) append(",\"reference_id\":\"").append(escape(referenceId)).append('"')
            append(",\"format\":\"wav\",\"normalize\":true,\"latency\":\"normal\"")
            temperature?.let { append(",\"temperature\":").append(it) }
            topP?.let { append(",\"top_p\":").append(it) }
            append('}')
        }

    private fun escape(value: String): String =
        buildString(value.length) {
            value.forEach { c ->
                when {
                    c == '\\' -> append("\\\\")
                    c == '"' -> append("\\\"")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c == '\t' -> append("\\t")
                    c < ' ' -> append(String.format("\\u%04x", c.code))
                    else -> append(c)
                }
            }
        }

    companion object {
        /** Fish Audio model used when none is configured. */
        const val DEFAULT_MODEL: String = "speech-1.6"

        private val CLIENT_ERRORS = 400..499
        private const val TOO_MANY_REQUESTS = 429
    }
}
