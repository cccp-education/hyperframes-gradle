package hyperframes.post

import video.kernel.voice.TtsHttpResponse
import video.kernel.voice.TtsHttpTransport
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpClient.Redirect.NORMAL
import java.net.http.HttpRequest.newBuilder
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration
import java.time.Duration.ofMinutes
import java.time.Duration.ofSeconds
import java.net.http.HttpRequest as JdkHttpRequest
import java.net.http.HttpResponse as JdkHttpResponse

/**
 * Default N2 [TtsHttpTransport] built on `java.net.http.HttpClient` (JDK 11+),
 * no extra dependency. Uses a **binary** body handler (the TTS answer is audio),
 * unlike the publish transport which reads a `String`.
 *
 * Never throws: an I/O failure yields status `-1` (the engine degrades).
 */
public class JdkTtsHttpTransport(
    private val timeout: Duration = ofMinutes(2),
) : TtsHttpTransport {
    private val client: HttpClient =
        HttpClient
            .newBuilder()
            .connectTimeout(ofSeconds(30))
            .followRedirects(NORMAL)
            .build()

    override fun post(
        url: String,
        headers: Map<String, String>,
        body: ByteArray,
    ): TtsHttpResponse =
        try {
            val builder = newBuilder().uri(URI.create(url)).timeout(timeout)
            headers.forEach { (name, value) -> builder.header(name, value) }
            builder.POST(JdkHttpRequest.BodyPublishers.ofByteArray(body))
            val response: JdkHttpResponse<ByteArray> = client.send(builder.build(), BodyHandlers.ofByteArray())
            TtsHttpResponse(response.statusCode(), response.body() ?: ByteArray(0))
        } catch (e: Exception) {
            TtsHttpResponse(statusCode = -1)
        }
}
