package dev.xstrm.player

import android.content.Context
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.media.MediaCrypto
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import java.util.ArrayList

enum class HdrMode(val id: String, val label: String, val summary: String) {
    AUTO("auto", "自动", "HDR 屏幕优先原生显示；不支持该 HDR 格式时尝试硬件映射为 SDR"),
    NATIVE_HDR("native", "原生 HDR", "开启窗口 HDR 色彩模式，直接输出原始 HDR"),
    SDR_TONE_MAP("sdr", "映射为 SDR", "Android 12+ 请求硬件解码器将 HDR 色调映射为 SDR，适合发灰或过暗屏幕");

    companion object {
        fun fromId(id: String?): HdrMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

@OptIn(UnstableApi::class)
data class DisplayColorCapabilities(
    val supportedHdrTypes: Set<Int> = emptySet(),
    val isScreenHdr: Boolean = false,
    val isWideColorGamut: Boolean = false,
) {
    val supportsAnyHdr: Boolean get() = supportedHdrTypes.isNotEmpty() || isScreenHdr

    fun supportsTransfer(colorTransfer: Int): Boolean = when (colorTransfer) {
        C.COLOR_TRANSFER_ST2084 -> HDR_TYPE_HDR10 in supportedHdrTypes || HDR_TYPE_HDR10_PLUS in supportedHdrTypes
        C.COLOR_TRANSFER_HLG -> HDR_TYPE_HLG in supportedHdrTypes
        else -> true
    }

    fun summaryLabel(): String {
        val formats = buildList {
            if (HDR_TYPE_HDR10_PLUS in supportedHdrTypes) add("HDR10+")
            else if (HDR_TYPE_HDR10 in supportedHdrTypes) add("HDR10")
            if (HDR_TYPE_HLG in supportedHdrTypes) add("HLG")
            if (HDR_TYPE_DOLBY_VISION in supportedHdrTypes) add("杜比视界")
        }
        return when {
            formats.isNotEmpty() -> "屏幕支持 ${formats.joinToString(" / ")}"
            isScreenHdr -> "屏幕支持 HDR"
            isWideColorGamut -> "屏幕仅支持 SDR（广色域）"
            else -> "屏幕仅支持 SDR"
        }
    }

    companion object {
        const val HDR_TYPE_DOLBY_VISION = Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION
        const val HDR_TYPE_HDR10 = Display.HdrCapabilities.HDR_TYPE_HDR10
        const val HDR_TYPE_HLG = Display.HdrCapabilities.HDR_TYPE_HLG
        const val HDR_TYPE_HDR10_PLUS = 4

        fun detect(context: Context): DisplayColorCapabilities {
            val display = if (Build.VERSION.SDK_INT >= 30) {
                try { context.display } catch (_: UnsupportedOperationException) { null }
            } else {
                null
            } ?: context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
            val hdrTypes = when {
                display == null -> emptySet()
                Build.VERSION.SDK_INT >= 34 -> display.mode?.supportedHdrTypes?.toSet().orEmpty()
                else -> @Suppress("DEPRECATION") display.hdrCapabilities?.supportedHdrTypes?.toSet().orEmpty()
            }
            val config = context.resources.configuration
            val isScreenHdr = config.isScreenHdr || (display?.isHdr == true)
            val isWideColorGamut = config.isScreenWideColorGamut || (display?.isWideColorGamut == true)
            return DisplayColorCapabilities(hdrTypes, isScreenHdr, isWideColorGamut)
        }
    }
}

@OptIn(UnstableApi::class)
data class VideoColorMetadata(
    val colorSpace: Int = Format.NO_VALUE,
    val colorRange: Int = Format.NO_VALUE,
    val colorTransfer: Int = Format.NO_VALUE,
    val hasHdrStaticInfo: Boolean = false,
) {
    /** Infer PQ only when BT.2020 and HDR10 static mastering metadata are both present without a transfer tag. */
    val effectiveTransfer: Int
        get() = when {
            colorTransfer != Format.NO_VALUE -> colorTransfer
            colorSpace == C.COLOR_SPACE_BT2020 && hasHdrStaticInfo -> C.COLOR_TRANSFER_ST2084
            else -> Format.NO_VALUE
        }

    val effectiveColorSpace: Int
        get() = when {
            colorSpace != Format.NO_VALUE -> colorSpace
            isHdrTransfer(effectiveTransfer) -> C.COLOR_SPACE_BT2020
            else -> Format.NO_VALUE
        }

    val effectiveColorRange: Int
        get() = when {
            colorRange != Format.NO_VALUE -> colorRange
            isHdrTransfer(effectiveTransfer) -> C.COLOR_RANGE_LIMITED
            else -> Format.NO_VALUE
        }

    val isHdr: Boolean get() = isHdrTransfer(effectiveTransfer)
    val isWideColor: Boolean get() = isHdr || effectiveColorSpace == C.COLOR_SPACE_BT2020

    val formatBadge: String?
        get() = when (effectiveTransfer) {
            C.COLOR_TRANSFER_ST2084 -> "HDR10"
            C.COLOR_TRANSFER_HLG -> "HLG"
            else -> null
        }

    companion object {
        fun isHdrTransfer(transfer: Int): Boolean =
            transfer == C.COLOR_TRANSFER_ST2084 || transfer == C.COLOR_TRANSFER_HLG

        fun from(colorInfo: ColorInfo?): VideoColorMetadata = if (colorInfo == null) {
            VideoColorMetadata()
        } else {
            VideoColorMetadata(
                colorSpace = colorInfo.colorSpace,
                colorRange = colorInfo.colorRange,
                colorTransfer = colorInfo.colorTransfer,
                hasHdrStaticInfo = colorInfo.hdrStaticInfo?.isNotEmpty() == true,
            )
        }
    }
}

data class VideoColorState(
    val source: VideoColorMetadata = VideoColorMetadata(),
    val output: VideoColorMetadata? = null,
    val windowColorMode: Int = ActivityInfo.COLOR_MODE_DEFAULT,
    val toneMappingRequested: Boolean = false,
    val toneMappedToSdr: Boolean = false,
    val toneMappingFallback: Boolean = false,
    val badge: String? = null,
    val detail: String = "当前画面：SDR",
)

data class InputColorPatch(
    val fallbackColorStandard: Int? = null,
    val fallbackColorRange: Int? = null,
    val fallbackColorTransfer: Int? = null,
    val colorTransferRequest: Int? = null,
)

@OptIn(UnstableApi::class)
object HdrPlaybackPolicy {
    fun shouldRequestSdrToneMapping(
        source: VideoColorMetadata,
        display: DisplayColorCapabilities,
        mode: HdrMode,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        if (sdkInt < 31 || !source.isHdr) return false
        return when (mode) {
            HdrMode.NATIVE_HDR -> false
            HdrMode.SDR_TONE_MAP -> true
            HdrMode.AUTO -> !display.supportsTransfer(source.effectiveTransfer)
        }
    }

    fun computeInputColorPatch(
        source: VideoColorMetadata,
        requestSdrToneMapping: Boolean,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): InputColorPatch {
        val fallbackStandard = if (source.isHdr && source.effectiveColorSpace == C.COLOR_SPACE_BT2020) {
            MediaFormat.COLOR_STANDARD_BT2020
        } else {
            null
        }
        val fallbackRange = if (source.isHdr && source.effectiveColorRange == C.COLOR_RANGE_LIMITED) {
            MediaFormat.COLOR_RANGE_LIMITED
        } else {
            null
        }
        val fallbackTransfer = if (source.isHdr) {
            when (source.effectiveTransfer) {
                C.COLOR_TRANSFER_ST2084 -> MediaFormat.COLOR_TRANSFER_ST2084
                C.COLOR_TRANSFER_HLG -> MediaFormat.COLOR_TRANSFER_HLG
                else -> null
            }
        } else {
            null
        }
        val transferRequest = if (requestSdrToneMapping && sdkInt >= 31) {
            MediaFormat.COLOR_TRANSFER_SDR_VIDEO
        } else {
            null
        }
        return InputColorPatch(fallbackStandard, fallbackRange, fallbackTransfer, transferRequest)
    }

    fun applyInputColorConfiguration(
        mediaFormat: MediaFormat,
        source: VideoColorMetadata,
        requestSdrToneMapping: Boolean,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        val patch = computeInputColorPatch(source, requestSdrToneMapping, sdkInt)
        if (patch.fallbackColorStandard != null && !mediaFormat.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
            mediaFormat.setInteger(MediaFormat.KEY_COLOR_STANDARD, patch.fallbackColorStandard)
        }
        if (patch.fallbackColorRange != null && !mediaFormat.containsKey(MediaFormat.KEY_COLOR_RANGE)) {
            mediaFormat.setInteger(MediaFormat.KEY_COLOR_RANGE, patch.fallbackColorRange)
        }
        if (patch.fallbackColorTransfer != null && !mediaFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
            mediaFormat.setInteger(MediaFormat.KEY_COLOR_TRANSFER, patch.fallbackColorTransfer)
        }
        if (patch.colorTransferRequest != null && Build.VERSION.SDK_INT >= 31) {
            mediaFormat.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, patch.colorTransferRequest)
        }
    }

    fun resolveState(
        source: VideoColorMetadata,
        output: VideoColorMetadata?,
        toneMappingRequested: Boolean,
        toneMappingFallback: Boolean,
        display: DisplayColorCapabilities,
        mode: HdrMode,
    ): VideoColorState {
        val effectiveSource = when {
            source.isHdr -> source
            output != null && output.isHdr -> output
            output != null && output.isWideColor && !source.isWideColor -> output
            else -> source
        }
        val activeToneMappingRequest = toneMappingRequested && !toneMappingFallback
        val toneMappedToSdr: Boolean
        val outputIsHdr: Boolean
        when {
            !effectiveSource.isHdr -> {
                toneMappedToSdr = false
                outputIsHdr = false
            }
            output == null -> {
                toneMappedToSdr = activeToneMappingRequest
                outputIsHdr = !toneMappedToSdr
            }
            output.isHdr -> {
                toneMappedToSdr = false
                outputIsHdr = true
            }
            activeToneMappingRequest && output.colorTransfer == C.COLOR_TRANSFER_SDR -> {
                toneMappedToSdr = true
                outputIsHdr = false
            }
            activeToneMappingRequest && output.colorTransfer == Format.NO_VALUE -> {
                toneMappedToSdr = true
                outputIsHdr = false
            }
            else -> {
                toneMappedToSdr = false
                outputIsHdr = effectiveSource.isHdr
            }
        }

        val outputIsWideColor = outputIsHdr || (output ?: effectiveSource).isWideColor && !toneMappedToSdr
        val windowColorMode = when {
            toneMappedToSdr -> ActivityInfo.COLOR_MODE_DEFAULT
            outputIsHdr -> when {
                mode == HdrMode.NATIVE_HDR || display.supportsAnyHdr -> ActivityInfo.COLOR_MODE_HDR
                display.isWideColorGamut -> ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
                else -> ActivityInfo.COLOR_MODE_DEFAULT
            }
            outputIsWideColor && display.isWideColorGamut -> ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
            else -> ActivityInfo.COLOR_MODE_DEFAULT
        }

        val formatName = effectiveSource.formatBadge
        val badge = when {
            formatName == null -> null
            toneMappedToSdr -> "$formatName → SDR"
            else -> formatName
        }
        val detail = when {
            formatName == null && windowColorMode == ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT -> "当前画面：广色域 SDR"
            formatName == null -> "当前画面：SDR"
            toneMappedToSdr -> "当前画面：$formatName · 已启用硬件 SDR 色调映射"
            windowColorMode == ActivityInfo.COLOR_MODE_HDR && toneMappingRequested ->
                "当前画面：$formatName · 解码器不支持硬件 SDR 映射，已回退窗口 HDR 模式"
            windowColorMode == ActivityInfo.COLOR_MODE_HDR -> "当前画面：$formatName · 已启用窗口 HDR 模式"
            toneMappingRequested -> "当前画面：$formatName · 当前设备未启用硬件 SDR 映射"
            windowColorMode == ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT -> "当前画面：$formatName · 广色域模式"
            else -> "当前画面：$formatName · 标准显示模式"
        }
        return VideoColorState(
            source = effectiveSource,
            output = output,
            windowColorMode = windowColorMode,
            toneMappingRequested = toneMappingRequested,
            toneMappedToSdr = toneMappedToSdr,
            toneMappingFallback = toneMappingFallback,
            badge = badge,
            detail = detail,
        )
    }

    /** Android 15+ SurfaceView headroom: 1.0f caps HDR to SDR when SDR mode was requested without codec tone-mapping; 0f resets to full system HDR. */
    fun desiredSurfaceHdrHeadroom(state: VideoColorState, mode: HdrMode): Float =
        if (state.source.isHdr && !state.toneMappedToSdr && mode == HdrMode.SDR_TONE_MAP) 1f else 0f
}

@OptIn(UnstableApi::class)
class HdrRenderersFactory(
    context: Context,
    private val displayCapabilitiesProvider: () -> DisplayColorCapabilities,
    private val hdrModeProvider: () -> HdrMode,
    private val onColorStateChanged: (VideoColorState) -> Unit,
) : DefaultRenderersFactory(context) {
    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        var activeRenderer: HdrMediaCodecVideoRenderer? = null
        val safeAdapterFactory = ToneMappingFallbackCodecAdapterFactory(codecAdapterFactory) {
            activeRenderer?.onToneMappingConfigureRejected()
        }
        val renderer = HdrMediaCodecVideoRenderer(
            context = context,
            codecAdapterFactory = safeAdapterFactory,
            mediaCodecSelector = mediaCodecSelector,
            allowedJoiningTimeMs = allowedVideoJoiningTimeMs,
            enableDecoderFallback = enableDecoderFallback,
            callbackHandler = eventHandler,
            eventListener = eventListener,
            displayCapabilitiesProvider = displayCapabilitiesProvider,
            hdrModeProvider = hdrModeProvider,
            onColorStateChanged = onColorStateChanged,
        )
        activeRenderer = renderer
        out.add(renderer)
    }
}

