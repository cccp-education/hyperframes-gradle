package hyperframes.publish

import video.kernel.publish.VideoPublication
import video.kernel.publish.VideoPublicationResult
import video.kernel.publish.VideoPublisher

/**
 * Offline [VideoPublisher] used when `publish.platform = "mock"`.
 *
 * HF-YOUTUBE-PUBLISH US-4b stands in for the real upload while the dogfooding
 * on `@cccp.education` is frozen (pilot decision S-037): it returns a
 * deterministic [VideoPublicationResult.Published] **without any network call**
 * or credentials, so the whole publish pipeline (description composition,
 * validation, `publication.json`) can be exercised end-to-end offline.
 *
 * Never selected by default — `publish.platform` defaults to `youtube`.
 */
public class MockVideoPublisher(
    private val videoId: String = DEFAULT_VIDEO_ID,
) : VideoPublisher {
    override fun publish(publication: VideoPublication): VideoPublicationResult =
        VideoPublicationResult.Published(
            videoId = videoId,
            url = "https://youtu.be/$videoId",
        )

    public companion object {
        public const val DEFAULT_VIDEO_ID: String = "mock-video"
    }
}
