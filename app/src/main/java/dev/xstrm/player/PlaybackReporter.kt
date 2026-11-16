package dev.xstrm.player

import dev.xstrm.data.JellyfinApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Playback start, progress and stop are sent in order, including after the activity closes. */
class PlaybackReporter(
    private val api: JellyfinApi,
    private val itemId: String,
    private val plan: PlaybackPlan,
    private val onSync: (Boolean) -> Unit,
) {
    private data class Event(val type: String, val position: Long, val paused: Boolean, val seekable: Boolean)
    private val events = Channel<Event>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false
    private var closed = false

    init {
        scope.launch {
            try {
                for (event in events) {
                    try {
                        if (event.type != "Cleanup") api.reportPlayback(event.type, itemId, plan.source.id, plan.playSessionId,
                            plan.method.wireName, event.position, event.paused, event.seekable)
                        withContext(Dispatchers.Main) { onSync(true) }
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        withContext(Dispatchers.Main) { onSync(false) }
                    }
                    if (event.type == "Stopped" || event.type == "Cleanup") {
                        if (plan.method == PlayMethod.TRANSCODE) {
                            try { api.stopTranscoding(plan.playSessionId) } catch (error: Exception) { if (error is CancellationException) throw error }
                        }
                        break
                    }
                }
            } finally { events.close(); scope.cancel() }
        }
    }

    fun start(position: Long, paused: Boolean, seekable: Boolean) {
        if (started || closed) return
        started = true
        events.trySend(Event("", position, paused, seekable))
    }

    fun progress(position: Long, paused: Boolean, seekable: Boolean) {
        if (started && !closed) events.trySend(Event("Progress", position, paused, seekable))
    }

    fun stop(position: Long, seekable: Boolean) {
        if (closed) return
        closed = true
        events.trySend(Event(if (started) "Stopped" else "Cleanup", position, true, seekable))
    }
}
