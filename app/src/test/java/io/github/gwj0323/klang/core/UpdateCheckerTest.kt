package io.github.gwj0323.klang.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateChecker.isNewer("0.10.0", "0.9.1"))
        assertTrue(UpdateChecker.isNewer("1.0", "0.9.9"))
        assertTrue(UpdateChecker.isNewer("0.9.0.1", "0.9.0"))
        assertFalse(UpdateChecker.isNewer("0.9.0", "0.9.0"))
        assertFalse(UpdateChecker.isNewer("0.8.6", "0.9.0"))
    }

    @Test
    fun readsReleaseJson() {
        val i = UpdateChecker.parse(
            """{"tag_name":"v0.9.0","html_url":"https://x/page","body":"### 新增\r\n- **下载**到 `Music`",
               "assets":[{"name":"a.txt","browser_download_url":"https://x/a.txt"},{"name":"K.apk","browser_download_url":"https://x/K.apk"}]}""",
        )!!
        assertEquals("0.9.0", i.version)
        assertEquals("https://x/K.apk", i.url)
        assertEquals("新增\n· 下载到 Music", i.notes)
        assertEquals("https://x/p", UpdateChecker.parse("""{"tag_name":"v1.0","html_url":"https://x/p","body":""}""")!!.url)
    }
}
