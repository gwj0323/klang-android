package io.github.gwj0323.klang.cloud.bili

/**
 * B 站视频标题 → 歌名 / 歌手。视频标题常见写法：
 * 「【中字】周杰伦《晴天》4K 现场」「周杰伦 - 晴天」「【周杰伦】晴天（Live）」「YOASOBI「KILLA」Official Music Video」……
 * 规则尽量保守：认不出来时宁可保留原标题（去掉明显的修饰词），歌手退回 UP 主名。
 */
object BiliTitle {
    data class Parsed(val title: String, val artist: String?)

    /** 修饰词：出现在括号里或单独成词时去掉。 */
    private val noise = listOf(
        "中字", "中文字幕", "中日字幕", "中英字幕", "双语", "字幕", "特效字幕", "官方", "官方MV", "MV", "PV", "Official", "official",
        "4K", "8K", "2K", "1080P", "1080p", "720P", "60帧", "60FPS", "120帧", "HiRes", "Hi-Res", "HIRES", "无损", "无损音质", "高音质", "高清", "超清", "蓝光",
        "完整版", "纯享版", "纯享", "Live", "LIVE", "live", "现场", "现场版", "Cover", "cover", "COVER", "翻唱", "伴奏", "歌词", "动态歌词", "附歌词", "歌词版",
        "循环", "单曲循环", "杜比", "Dolby", "杜比全景声", "首发", "音频", "音乐", "推荐", "神曲", "热门", "重制", "修复", "AI修复",
        "THE FIRST TAKE", "FIRST TAKE", "lyrics", "lyric",
    )
    private val noiseLower = noise.map { it.lowercase() }

