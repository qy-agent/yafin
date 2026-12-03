package dev.yafin.data

/** Server playback can copy compatible streams instead of re-encoding both tracks. */
enum class PlaybackMode(
    val allowRemote: Boolean,
    val enableDirectPlay: Boolean,
    val enableDirectStream: Boolean,
    val copyVideo: Boolean,
    val copyAudio: Boolean,
) {
    DIRECT(true, true, true, true, true),
    SERVER(false, false, true, true, true),
    AUDIO_TRANSCODE(false, false, true, true, false),
    VIDEO_TRANSCODE(false, false, false, false, true),
    TRANSCODE(false, false, false, false, false);

    fun transcodeAudio(): PlaybackMode = if (copyVideo) AUDIO_TRANSCODE else TRANSCODE
    fun transcodeVideo(): PlaybackMode = if (copyAudio) VIDEO_TRANSCODE else TRANSCODE
}
