package hyperframes.post

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import video.kernel.voice.TtsHttpResponse
import video.kernel.voice.TtsHttpTransport
import java.nio.file.Path

/**
 * HF-VOICE-PROVIDER B-1 — [ElevenLabsTextToSpeech]. Hermetic: a fake
 * [TtsHttpTransport] replays canned audio bytes (never a real network call).
 */
class ElevenLabsTextToSpeechTest {
    @TempDir
    lateinit var tmp: Path

    @Test
    fun `posts the text with the xi-api-key and writes the returned audio`() {
        var capturedUrl = ""
        var capturedKey = ""
        var capturedBody = ""
        val transport =
            TtsHttpTransport { url, headers, body ->
                capturedUrl = url
                capturedKey = headers["xi-api-key"] ?: ""
                capturedBody = String(body)
                TtsHttpResponse(statusCode = 200, body = ByteArray(16) { 7 })
            }
        val engine = ElevenLabsTextToSpeech(apiKey = "sk-x", voiceId = "voice-1", transport = transport)
        val output = tmp.resolve("narration-1.wav").toFile()

        assertThat(engine.synthesize("Bonjour le monde", output)).isTrue()
        assertThat(output).exists()
        assertThat(capturedUrl).isEqualTo("https://api.elevenlabs.io/v1/text-to-speech/voice-1?output_format=wav_44100")
        assertThat(capturedKey).isEqualTo("sk-x")
        assertThat(capturedBody).contains("\"text\":\"Bonjour le monde\"")
        assertThat(capturedBody).contains("\"model_id\":\"eleven_multilingual_v2\"")
    }

    @Test
    fun `an mp3 output format keeps the mpeg accept header`() {
        var capturedUrl = ""
        var capturedAccept = ""
        val transport =
            TtsHttpTransport { url, headers, _ ->
                capturedUrl = url
                capturedAccept = headers["accept"] ?: ""
                TtsHttpResponse(statusCode = 200, body = ByteArray(8) { 1 })
            }
        val engine = ElevenLabsTextToSpeech(apiKey = "k", voiceId = "v", outputFormat = "mp3_44100_128", transport = transport)

        assertThat(engine.synthesize("x", tmp.resolve("a.wav").toFile())).isTrue()
        assertThat(capturedUrl).endsWith("?output_format=mp3_44100_128")
        assertThat(capturedAccept).isEqualTo("audio/mpeg")
    }

    @Test
    fun `a blank key degrades to false without calling the transport`() {
        var called = false
        val transport =
            TtsHttpTransport { _, _, _ ->
                called = true
                TtsHttpResponse(statusCode = 200, body = ByteArray(4))
            }

        assertThat(ElevenLabsTextToSpeech(apiKey = "", voiceId = "v", transport = transport).synthesize("x", tmp.resolve("a.mp3").toFile())).isFalse()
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

        assertThat(ElevenLabsTextToSpeech(apiKey = "k", voiceId = "v", transport = transport).synthesize("x", tmp.resolve("b.mp3").toFile())).isTrue()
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
            ElevenLabsTextToSpeech(apiKey = "k", voiceId = "v", transport = transport, maxAttempts = 2)
                .synthesize("x", tmp.resolve("c.mp3").toFile()),
        ).isFalse()
        assertThat(calls).isEqualTo(2)
    }
}
