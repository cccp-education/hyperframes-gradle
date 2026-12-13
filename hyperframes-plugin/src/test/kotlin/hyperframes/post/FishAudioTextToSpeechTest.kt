package hyperframes.post

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import video.kernel.voice.TtsHttpResponse
import video.kernel.voice.TtsHttpTransport
import java.nio.file.Path

/**
 * [FishAudioTextToSpeech]. Hermetic: a fake [TtsHttpTransport] replays canned
 * audio bytes (never a real network call).
 */
class FishAudioTextToSpeechTest {
    @TempDir
    lateinit var tmp: Path

    @Test
    fun `posts the text with the voice, the model header and the bearer token, and writes a wav take`() {
        var capturedUrl = ""
        var capturedHeaders: Map<String, String> = emptyMap()
        var capturedBody = ""
        val transport =
            TtsHttpTransport { url, headers, body ->
                capturedUrl = url
                capturedHeaders = headers
                capturedBody = String(body)
                TtsHttpResponse(statusCode = 200, body = ByteArray(32) { 3 })
            }
        val engine = FishAudioTextToSpeech(apiKey = "fa-key", referenceId = "daa792a2", transport = transport)
        val output = tmp.resolve("narration-1.wav").toFile()

        assertThat(engine.synthesize("Bonjour « le » monde", output)).isTrue()
        assertThat(output).exists().hasSize(32)
        assertThat(AtomicAudioFile.partFileFor(output)).doesNotExist()
        assertThat(capturedUrl).isEqualTo("https://api.fish.audio/v1/tts")
        assertThat(capturedHeaders["authorization"]).isEqualTo("Bearer fa-key")
        assertThat(capturedHeaders["model"]).isEqualTo("speech-1.6")
        assertThat(capturedBody).contains("\"text\":\"Bonjour « le » monde\"")
        assertThat(capturedBody).contains("\"reference_id\":\"daa792a2\"")
        assertThat(capturedBody).contains("\"format\":\"wav\"")
        assertThat(capturedBody).doesNotContain("temperature").doesNotContain("top_p")
    }

    @Test
    fun `optional sampling parameters and a custom model are sent when configured`() {
        var capturedModel = ""
        var capturedBody = ""
        val transport =
            TtsHttpTransport { _, headers, body ->
                capturedModel = headers["model"] ?: ""
                capturedBody = String(body)
                TtsHttpResponse(statusCode = 200, body = ByteArray(4) { 1 })
            }
        val engine = FishAudioTextToSpeech(apiKey = "k", model = "s1", temperature = 0.8, topP = 0.85, transport = transport)

        assertThat(engine.synthesize("x", tmp.resolve("a.wav").toFile())).isTrue()
        assertThat(capturedModel).isEqualTo("s1")
        assertThat(capturedBody).contains("\"temperature\":0.8").contains("\"top_p\":0.85")
    }

    @Test
    fun `a blank voice uses the service default voice`() {
        val body = FishAudioTextToSpeech(apiKey = "k").requestBody("Salut")
        assertThat(body).doesNotContain("reference_id")
    }

    @Test
    fun `quotes, newlines and control characters are escaped into valid json`() {
        val body = FishAudioTextToSpeech(apiKey = "k").requestBody("Il dit \"oui\"\n\tpuis\u0001 rien\\")
        assertThat(body).contains("Il dit \\\"oui\\\"\\n\\tpuis\\u0001 rien\\\\")
    }

    @Test
    fun `a blank key degrades to false without calling the transport`() {
        var called = false
        val transport =
            TtsHttpTransport { _, _, _ ->
                called = true
                TtsHttpResponse(statusCode = 200, body = ByteArray(4))
            }

        assertThat(FishAudioTextToSpeech(apiKey = "", transport = transport).synthesize("x", tmp.resolve("b.wav").toFile())).isFalse()
        assertThat(called).isFalse()
    }

    @Test
    fun `a rate limit is retried then succeeds`() {
        var calls = 0
        val transport =
            TtsHttpTransport { _, _, _ ->
                calls++
                if (calls == 1) TtsHttpResponse(statusCode = 429) else TtsHttpResponse(statusCode = 200, body = ByteArray(8) { 1 })
            }

        assertThat(
            FishAudioTextToSpeech(apiKey = "k", transport = transport, sleep = {}).synthesize("x", tmp.resolve("c.wav").toFile()),
        ).isTrue()
        assertThat(calls).isEqualTo(2)
    }

    @Test
    fun `transport errors are retried with exponential backoff`() {
        var calls = 0
        val delays = mutableListOf<Long>()
        val transport =
            TtsHttpTransport { _, _, _ ->
                calls++
                if (calls < 3) throw java.io.IOException("connection reset") else TtsHttpResponse(statusCode = 200, body = ByteArray(8) { 1 })
            }
        val engine = FishAudioTextToSpeech(apiKey = "k", transport = transport, sleep = { delays += it })

        assertThat(engine.synthesize("x", tmp.resolve("f.wav").toFile())).isTrue()
        assertThat(calls).isEqualTo(3)
        assertThat(delays).containsExactly(250L, 500L)
    }

    @Test
    fun `a credential error is not retried (no quota spent for nothing)`() {
        var calls = 0
        val transport =
            TtsHttpTransport { _, _, _ ->
                calls++
                TtsHttpResponse(statusCode = 401)
            }

        val output = tmp.resolve("d.wav").toFile()
        assertThat(FishAudioTextToSpeech(apiKey = "bad", transport = transport).synthesize("x", output)).isFalse()
        assertThat(calls).isEqualTo(1)
        assertThat(output).doesNotExist()
    }

    @Test
    fun `exhausted server errors degrade to false`() {
        var calls = 0
        val transport =
            TtsHttpTransport { _, _, _ ->
                calls++
                TtsHttpResponse(statusCode = 500)
            }

        assertThat(
            FishAudioTextToSpeech(apiKey = "k", transport = transport, maxAttempts = 2, sleep = {})
                .synthesize("x", tmp.resolve("e.wav").toFile()),
        ).isFalse()
        assertThat(calls).isEqualTo(2)
    }
}
