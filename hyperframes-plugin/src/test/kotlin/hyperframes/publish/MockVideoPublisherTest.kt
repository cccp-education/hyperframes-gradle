package hyperframes.publish

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import video.kernel.publish.VideoPublication
import video.kernel.publish.VideoPublicationResult
import java.io.File

/**
 * HF-YOUTUBE-PUBLISH US-4b — the offline mock publisher never touches the
 * network and reports a deterministic published outcome.
 */
class MockVideoPublisherTest {
    @TempDir
    lateinit var tempDir: File

    private fun publication(): VideoPublication =
        VideoPublication(
            videoFile = File(tempDir, "capsule.mp4"),
            title = "A title",
        )

    @Test
    fun `publishes offline with the default video id`() {
        val result = MockVideoPublisher().publish(publication())

        assertThat(result).isEqualTo(
            VideoPublicationResult.Published(
                videoId = MockVideoPublisher.DEFAULT_VIDEO_ID,
                url = "https://youtu.be/${MockVideoPublisher.DEFAULT_VIDEO_ID}",
            ),
        )
    }

    @Test
    fun `publishes offline with a custom video id`() {
        val result = MockVideoPublisher("abc123").publish(publication())

        assertThat(result).isEqualTo(
            VideoPublicationResult.Published(videoId = "abc123", url = "https://youtu.be/abc123"),
        )
    }
}
