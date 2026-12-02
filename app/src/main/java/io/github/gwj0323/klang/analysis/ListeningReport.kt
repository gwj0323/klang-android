package io.github.gwj0323.klang.analysis

import io.github.gwj0323.klang.data.PlayRecord
import io.github.gwj0323.klang.model.Song
import java.util.Calendar

/** 从收听记录统计一段时间的听歌报告，对应 Windows 版 ListeningReport。 */
data class ListeningReport(
    val plays: Int,
    val seconds: Long,
    val songs: Int,
    val artists: Int,
    val activeDays: Int,
    val newSongs: Int,
    val topSongs: List<Triple<Song, Int, Long>>,
    val topArtists: List<Triple<String, Int, Long>>,
    val hours: DoubleArray,
    val busiestDay: Pair<Long, Long>?,
    val lateNight: Pair<Long, Song>?,
) {
    val isEmpty: Boolean get() = plays == 0

    /** 收听最集中的三小时（起点）；没有数据时为 -1。 */
    fun peakHour(): Int {
        if (seconds <= 0) return -1
        return (0 until 24).maxBy { h -> hours[h] + hours[(h + 1) % 24] + hours[(h + 2) % 24] }
    }

    companion object {
        private val separators = Regex("""\s*(?:/|、|;|；|&|feat\.|ft\.)\s*""", RegexOption.IGNORE_CASE)

        fun splitArtists(artist: String): List<String> =
            artist.split(separators).map { it.trim() }.filter { it.isNotEmpty() && it != "未知歌手" }.distinct()

        /** 同一首歌：本地和云端的键不同，按“标题 + 歌手”合并。 */
        private fun songKey(s: Song) = if (s.title.isBlank()) s.key else (s.title.trim() + "\u0001" + s.artist.trim()).lowercase()

        /** 统计 [fromMs, toMs) 内的记录；all 用来判断哪些歌是第一次听。 */
        fun build(all: List<PlayRecord>, fromMs: Long, toMs: Long): ListeningReport {
            val inRange = all.filter { it.atMs in fromMs until toMs }
            val firstSeen = HashMap<String, Long>()
            all.sortedBy { it.atMs }.forEach { firstSeen.putIfAbsent(songKey(it.song), it.atMs) }

            val songs = inRange.groupBy { songKey(it.song) }
                .map { (_, g) -> Triple(g.last().song, g.size, g.sumOf { it.listenedMs } / 1000) }
                .sortedWith(compareByDescending<Triple<Song, Int, Long>> { it.second }.thenByDescending { it.third })

            val artistMap = HashMap<String, Pair<Int, Long>>()
            inRange.forEach { r ->
                splitArtists(r.song.artist).forEach { a ->
                    val v = artistMap[a] ?: (0 to 0L)
                    artistMap[a] = (v.first + 1) to (v.second + r.listenedMs / 1000)
                }
            }
            val artists = artistMap.map { Triple(it.key, it.value.first, it.value.second) }
                .sortedWith(compareByDescending<Triple<String, Int, Long>> { it.third }.thenByDescending { it.second })

            val hours = DoubleArray(24)
            val days = HashMap<Long, Long>()
            var late: Pair<Long, Song>? = null
            val cal = Calendar.getInstance()
            inRange.forEach { r ->
                cal.timeInMillis = r.atMs
                val h = cal.get(Calendar.HOUR_OF_DAY)
                hours[h] += r.listenedMs / 1000.0
                val day = Calendar.getInstance().apply {
                    timeInMillis = r.atMs
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                days[day] = (days[day] ?: 0L) + r.listenedMs / 1000
                if (h < 5) {
                    val minuteOfDay = h * 60 + cal.get(Calendar.MINUTE)
                    val prev = late?.let { Calendar.getInstance().apply { timeInMillis = it.first }.let { c -> c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE) } }
                    if (prev == null || minuteOfDay > prev) late = r.atMs to r.song
                }
            }
            return ListeningReport(
                plays = inRange.size,
                seconds = inRange.sumOf { it.listenedMs } / 1000,
                songs = songs.size,
                artists = artistMap.size,
                activeDays = days.size,
                newSongs = songs.count { (firstSeen[songKey(it.first)] ?: 0L) >= fromMs },
                topSongs = songs.take(10),
                topArtists = artists.take(10),
                hours = hours,
                busiestDay = days.maxByOrNull { it.value }?.let { it.key to it.value },
                lateNight = late,
            )
        }
    }
}
