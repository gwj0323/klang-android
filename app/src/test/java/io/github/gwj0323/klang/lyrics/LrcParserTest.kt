package io.github.gwj0323.klang.lyrics

import io.github.gwj0323.klang.model.LyricBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LrcParserTest {
    private val lrc = """
        [00:01.00]晴天
        [00:05.00]故事的小黄花
        [00:09.00]从出生那年就飘着
        [00:20.00]故事的小黄花
    """.trimIndent()

    // 逐字数据时间和 LRC 略有出入，第二段“故事的小黄花”只在逐字里出现一次以外还有一次
    private val words = """
        [00:05.300]<00:05.300>故<00:05.600>事<00:05.900>的<00:06.200>小<00:06.500>黄<00:06.800>花<00:07.500>
        [00:09.200]<00:09.200>从<00:09.500>出<00:09.800>生<00:10.100>那<00:10.400>年<00:10.700>就<00:11.000>飘<00:11.300>着<00:12.000>
        [00:20.100]<00:20.100>故<00:20.400>事<00:20.700>的<00:21.000>小<00:21.300>黄<00:21.600>花<00:22.300>
    """.trimIndent()

    private val trans = "[00:05.00]The little yellow flower of the story"

    @Test fun plainLinesUnchangedWhenWordsOff() {
        val lines = LrcParser.parseBundle(LyricBundle(lrc, trans, words = words), wordByWord = false)
        assertEquals(listOf(1000L, 5000L, 9000L, 20000L), lines.map { it.timeMs })
        assertEquals("故事的小黄花", lines[1].text)
        assertEquals("The little yellow flower of the story", lines[1].translation)
        lines.forEach { assertNull(it.words) }
    }

    @Test fun wordsAttachedWithoutChangingLines() {
        val lines = LrcParser.parseBundle(LyricBundle(lrc, trans, words = words), wordByWord = true)
        // 行的时间、文字、翻译都和普通模式一样
        assertEquals(listOf(1000L, 5000L, 9000L, 20000L), lines.map { it.timeMs })
        assertEquals("The little yellow flower of the story", lines[1].translation)
        assertNull(lines[0].words) // “晴天”没有逐字数据，保持普通行
        assertEquals(5300L, lines[1].words!!.first().startMs)
        assertEquals(20100L, lines[3].words!!.first().startMs) // 重复的副歌挂到各自的时间，不会串
        assertEquals(8, lines[2].words!!.size)
    }

    @Test fun legacyCacheWithWordTagsInLrc() {
        // 旧缓存：逐字标记直接写在 lrc 里
        val lines = LrcParser.parseBundle(LyricBundle(words), wordByWord = false)
        assertEquals("故事的小黄花", lines[0].text)
        assertNull(lines[0].words)
        val withWords = LrcParser.parseBundle(LyricBundle(words), wordByWord = true)
        assertNotNull(withWords[0].words)
    }

    @Test fun wordsOnlyBundle() {
        val lines = LrcParser.parseBundle(LyricBundle("", words = words), wordByWord = true)
        assertEquals(3, lines.size)
        assertNotNull(lines[1].words)
    }

    @Test fun mismatchedTextStaysPlain() {
        val other = "[00:05.300]<00:05.300>别<00:05.600>的<00:06.000>歌<00:06.500>"
        val lines = LrcParser.parseBundle(LyricBundle(lrc, words = other), wordByWord = true)
        lines.forEach { assertNull(it.words) }
    }
}
