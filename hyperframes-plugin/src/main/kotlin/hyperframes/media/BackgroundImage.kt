package hyperframes.media

/**
 * A per-scene background declared by an `[.hyperframes-background]` block
 * (HF-DEMO-QUALITY US-6, HF-MEDIA-VIDEO US-1).
 *
 * Either a **still image** ([file]) or a **video** ([video]), never both. The
 * media is rendered full-bleed behind the scene content, with an optional
 * legibility scrim and technical overlays (grid, grain). Pure model — no I/O,
 * no Gradle.
 *
 * The historical name is kept for source/API compatibility; [isVideo] tells the
 * two variants apart.
 *
 * @property file    relative path of the image (empty when [video] is used),
 *                   resolved against the input dir by [hyperframes.ReferencedAssets].
 * @property opacity media opacity in `[0.0, 1.0]` (default `0.55`).
 * @property scrim   render the left-to-right legibility scrim (default `true`).
 * @property grid    render the technical grid overlay (default `false`).
 * @property grain   render the film-grain overlay (default `false`).
 * @property parallax slow media pan across the scene, `0.0` (off) to `0.25`
 *                    (default `0.0` — opt-in, US-7).
 * @property video   relative path of a background video (`<video>`), `null` for
 *                   an image (HF-MEDIA-VIDEO US-2).
 * @property poster  optional poster image for [video] (autoplay first frame).
 * @property loop    loop the [video] (default `true`).
 * @property muted   mute the [video] (default `true`; browsers require it for
 *                   autoplay).
 */
public data class BackgroundImage(
    val file: String = "",
    val opacity: Double = DEFAULT_OPACITY,
    val scrim: Boolean = true,
    val grid: Boolean = false,
    val grain: Boolean = false,
    val parallax: Double = DEFAULT_PARALLAX,
    val video: String? = null,
    val poster: String? = null,
    val loop: Boolean = true,
    val muted: Boolean = true,
) {
    /** `true` when this background is a video rather than a still image. */
    val isVideo: Boolean get() = !video.isNullOrBlank()

    init {
        val hasImage = file.isNotBlank()
        val hasVideo = !video.isNullOrBlank()
        require(hasImage != hasVideo) {
            "BackgroundImage requires exactly one of 'file' (image) or 'video' (was file='$file', video='$video')"
        }
        require(opacity in MIN_OPACITY..MAX_OPACITY) {
            "BackgroundImage.opacity must be in [$MIN_OPACITY, $MAX_OPACITY], got $opacity"
        }
        require(parallax in MIN_PARALLAX..MAX_PARALLAX) {
            "BackgroundImage.parallax must be in [$MIN_PARALLAX, $MAX_PARALLAX], got $parallax"
        }
    }

    public companion object {
        public const val DEFAULT_OPACITY: Double = 0.55
        public const val MIN_OPACITY: Double = 0.0
        public const val MAX_OPACITY: Double = 1.0
        public const val DEFAULT_PARALLAX: Double = 0.0
        public const val MIN_PARALLAX: Double = 0.0
        public const val MAX_PARALLAX: Double = 0.25
    }
}
