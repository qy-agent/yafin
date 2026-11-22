package dev.xstrm.player

import android.content.pm.ActivityInfo
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class HdrPlaybackTest {
    private val hdr10Screen = DisplayColorCapabilities(
        supportedHdrTypes = setOf(DisplayColorCapabilities.HDR_TYPE_HDR10),
        isScreenHdr = true,
        isWideColorGamut = true,
    )
    private val hdr10AndHlgScreen = DisplayColorCapabilities(
        supportedHdrTypes = setOf(DisplayColorCapabilities.HDR_TYPE_HDR10, DisplayColorCapabilities.HDR_TYPE_HLG),
        isScreenHdr = true,
        isWideColorGamut = true,
    )
    private val hdr10PlusScreen = DisplayColorCapabilities(
        supportedHdrTypes = setOf(DisplayColorCapabilities.HDR_TYPE_HDR10_PLUS),
        isScreenHdr = true,
        isWideColorGamut = true,
    )
    private val sdrScreen = DisplayColorCapabilities(
        supportedHdrTypes = emptySet(),
        isScreenHdr = false,
        isWideColorGamut = false,
    )
    private val wideColorSdrScreen = DisplayColorCapabilities(
        supportedHdrTypes = emptySet(),
        isScreenHdr = false,
        isWideColorGamut = true,
    )

    private val hdr10Source = VideoColorMetadata(
        colorSpace = C.COLOR_SPACE_BT2020,
        colorRange = C.COLOR_RANGE_LIMITED,
        colorTransfer = C.COLOR_TRANSFER_ST2084,
        hasHdrStaticInfo = true,
    )
    private val hlgSource = VideoColorMetadata(
        colorSpace = C.COLOR_SPACE_BT2020,
        colorRange = C.COLOR_RANGE_LIMITED,
        colorTransfer = C.COLOR_TRANSFER_HLG,
    )
    private val sdrSource = VideoColorMetadata(
        colorSpace = C.COLOR_SPACE_BT709,
        colorRange = C.COLOR_RANGE_LIMITED,
        colorTransfer = C.COLOR_TRANSFER_SDR,
    )

    @Test fun `HDR10 and HLG metadata fill missing BT2020 and limited defaults`() {
        val partialPq = VideoColorMetadata(colorTransfer = C.COLOR_TRANSFER_ST2084)
        assertTrue(partialPq.isHdr)
        assertEquals(C.COLOR_SPACE_BT2020, partialPq.effectiveColorSpace)
        assertEquals(C.COLOR_RANGE_LIMITED, partialPq.effectiveColorRange)
        assertEquals("HDR10", partialPq.formatBadge)

        val inferredPq = VideoColorMetadata(colorSpace = C.COLOR_SPACE_BT2020, hasHdrStaticInfo = true)
        assertTrue(inferredPq.isHdr)
        assertEquals(C.COLOR_TRANSFER_ST2084, inferredPq.effectiveTransfer)

        val partialHlg = VideoColorMetadata(colorTransfer = C.COLOR_TRANSFER_HLG)
        assertTrue(partialHlg.isHdr)
        assertEquals("HLG", partialHlg.formatBadge)
        assertEquals(C.COLOR_SPACE_BT2020, partialHlg.effectiveColorSpace)

        assertFalse(sdrSource.isHdr)
        assertFalse(sdrSource.isWideColor)
        assertNull(sdrSource.formatBadge)
    }

    @Test fun `display transfer capability distinguishes HDR10, HDR10+ and HLG`() {
        assertTrue(hdr10Screen.supportsTransfer(C.COLOR_TRANSFER_ST2084))
        assertFalse(hdr10Screen.supportsTransfer(C.COLOR_TRANSFER_HLG))
        assertTrue(hdr10PlusScreen.supportsTransfer(C.COLOR_TRANSFER_ST2084))
        assertTrue(hdr10AndHlgScreen.supportsTransfer(C.COLOR_TRANSFER_HLG))
        assertFalse(sdrScreen.supportsTransfer(C.COLOR_TRANSFER_ST2084))
        assertFalse(sdrScreen.supportsTransfer(C.COLOR_TRANSFER_HLG))
        assertTrue(sdrScreen.supportsTransfer(C.COLOR_TRANSFER_SDR))
    }

    @Test fun `auto mode requests SDR tone mapping only on API 31+ when display lacks the HDR transfer`() {
        assertFalse(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hdr10Source, hdr10Screen, HdrMode.AUTO, sdkInt = 34))
        assertTrue(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hdr10Source, sdrScreen, HdrMode.AUTO, sdkInt = 31))
        assertFalse(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hdr10Source, sdrScreen, HdrMode.AUTO, sdkInt = 30))
        assertTrue(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hlgSource, hdr10Screen, HdrMode.AUTO, sdkInt = 33))
        assertFalse(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hlgSource, hdr10AndHlgScreen, HdrMode.AUTO, sdkInt = 33))
        assertFalse(HdrPlaybackPolicy.shouldRequestSdrToneMapping(sdrSource, sdrScreen, HdrMode.AUTO, sdkInt = 35))
    }

    @Test fun `manual HDR modes override display detection appropriately`() {
        assertFalse(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hdr10Source, sdrScreen, HdrMode.NATIVE_HDR, sdkInt = 35))
        assertTrue(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hdr10Source, hdr10Screen, HdrMode.SDR_TONE_MAP, sdkInt = 31))
        assertFalse(HdrPlaybackPolicy.shouldRequestSdrToneMapping(hdr10Source, hdr10Screen, HdrMode.SDR_TONE_MAP, sdkInt = 30))
        assertFalse(HdrPlaybackPolicy.shouldRequestSdrToneMapping(sdrSource, hdr10Screen, HdrMode.SDR_TONE_MAP, sdkInt = 35))
    }

    @Test fun `input color patch populates BT2020 HDR defaults and SDR tone mapping request`() {
        val hdrPatch = HdrPlaybackPolicy.computeInputColorPatch(
            VideoColorMetadata(colorTransfer = C.COLOR_TRANSFER_ST2084),
            requestSdrToneMapping = true,
            sdkInt = 33,
        )
        assertEquals(MediaFormat.COLOR_STANDARD_BT2020, hdrPatch.fallbackColorStandard)
        assertEquals(MediaFormat.COLOR_RANGE_LIMITED, hdrPatch.fallbackColorRange)
        assertEquals(MediaFormat.COLOR_TRANSFER_ST2084, hdrPatch.fallbackColorTransfer)
        assertEquals(MediaFormat.COLOR_TRANSFER_SDR_VIDEO, hdrPatch.colorTransferRequest)

        val sdrPatch = HdrPlaybackPolicy.computeInputColorPatch(sdrSource, requestSdrToneMapping = false, sdkInt = 33)
        assertNull(sdrPatch.fallbackColorStandard)
        assertNull(sdrPatch.fallbackColorRange)
        assertNull(sdrPatch.fallbackColorTransfer)
        assertNull(sdrPatch.colorTransferRequest)
    }

    @Test fun `native HDR enables COLOR_MODE_HDR and keeps SDR on COLOR_MODE_DEFAULT`() {
        val hdrState = HdrPlaybackPolicy.resolveState(
            source = hdr10Source,
            output = hdr10Source,
            toneMappingRequested = false,
            toneMappingFallback = false,
            display = hdr10Screen,
            mode = HdrMode.AUTO,
        )
        assertEquals(ActivityInfo.COLOR_MODE_HDR, hdrState.windowColorMode)
        assertFalse(hdrState.toneMappedToSdr)
        assertEquals("HDR10", hdrState.badge)
        assertEquals(0f, HdrPlaybackPolicy.desiredSurfaceHdrHeadroom(hdrState, HdrMode.AUTO))

        val sdrState = HdrPlaybackPolicy.resolveState(
            source = sdrSource,
            output = sdrSource,
            toneMappingRequested = false,
            toneMappingFallback = false,
            display = hdr10Screen,
            mode = HdrMode.AUTO,
        )
        assertEquals(ActivityInfo.COLOR_MODE_DEFAULT, sdrState.windowColorMode)
        assertNull(sdrState.badge)
    }

    @Test fun `confirmed decoder SDR tone mapping keeps window in default SDR mode`() {
        val state = HdrPlaybackPolicy.resolveState(
            source = hdr10Source,
            output = sdrSource,
            toneMappingRequested = true,
            toneMappingFallback = false,
            display = hdr10Screen,
            mode = HdrMode.SDR_TONE_MAP,
        )
        assertTrue(state.toneMappedToSdr)
        assertEquals(ActivityInfo.COLOR_MODE_DEFAULT, state.windowColorMode)
        assertEquals("HDR10 → SDR", state.badge)
        assertEquals(0f, HdrPlaybackPolicy.desiredSurfaceHdrHeadroom(state, HdrMode.SDR_TONE_MAP))
    }

    @Test fun `ignored or rejected tone mapping falls back cleanly and caps Android 15 headroom when SDR was forced`() {
        val ignoredByDecoder = HdrPlaybackPolicy.resolveState(
            source = hdr10Source,
            output = hdr10Source,
            toneMappingRequested = true,
            toneMappingFallback = false,
            display = hdr10Screen,
            mode = HdrMode.SDR_TONE_MAP,
        )
        assertFalse(ignoredByDecoder.toneMappedToSdr)
        assertEquals(ActivityInfo.COLOR_MODE_HDR, ignoredByDecoder.windowColorMode)
        assertEquals("HDR10", ignoredByDecoder.badge)
        assertEquals(1f, HdrPlaybackPolicy.desiredSurfaceHdrHeadroom(ignoredByDecoder, HdrMode.SDR_TONE_MAP))

        val rejectedOnWideColorSdr = HdrPlaybackPolicy.resolveState(
            source = hlgSource,
            output = null,
            toneMappingRequested = true,
            toneMappingFallback = true,
            display = wideColorSdrScreen,
            mode = HdrMode.AUTO,
        )
        assertFalse(rejectedOnWideColorSdr.toneMappedToSdr)
        assertEquals(ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT, rejectedOnWideColorSdr.windowColorMode)
    }

    @Test fun `untagged container still enables HDR window mode once decoder reports bitstream color info`() {
        val state = HdrPlaybackPolicy.resolveState(
            source = VideoColorMetadata(),
            output = hlgSource,
            toneMappingRequested = false,
            toneMappingFallback = false,
            display = hdr10AndHlgScreen,
            mode = HdrMode.AUTO,
        )
        assertTrue(state.source.isHdr)
        assertEquals(ActivityInfo.COLOR_MODE_HDR, state.windowColorMode)
        assertEquals("HLG", state.badge)
    }

    @Test fun `wide color SDR uses wide color gamut window mode when supported`() {
        val wideSdr = VideoColorMetadata(colorSpace = C.COLOR_SPACE_BT2020, colorTransfer = C.COLOR_TRANSFER_SDR)
        val state = HdrPlaybackPolicy.resolveState(
            source = wideSdr,
            output = wideSdr,
            toneMappingRequested = false,
            toneMappingFallback = false,
            display = wideColorSdrScreen,
            mode = HdrMode.AUTO,
        )
        assertEquals(ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT, state.windowColorMode)
        assertNull(state.badge)
    }

    @Test fun `unknown preference values fall back to AUTO`() {
        assertEquals(HdrMode.AUTO, HdrMode.fromId(null))
        assertEquals(HdrMode.AUTO, HdrMode.fromId("unknown"))
        assertEquals(HdrMode.NATIVE_HDR, HdrMode.fromId("native"))
        assertEquals(HdrMode.SDR_TONE_MAP, HdrMode.fromId("sdr"))
    }
}
