package io.github.gwj0323.klang.playback

import android.os.SystemClock
import androidx.media3.common.Player
import io.github.gwj0323.klang.AppGraph
import io.github.gwj0323.klang.data.PlayRecord
import io.github.gwj0323.klang.data.QueueSnapshot
import io.github.gwj0323.klang.model.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 挂在播放服务的播放器上（界面关掉后台播放时也在）：
 * - 记录收听（实际听了多久，暂停和拖动不算），换歌时写一条；
 * - 保存播放队列和进度快照，重启后恢复。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SessionRecorder(private val graph: AppGraph, private val player: Player) : Player.Listener {

    private var song: Song? = null
    private var listenedMs = 0L
    private var tickAt = 0L
    private var ticker: Job? = null

    fun start() {
        player.addListener(this)
        ticker = graph.appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            while (isActive) {
                delay(10_000)
                if (player.isPlaying) saveQueue()
            }
        }
    }

    fun stop() {
        account()
        flushRecord()
        saveQueue()
        player.removeListener(this)
        ticker?.cancel()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        account()
        val current = player.currentMediaItem?.let(Song::fromMediaItem)
        if (current?.key != song?.key) {
            flushRecord()
            song = current
        }
        tickAt = if (player.isPlaying) SystemClock.elapsedRealtime() else 0L
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) saveQueue()
    }

    private fun account() {
        if (tickAt > 0) {
            val now = SystemClock.elapsedRealtime()
            listenedMs += now - tickAt
            tickAt = now
        }
    }

    private fun flushRecord() {
        val prev = song
        if (prev != null && listenedMs >= 10_000) {
            val dur = prev.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
            val r = PlayRecord(prev, System.currentTimeMillis(), listenedMs, listenedMs >= dur * 0.8)
            graph.appScope.launch { graph.history.append(r) }
        }
        listenedMs = 0
    }

    private fun saveQueue() {
        val n = player.mediaItemCount
        if (n == 0) return
        val songs = (0 until n).mapNotNull { Song.fromMediaItem(player.getMediaItemAt(it)) }
        if (songs.isEmpty()) return
        val snap = QueueSnapshot(songs, player.currentMediaItemIndex.coerceIn(0, songs.lastIndex), player.currentPosition.coerceAtLeast(0))
        graph.appScope.launch { graph.queueStore.save(snap) }
    }
}
