package hyperframes.post

/**
 * Binary HTTP seam for cloud TTS engines (HF-VOICE-PROVIDER EPIC B US-B-1).
 *
 * The publish seam ([video.kernel.publish.HttpTransport]) carries a `String`
 * body — fine for JSON, wrong for audio. A cloud TTS answers with **bytes**
 * (MP3/WAV), so this dedicated seam mirrors it with a [ByteArray] payload.
 *
 * A test injects a fake returning canned bytes (never a real network call).
 * Never throws: a transport failure yields a negative status so the caller
 * degrades instead of crashing the build.
 */
fun interface TtsHttpTransport {
    fun post(
        url: String,
        headers: Map<String, String>,
        body: ByteArray,
    ): TtsHttpResponse
}

/** Outcome of a cloud TTS HTTP call: an HTTP status and the raw audio bytes. */
data class TtsHttpResponse(
    val statusCode: Int,
    val body: ByteArray = ByteArray(0),
) {
    val isSuccess: Boolean get() = statusCode in 200..299
}
