package hyperframes.post

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import video.kernel.voice.TtsHttpResponse
import video.kernel.voice.TtsHttpTransport
import java.nio.file.Path

/**
 * HF-VOICE-PROVIDER B-3 — [OpenAiTextToSpeech]. Hermetic: a fake
 * [TtsHttpTransport] replays canned audio bytes (never a real network call).
 */
class OpenAiTextToSpeechTest {
    @TempDir
    lateinit var tmp: Path

    @Test
    fun `posts the text with the bearer token and writes the returned audio`() {
        var capturedUrl = ""
        var capturedAuth = ""
        var capturedBody = ""
        val transport =
            TtsHttpTransport { url, headers, body ->
                capturedUrl = url
                capturedAuth = headers["authorization"] ?: ""
                capturedBody = String(body)
                TtsHttpResponse(statusCode = 200, body = ByteArray(16) { 7 })
            }
        val engine = OpenAiTextToSpeech(apiKey = "sk-openai", voice = "alloy", transport = transport)
        val output = tmp.resolve("narration-1.mp3").toFile()

        assertThat(engine.synthesize("Bonjour le monde", output)).isTrue()
        assertThat(output).exists()
        assertThat(capturedUrl).isEqualTo("https://api.openai.com/v1/audio/speech")
        assertThat(capturedAuth).isEqualTo("Bearer sk-openai")
        assertThat(capturedBody).contains("\"input\":\"Bonjour le monde\"")
        assertThat(capturedBody).contains("\"voice\":\"alloy\"")
        assertThat(capturedBody).contains("\"model\":\"gpt-4o-mini-tts\"")
        assertThat(capturedBody).contains("\"response_format\":\"mp3\"")
    }

    @Test
    fun `a blank key degrades to false without calling the transport`() {
        var called = false
        val transport =
            TtsHttpTransport { _, _, _ ->
                called = true
                TtsHttpResponse(statusCode = 200, body = ByteArray(4))
            }

        assertThat(OpenAiTextToSpeech(apiKey = "", voice = "alloy", transport = transport).synthesize("x", tmp.resolve("a.mp3").toFile())).isFalse()
        assertThat(called).isFalse()
    }

    @Test
    fun `a transient failure is retried then succeeds`() {
        var calls = 0
        val transport =
            TtsHttpTransport { _, _, _ ->
                calls++
                if (calls == 1) TtsHttpResponse(statusCode = 503) else TtsHttpResponse(statusCode = 200, body = ByteArray(8) { 1 })
            }

        assertThat(OpenAiTextToSpeech(apiKey = "k", voice = "alloy", transport = transport).synthesize("x", tmp.resolve("b.mp3").toFile())).isTrue()
        assertThat(calls).isEqualTo(2)
    }

    @Test
    fun `exhausted retries degrade to false`() {
        var calls = 0
        val transport =
            TtsHttpTransport { _, _, _ ->
                calls++
                TtsHttpResponse(statusCode = 500)
            }

        assertThat(
            OpenAiTextToSpeech(apiKey = "k", voice = "alloy", transport = transport, maxAttempts = 2)
                .synthesize("x", tmp.resolve("c.mp3").toFile()),
        ).isFalse()
        assertThat(calls).isEqualTo(2)
    }
}
