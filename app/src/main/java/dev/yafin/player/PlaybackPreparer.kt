package dev.yafin.player

import dev.yafin.data.JellyfinApi
import dev.yafin.data.LibraryItem
import dev.yafin.data.PlaybackMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class PreparedPlayback(val item: LibraryItem, val plan: PlaybackPlan)

/** Fresh resume data on entry; retries and track/HDR changes reuse the same details. */
class PlaybackPreparer(private val api: JellyfinApi, private val itemId: String) {
    private var cachedItem: LibraryItem? = null

    suspend fun prepare(
        mode: PlaybackMode,
        maxBitrate: Int,
        audioIndex: Int? = null,
        subtitleIndex: Int? = null,
        sourceId: String? = null,
    ): PreparedPlayback = coroutineScope {
        val details = async { cachedItem ?: api.item(itemId).also { cachedItem = it } }
        val info = async { api.playbackInfo(itemId, mode, maxBitrate, audioIndex, subtitleIndex, sourceId) }
        PreparedPlayback(details.await(), PlaybackResolver.resolve(api, itemId, info.await(), mode, sourceId))
    }
}