    /** 英文视频后缀词组（整段去掉）。 */
    private val phraseNoise = Regex(
        "\\b(official\\s+)?(music\\s+video|lyric\\s+video|lyrics\\s+video|audio|visualizer|mv)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val bracket = Regex("[【\\[(（「『]([^】\\])）」』]*)[】\\])）」』]")
    private val resolution = Regex("^\\d{3,4}[pP]$")
    private val cjk = Regex("[\\u3040-\\u30ff\\u4e00-\\u9fff]")
    /** 末尾的纯拉丁字母括号（日文歌名后的罗马音）。 */
    private val trailingRomaji = Regex("\\s*[(（][A-Za-z][A-Za-z\\s'’.,!?-]*[)）]\\s*$")

    fun stripTags(s: String): String = s.replace(Regex("<[^>]+>"), "")

    fun unescape(s: String): String = s
        .replace(Regex("&#x([0-9a-fA-F]{1,6});")) { m -> m.groupValues[1].toInt(16).toCodePointString(m.value) }
        .replace(Regex("&#(\\d{1,7});")) { m -> m.groupValues[1].toInt().toCodePointString(m.value) }
        .replace("&quot;", "\"").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace("&amp;", "&")

    private fun Int.toCodePointString(fallback: String): String =
        if (Character.isValidCodePoint(this)) String(Character.toChars(this)) else fallback

    fun plain(s: String): String = unescape(stripTags(s)).trim()

    /** 英文修饰词按整词匹配（免得「Oliver」里的 live、「Discover」里的 cover 被误判），中文按包含。 */
    private val noiseMatchers: List<(String) -> Boolean> = noiseLower.distinct().map { n ->
        if (n.all { it.code < 128 }) {
            val rx = Regex("(?<![a-z0-9])" + Regex.escape(n) + "(?![a-z0-9])")
            ({ s: String -> rx.containsMatchIn(s) })
        } else {
            ({ s: String -> s.contains(n) })
        }
    }

    private fun isNoise(inner: String): Boolean {
        val l = inner.lowercase().trim()
        if (l.isEmpty()) return true
        if (resolution.matches(l)) return true
        if (l.contains("原唱")) return true
        return noiseMatchers.any { it(l) }
    }

    /** 「（原唱：YOASOBI）」里的原唱歌手。 */
    private val originalSinger = Regex("[(（\\[【]\\s*原唱\\s*[:：]?\\s*([^)）\\]】]{1,30})[)）\\]】]")

    /** 去掉含修饰词的括号段、英文后缀词组和单独的修饰词。 */
    private fun cleanNoise(s: String): String {
        var t = bracket.replace(s) { m -> if (isNoise(m.groupValues[1])) " " else m.value }
        t = phraseNoise.replace(t, " ")
        t = t.split(Regex("\\s+")).filterNot { tok -> tok.isNotEmpty() && (noiseLower.contains(tok.lowercase()) || resolution.matches(tok)) }.joinToString(" ")
        return t.trim().trim('-', '|', '｜', '/', '·', ' ', '@')
    }

    /** 歌名收尾：日文 / 中文歌名后面跟着的罗马音括号去掉。 */
    private fun tidyTitle(s: String): String {
        val t = s.trim()
        if (cjk.containsMatchIn(t)) {
            val stripped = trailingRomaji.replace(t, "")
            if (stripped.isNotBlank()) return stripped.trim()
        }
        return t
    }

    /** 一段文字开头的名字：到第一个括号或空白为止（「YOASOBI (ヨアソビ)」→ YOASOBI）。 */
    private fun leadingName(s: String): String? {
        val t = s.trim()
        bracket.find(t)?.takeIf { it.range.first == 0 }?.let { m ->
            return m.groupValues[1].trim().takeIf { it.isNotEmpty() && it.length <= 30 && !isNoise(it) }
        }
        val name = t.split(Regex("[\\s【\\[(（「『《]")).firstOrNull()?.trim('-', '|', '｜', ':', '：', '·')
        return name?.takeIf { it.length in 1..30 }
    }

    private fun artistFrom(before: String): String? {
        val t = cleanNoise(before).trim('【', '】', '[', ']', ' ', '-', '|', '｜', ':', '：')
        if (t.isEmpty()) return null
        return leadingName(t)
    }

    fun parse(raw: String, uploader: String): Parsed {
        val full = plain(raw)
        // 1) 书名号最可靠
        Regex("《([^》]+)》").find(full)?.let { m ->
            val name = cleanNoise(m.groupValues[1]).ifBlank { m.groupValues[1].trim() }
            return Parsed(tidyTitle(name), artistFrom(full.substring(0, m.range.first)))
        }
        // 2) 日文引号「歌名」/『歌名』（跳过「THE FIRST TAKE」这类修饰），前面要有歌手名
        Regex("[「『]([^」』]+)[」』]").findAll(full).firstOrNull { !isNoise(it.groupValues[1]) }?.let { m ->
            val before = full.substring(0, m.range.first)
            val artist = artistFrom(before)
            if (artist != null) return Parsed(tidyTitle(cleanNoise(m.groupValues[1]).ifBlank { m.groupValues[1].trim() }), artist)
        }
        var t = cleanNoise(full)
        // 3) 开头的【…】：后面很短时是歌手（【周杰伦】晴天）；后面是一长串说明时更可能是歌名
        var bracketArtist: String? = null
        Regex("^[【\\[]([^】\\]]{1,24})[】\\]]").find(t)?.let {
            val inner = it.groupValues[1].trim()
            val rest = t.substring(it.range.last + 1).trim()
            if (rest.isEmpty()) return Parsed(tidyTitle(inner), null)
            if (rest.length > 20 && !Regex("\\s+[-–—]\\s+|[|｜]").containsMatchIn(rest)) {
                return Parsed(tidyTitle(inner), leadingName(rest))
            }
            bracketArtist = inner
            t = rest
        }
        // 4) 「歌手 - 歌名」
        val parts = t.split(Regex("\\s+[-–—]\\s+|\\s*[|｜]\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size >= 2) {
            val a = parts[0]
            val b = parts[1]
            return when {
                b.equals(uploader, ignoreCase = true) -> Parsed(tidyTitle(a), b)
                // 「群青 | YOASOBI (ヨアソビ) 完整版…」：后面是一长串说明，前面短的是歌名
                b.length > 20 && a.length <= 20 -> Parsed(tidyTitle(a), bracketArtist ?: leadingName(b))
                a.length <= 30 -> Parsed(tidyTitle(b), a)
                else -> Parsed(tidyTitle(a), bracketArtist)
            }
        }
        // 5) 「YOASOBI 夜に駆ける」：第一个词出现在 UP 主名里（Ayase-YOASOBI），就当歌手
        if (bracketArtist == null) {
            val tokens = t.split(Regex("\\s+"), limit = 2)
            if (tokens.size == 2 && tokens[0].length >= 2 && uploader.contains(tokens[0], ignoreCase = true)) {
                return Parsed(tidyTitle(tokens[1]), tokens[0])
            }
        }
        // 翻唱视频：标了原唱就用原唱当歌手（歌词也按原唱匹配）
        val original = originalSinger.find(full)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        return Parsed(tidyTitle(t.ifBlank { full }), bracketArtist ?: original)
    }

    /** 分 P 标题：「P1」「1」「01.mp4」这类没有信息的就用视频标题。 */
    fun partTitle(part: String, videoTitle: String): String {
        val p = cleanNoise(plain(part)).replace(Regex("\\.(mp4|flv|mkv|m4a|mp3|wav)$", RegexOption.IGNORE_CASE), "").trim()
        if (p.isEmpty() || Regex("^[Pp]?\\d{1,3}$").matches(p)) return videoTitle
        return Regex("^\\d{1,3}[.、\\s_-]+").replace(p, "").ifBlank { p }
    }
}
