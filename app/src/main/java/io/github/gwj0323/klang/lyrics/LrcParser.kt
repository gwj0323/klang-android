package io.github.gwj0323.klang.lyrics

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

data class LyricWord(val startMs: Long, val endMs: Long, val text: String)

/**
 * 一行歌词。同一时间戳的第二行视为翻译（网易云等来源常把译文合并在同一个 LRC 里）。
 * [words] 只在开启逐字歌词、而且这一行能和逐字数据对上时才有；没有就是普通逐行歌词。
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null,
    val words: List<LyricWord>? = null,
    val roma: String? = null,
) {
    /** 逐字显示用的文本：各个字拼起来（和 [text] 只可能在空白上有差别）。 */
    val wordText: String get() = words?.joinToString("") { it.text }?.trim() ?: text
}

/** LRC / 增强 LRC 解析，对应 Windows 版 LyricsService 的解析规则。 */
object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2}(?:[.:]\d{1,3})?)]""")
    private val wordTag = Regex("""<(\d{1,3}):(\d{1,2}(?:\.\d{1,3})?)>""")
    private val offsetTag = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    private data class Raw(val timeMs: Long, val text: String, val words: List<LyricWord>?)

    /** 解析一份 LRC；带 <mm:ss.xx> 逐字标记的行会同时给出 words。 */
    fun parse(text: String): List<LyricLine> {
        var offsetMs = 0L
        val raw = ArrayList<Raw>()

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val offsetMatch = offsetTag.find(line)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            val tags = timeTag.findAll(line).toList()
            if (tags.isEmpty()) continue // [ti:] [ar:] 等头信息

            val (body, words) = extractWords(timeTag.replace(line, "").trim())
            if (body.isBlank()) continue
            for (tag in tags) {
                // [offset:+500] 表示歌词整体提前 500ms
                val t = max(0L, toMs(tag.groupValues[1], tag.groupValues[2]) - offsetMs)
                raw += Raw(t, body, words?.map { it.copy(startMs = it.startMs - offsetMs, endMs = it.endMs - offsetMs) })
            }
        }

        raw.sortBy { it.timeMs } // 稳定排序：同一时间戳保持原有先后（原文在前，译文在后）

        val lines = ArrayList<LyricLine>(raw.size)
        var i = 0
        while (i < raw.size) {
            val first = raw[i]
            var j = i + 1
            while (j < raw.size && raw[j].timeMs == first.timeMs) j++
            val translation = if (j - i >= 2) raw[i + 1].text.takeIf { it != first.text } else null
            lines += LyricLine(first.timeMs, first.text, translation, first.words)
            i = j
        }
        return lines
    }

    /**
     * 解析整份歌词。分两步，互不干扰：
     * 1. 普通歌词：按 LRC 逐行解析（逐字标记一律去掉），挂上翻译 / 罗马音——关掉逐字时就是最终结果；
     * 2. 逐字（[wordByWord] 打开时）：从逐字数据里按“文字相同、时间相近”给每一行找对应的逐字时间，
     *    找到就挂上 words，找不到的行保持普通显示。行的时间、文字、翻译都不改。
     */
    fun parseBundle(bundle: io.github.gwj0323.klang.model.LyricBundle, wordByWord: Boolean = true): List<LyricLine> {
        // 逐字数据：单独的 words 优先；旧缓存 / 本地 .lrc 里逐字标记直接写在 lrc 里，也认
        val wordSource = bundle.words.ifBlank { bundle.lrc.takeIf { wordTag.containsMatchIn(it) }.orEmpty() }
        val baseSource = bundle.lrc.ifBlank { wordSource }

        var lines = parse(baseSource).map { it.copy(words = null) }
        if (lines.isEmpty()) return lines
        if (bundle.trans.isNotBlank()) {
            lines = attach(lines, parse(bundle.trans)) { line, t -> line.copy(translation = t) }
        }
        if (bundle.roma.isNotBlank()) {
            lines = attach(lines, parse(bundle.roma)) { line, r -> line.copy(roma = r) }
        }
        if (wordByWord && wordSource.isNotBlank()) {
            lines = attachWords(lines, parse(wordSource).filter { !it.words.isNullOrEmpty() })
        }
        return lines
    }

    private fun attach(main: List<LyricLine>, extra: List<LyricLine>, apply: (LyricLine, String) -> LyricLine): List<LyricLine> {
        if (extra.isEmpty()) return main
        var j = 0
        return main.map { line ->
            while (j < extra.size - 1 && extra[j + 1].timeMs <= line.timeMs + TOLERANCE_MS) j++
            val e = extra[j]
            if (abs(e.timeMs - line.timeMs) <= TOLERANCE_MS && e.text != line.text && e.text.isNotBlank()) {
                apply(line, e.text)
            } else line
        }
    }

    /** 逐字行和普通行比较用：去掉空白、标点，忽略大小写。 */
    private fun norm(s: String): String = buildString(s.length) {
        for (c in s) if (Character.isLetterOrDigit(c)) append(c.lowercaseChar())
    }

    /**
     * 给普通行挂逐字时间：在 ±[WORD_WINDOW_MS] 内找文字相同的逐字行，取时间最近的一条；
     * 每条逐字行只用一次（副歌重复时不会挂错到别的段落）。
     */
    internal fun attachWords(main: List<LyricLine>, wordLines: List<LyricLine>): List<LyricLine> {
        if (wordLines.isEmpty()) return main
        val keys = wordLines.map { norm(it.wordText) }
        val used = BooleanArray(wordLines.size)
        var from = 0
        return main.map { line ->
            val key = norm(line.text)
            if (key.isEmpty()) return@map line
            while (from < wordLines.size && wordLines[from].timeMs < line.timeMs - WORD_WINDOW_MS) from++
            var best = -1
            var bestDiff = Long.MAX_VALUE
            var k = from
            while (k < wordLines.size && wordLines[k].timeMs <= line.timeMs + WORD_WINDOW_MS) {
                val diff = abs(wordLines[k].timeMs - line.timeMs)
                if (!used[k] && keys[k] == key && diff < bestDiff) { best = k; bestDiff = diff }
                k++
            }
            if (best < 0) line else {
                used[best] = true
                line.copy(words = wordLines[best].words)
            }
        }
    }

    private const val TOLERANCE_MS = 800L
    private const val WORD_WINDOW_MS = 2500L

    /** 当前应高亮的行：最后一个 timeMs <= positionMs 的行；还没到第一行时返回 -1。 */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    /** 增强 LRC 的逐字标记：<mm:ss.xx>字<mm:ss.xx>字… */
    private fun extractWords(raw: String): Pair<String, List<LyricWord>?> {
        val tags = wordTag.findAll(raw).toList()
        if (tags.isEmpty()) return raw to null

        val words = ArrayList<LyricWord>()
        for ((i, tag) in tags.withIndex()) {
            val start = tag.range.last + 1
            val end = if (i + 1 < tags.size) tags[i + 1].range.first else raw.length
            val seg = raw.substring(start, end)
            if (seg.isEmpty()) continue // 末尾的结束标记
            val t0 = toMs(tag.groupValues[1], tag.groupValues[2])
            val t1 = if (i + 1 < tags.size) toMs(tags[i + 1].groupValues[1], tags[i + 1].groupValues[2]) else t0 + 500
            if (seg.isBlank() && words.isNotEmpty()) {
                val last = words.removeAt(words.lastIndex)
                words += last.copy(text = last.text + seg)
                continue
            }
            words += LyricWord(t0, max(t1, t0 + 50), seg)
        }
        val text = words.joinToString("") { it.text }.trim()
        return text to words.ifEmpty { null }
    }

    private fun toMs(min: String, sec: String): Long {
        val m = min.toLongOrNull() ?: 0L
        val s = sec.replace(':', '.').toDoubleOrNull() ?: 0.0
        return m * 60_000 + (s * 1000).roundToLong()
    }
}
