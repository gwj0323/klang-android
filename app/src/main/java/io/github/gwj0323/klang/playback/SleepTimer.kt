package io.github.gwj0323.klang.playback

import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 睡眠定时，挂在进程级的 AppGraph 上，由播放服务提供播放器。
 * 以前放在 ViewModel 里：界面被系统回收（后台久了、内存紧张、划掉最近任务）后计时就没了，音乐会一直放下去。
 */
class SleepTimer(private val scope: CoroutineScope) {
    private val _at = MutableStateFlow(0L)
    /** 到点的 elapsedRealtime 毫秒数；0 表示未设定。 */
    val at: StateFlow<Long> = _at.asStateFlow()

    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val finished: SharedFlow<Unit> = _finished.asSharedFlow()

    private var job: Job? = null
    @Volatile private var player: Player? = null

    fun attach(p: Player) { player = p }
    fun detach(p: Player) { if (player === p) player = null }

    fun set(minutes: Int) {
        job?.cancel()
        if (minutes <= 0) {
            _at.value = 0
            return
        }
        val target = SystemClock.elapsedRealtime() + minutes * 60_000L
        _at.value = target
        job = scope.launch {
            while (SystemClock.elapsedRealtime() < target) delay(1000)
            launch(Dispatchers.Main) { player?.pause() }.join()
            _at.value = 0
            _finished.tryEmit(Unit)
        }
    }
}
