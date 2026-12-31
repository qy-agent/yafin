package dev.yafin.player

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import dev.yafin.data.PlaybackMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackFallbackPolicyTest {
    @Test fun `network errors try the server once without escalating to reencoding`() {
        val error = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        assertEquals(PlaybackMode.SERVER, PlaybackFallbackPolicy.next(PlaybackMode.DIRECT, error))
        assertNull(PlaybackFallbackPolicy.next(PlaybackMode.SERVER, error))
    }

    @Test fun `denied missing and rate limited requests do not fall back`() {
        val error = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        for (status in listOf(401, 403, 404, 429)) {
            assertNull(PlaybackFallbackPolicy.next(PlaybackMode.DIRECT, error, httpStatus = status))
        }
        assertEquals(PlaybackMode.SERVER, PlaybackFallbackPolicy.next(PlaybackMode.DIRECT, error, httpStatus = 503))
    }

    @Test fun `audio decoder errors preserve video and do not loop`() {
        val error = PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
        assertEquals(PlaybackMode.AUDIO_TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.DIRECT, error, C.TRACK_TYPE_AUDIO))
        assertEquals(PlaybackMode.TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.AUDIO_TRANSCODE, error, C.TRACK_TYPE_AUDIO))
        assertEquals(PlaybackMode.TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.VIDEO_TRANSCODE, error, C.TRACK_TYPE_AUDIO))
    }

    @Test fun `video decoder errors preserve audio unless it already needs transcoding`() {
        val error = PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
        assertEquals(PlaybackMode.VIDEO_TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.SERVER, error, C.TRACK_TYPE_VIDEO))
        assertEquals(PlaybackMode.TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.AUDIO_TRANSCODE, error, C.TRACK_TYPE_VIDEO))
        assertEquals(PlaybackMode.TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.VIDEO_TRANSCODE, error, C.TRACK_TYPE_VIDEO))
        assertNull(PlaybackFallbackPolicy.next(PlaybackMode.TRANSCODE, error, C.TRACK_TYPE_VIDEO))
    }

    @Test fun `container errors try server remuxing before full transcoding`() {
        val error = PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        assertEquals(PlaybackMode.SERVER, PlaybackFallbackPolicy.next(PlaybackMode.DIRECT, error))
        assertEquals(PlaybackMode.TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.SERVER, error))
        assertNull(PlaybackFallbackPolicy.next(PlaybackMode.TRANSCODE, error))
    }

    @Test fun `audio output errors use audio transcoding even without decoder metadata`() {
        assertEquals(PlaybackMode.AUDIO_TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.DIRECT, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertEquals(PlaybackMode.TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.AUDIO_TRANSCODE, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertEquals(PlaybackMode.TRANSCODE, PlaybackFallbackPolicy.next(PlaybackMode.VIDEO_TRANSCODE, PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED))
    }
}
