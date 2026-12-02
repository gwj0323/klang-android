package io.github.gwj0323.klang.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.gwj0323.klang.R
import io.github.gwj0323.klang.graph
import io.github.gwj0323.klang.playback.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 桌面小部件：封面、歌名、歌手和上一首 / 播放暂停 / 下一首。
 * 内容由播放服务在换歌、播放状态变化时推送；按钮通过广播回到这里，再连上播放服务执行。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // 首次放到桌面：先显示上次的内容（没有就是“未在播放”）
        push(context, last)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in setOf(ACTION_PLAY, ACTION_PREV, ACTION_NEXT)) return
        val pending = goAsync()
        context.graph.appScope.launch(Dispatchers.Main) {
            try {
                withTimeoutOrNull(8_000) {
                    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                    val c = MediaController.Builder(context, token).buildAsync().await()
                    try {
                        when (action) {
                            ACTION_PLAY -> {
                                if (c.isPlaying) c.pause() else {
                                    if (c.playbackState == Player.STATE_IDLE) c.prepare()
                                    if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
                                    c.play()
                                }
                            }
                            ACTION_PREV -> c.seekToPrevious()
                            ACTION_NEXT -> c.seekToNext()
                        }
                    } finally {
                        c.release()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    data class Content(val title: String?, val artist: String?, val playing: Boolean, val cover: Bitmap?)

    companion object {
        private const val ACTION_PLAY = "io.github.gwj0323.klang.widget.PLAY"
        private const val ACTION_PREV = "io.github.gwj0323.klang.widget.PREV"
        private const val ACTION_NEXT = "io.github.gwj0323.klang.widget.NEXT"

        @Volatile
        private var last = Content(null, null, false, null)

        private fun broadcast(context: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, code,
                Intent(context, PlayerWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        /** 播放服务调用：刷新所有小部件。没放小部件时什么都不做。 */
        fun push(context: Context, content: Content) {
            last = content
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isEmpty()) return
            val v = RemoteViews(context.packageName, R.layout.widget_player)
            v.setTextViewText(R.id.widget_title, content.title ?: context.getString(R.string.widget_idle))
            v.setTextViewText(R.id.widget_artist, content.artist?.ifEmpty { null } ?: context.getString(R.string.app_name))
            if (content.cover != null) v.setImageViewBitmap(R.id.widget_cover, content.cover)
            else v.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_note)
            v.setImageViewResource(R.id.widget_play, if (content.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            v.setOnClickPendingIntent(R.id.widget_play, broadcast(context, ACTION_PLAY, 1))
            v.setOnClickPendingIntent(R.id.widget_prev, broadcast(context, ACTION_PREV, 2))
            v.setOnClickPendingIntent(R.id.widget_next, broadcast(context, ACTION_NEXT, 3))
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                v.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(context, 4, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
            }
            manager.updateAppWidget(ids, v)
        }
    }
}
