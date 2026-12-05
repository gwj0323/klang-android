package io.github.gwj0323.klang.cloud.bili

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliTitleTest {
    private fun check(raw: String, uploader: String, title: String, artist: String?) {
        val p = BiliTitle.parse(raw, uploader)
        assertEquals("title of $raw", title, p.title)
        assertEquals("artist of $raw", artist, p.artist)
    }

    @Test fun bookTitleMarks() = check("【中字】周杰伦《晴天》4K 现场", "某UP", "晴天", "周杰伦")
    @Test fun leadingBracketArtist() = check("【周杰伦】晴天（Live）", "某UP", "晴天", "周杰伦")
    @Test fun dashSplit() = check("周杰伦 - 晴天", "某UP", "晴天", "周杰伦")
    @Test fun japaneseQuotes() = check("YOASOBI「KILLA」Official Music Video", "Ayase-YOASOBI", "KILLA", "YOASOBI")
    @Test fun japaneseQuotesWithParen() = check("幾田りら(YOASOBI)个人新曲「時が止まった日」", "百億_光年", "時が止まった日", "幾田りら")
    @Test fun uploaderToken() = check("YOASOBI 夜に駆ける (Yoru ni Kakeru) Music Video", "Ayase-YOASOBI", "夜に駆ける", "YOASOBI")
    @Test fun leadingBracketSongName() =
        check("【群青】YOASOBI (ヨアソビ)「THE FIRST TAKE」完整版纯享版Ayase+ikura合唱团@字幕组", "杰夫字幕电台", "群青", "YOASOBI")
    @Test fun songThenLongDescription() =
        check("群青 | YOASOBI (ヨアソビ)「THE FIRST TAKE」完整版纯享版Ayase+ikura合唱团@字幕组", "杰夫字幕电台", "群青", "YOASOBI")
    @Test fun hexEntityAndOriginal() = check("Haven&#x27;t/たぶん（原唱：YOASOBI）", "yucun", "Haven't/たぶん", "YOASOBI")
    @Test fun bilingualNoise() = check("【中日双语】夜に駆ける", "AHP", "夜に駆ける", null)
    @Test fun latinWordNotNoise() = check("【Oliver】Song Title", "x", "Song Title", "Oliver")
}
