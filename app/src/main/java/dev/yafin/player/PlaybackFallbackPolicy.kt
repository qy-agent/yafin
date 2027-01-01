package dev.yafin.player

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.exoplayer.ExoPlaybackException
import dev.yafin.data.PlaybackMode

@androidx.annotation.OptIn(UnstableApi::class)
object PlaybackFallbackPolicy {
    fun next(mode: PlaybackMode, error: PlaybackException): PlaybackMode? {
        val trackType = (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType?.let(MimeTypes::getTrackType)
        val httpStatus = generateSequence(error.cause) { it.cause }
            .filterIsInstance<InvalidResponseCodeException>().firstOrNull()?.responseCode
        return next(mode, error.errorCode, trackType, httpStatus)
    }

    internal fun next(mode: PlaybackMode, errorCode: Int, rendererType: Int? = null, httpStatus: Int? = null): PlaybackMode? {
        if (httpStatus in setOf(401, 403, 404, 429)) return null
        val candidate = when (errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                if (mode == PlaybackMode.DIRECT) PlaybackMode.SERVER else null
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                if (mode == PlaybackMode.DIRECT) PlaybackMode.SERVER else PlaybackMode.TRANSCODE
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> mode.transcodeAudio()
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> when (rendererType) {
                C.TRACK_TYPE_AUDIO -> mode.transcodeAudio()
                C.TRACK_TYPE_VIDEO -> mode.transcodeVideo()
                else -> PlaybackMode.TRANSCODE
            }
            else -> null
        }
        if (candidate != mode) return candidate
        return when (mode) {
            PlaybackMode.AUDIO_TRANSCODE, PlaybackMode.VIDEO_TRANSCODE -> PlaybackMode.TRANSCODE
            else -> null
        }
    }
}