@OptIn(UnstableApi::class)
private class ToneMappingFallbackCodecAdapterFactory(
    private val delegate: MediaCodecAdapter.Factory,
    private val onToneMappingRejected: () -> Unit,
) : MediaCodecAdapter.Factory {
    override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
        val requestedToneMap = Build.VERSION.SDK_INT >= 31 &&
            configuration.mediaFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER_REQUEST)
        return try {
            delegate.createAdapter(configuration)
        } catch (error: Exception) {
            if (!requestedToneMap) throw error
            if (Build.VERSION.SDK_INT >= 31) {
                configuration.mediaFormat.removeKey(MediaFormat.KEY_COLOR_TRANSFER_REQUEST)
            }
            val fallback = delegate.createAdapter(configuration)
            onToneMappingRejected()
            fallback
        }
    }
}

@OptIn(UnstableApi::class)
private class HdrMediaCodecVideoRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    allowedJoiningTimeMs: Long,
    enableDecoderFallback: Boolean,
    private val callbackHandler: Handler,
    eventListener: VideoRendererEventListener,
    private val displayCapabilitiesProvider: () -> DisplayColorCapabilities,
    private val hdrModeProvider: () -> HdrMode,
    private val onColorStateChanged: (VideoColorState) -> Unit,
) : MediaCodecVideoRenderer(
    Builder(context)
        .setCodecAdapterFactory(codecAdapterFactory)
        .setMediaCodecSelector(mediaCodecSelector)
        .setAllowedJoiningTimeMs(allowedJoiningTimeMs)
        .setEnableDecoderFallback(enableDecoderFallback)
        .setEventHandler(callbackHandler)
        .setEventListener(eventListener)
        .setMaxDroppedFramesToNotify(DefaultRenderersFactory.MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY),
) {
    private var lastSource = VideoColorMetadata()
    private var toneMappingRequested = false
    private var toneMappingFallback = false

    override fun getMediaCodecConfiguration(
        codecInfo: MediaCodecInfo,
        format: Format,
        crypto: MediaCrypto?,
        codecOperatingRate: Float,
    ): MediaCodecAdapter.Configuration {
        val configuration = super.getMediaCodecConfiguration(codecInfo, format, crypto, codecOperatingRate)
        val source = VideoColorMetadata.from(format.colorInfo)
        val display = displayCapabilitiesProvider()
        val mode = hdrModeProvider()
        val requestToneMap = HdrPlaybackPolicy.shouldRequestSdrToneMapping(source, display, mode)
        lastSource = source
        toneMappingRequested = requestToneMap
        toneMappingFallback = false
        HdrPlaybackPolicy.applyInputColorConfiguration(configuration.mediaFormat, source, requestToneMap)
        publishState(output = null, display = display, mode = mode)
        return configuration
    }

    override fun onOutputFormatChanged(format: Format, mediaFormat: MediaFormat?) {
        super.onOutputFormatChanged(format, mediaFormat)
        val source = VideoColorMetadata.from(format.colorInfo).let { if (it.isHdr || it.isWideColor) it else lastSource }
        lastSource = source
        val output = mediaFormat?.let { VideoColorMetadata.from(MediaFormatUtil.getColorInfo(it)) }
        publishState(output = output, display = displayCapabilitiesProvider(), mode = hdrModeProvider())
    }

    fun onToneMappingConfigureRejected() {
        toneMappingFallback = true
        publishState(output = null, display = displayCapabilitiesProvider(), mode = hdrModeProvider())
    }

    private fun publishState(output: VideoColorMetadata?, display: DisplayColorCapabilities, mode: HdrMode) {
        val resolved = HdrPlaybackPolicy.resolveState(
            source = lastSource,
            output = output,
            toneMappingRequested = toneMappingRequested,
            toneMappingFallback = toneMappingFallback,
            display = display,
            mode = mode,
        )
        callbackHandler.post { onColorStateChanged(resolved) }
    }
}
