package dev.yafin.player

import dev.yafin.data.JellyfinApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Start and Stop outlive the activity. Only the latest pending progress matters. */
class PlaybackReporter(
    private val api: JellyfinApi,
    private val itemId: String,
    private val plan: PlaybackPlan,
    private val onSync: (Boolean) -> Unit,
) {
    private data class Snapshot(val position: Long, val paused: Boolean, val seekable: Boolean)
    private val first = CompletableDeferred<Snapshot?>()
    private val last = CompletableDeferred<Snapshot>()
    private val updates = Channel<Snapshot>(Channel.CONFLATED)

    init {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val start = first.await()
                var success = true
                if (start != null) {
                    notifySync(report("", start))
                    val progress = launch {
                        for (snapshot in updates) {
                            notifySync(report("Progress", snapshot))
                        }
                    }
                    val stop = last.await()
                    progress.cancelAndJoin()
                    success = report("Stopped", stop)
                }
                if (plan.method == PlayMethod.TRANSCODE) {
                    val cleaned = retry(2) { api.stopTranscoding(plan.playSessionId) }
                    success = success && cleaned
                }
                if (start != null || plan.method == PlayMethod.TRANSCODE) notifySync(success)
            } finally {
                updates.cancel()
            }
        }
    }

    private suspend fun report(type: String, snapshot: Snapshot): Boolean =
        retry(if (type == "Progress") 1 else 2) {
            api.reportPlayback(type, itemId, plan.source.id, plan.playSessionId,
                plan.method.wireName, snapshot.position, snapshot.paused, snapshot.seekable)
        }

    private suspend fun retry(retries: Int, send: suspend () -> Unit): Boolean {
        for (attempt in 0..retries) {
            try {
                send()
                return true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (attempt < retries) delay(500)
            }
        }
        return false
    }

    private suspend fun notifySync(success: Boolean) = withContext(Dispatchers.Main) { onSync(success) }

    @Synchronized fun start(position: Long, paused: Boolean, seekable: Boolean) {
        if (!first.isCompleted) first.complete(Snapshot(position, paused, seekable))
    }

    @Synchronized fun progress(position: Long, paused: Boolean, seekable: Boolean) {
        if (first.isCompleted && !last.isCompleted) updates.trySend(Snapshot(position, paused, seekable))
    }

    @Synchronized fun stop(position: Long, seekable: Boolean) {
        if (last.isCompleted) return
        last.complete(Snapshot(position, true, seekable))
        updates.cancel()
        first.complete(null)
    }
}
