package com.os73.dosos73

import org.junit.Assert.*
import org.junit.Test
import okhttp3.HttpUrl.Companion.toHttpUrl

class MediaOptionsTest {
    @Test fun parsesClockAndArabicDigits() {
        assertEquals(135L, ClipRange.seconds("٢:١٥"))
        assertEquals(3723L, ClipRange.seconds("1:02:03"))
        listOf("", "-1", "0:60", "1::2", "9999999").forEach { assertNull(ClipRange.seconds(it)) }
    }
    @Test fun onlyGithubSignatureParametersAreVolatile() {
        val url = "https://release-assets.githubusercontent.com/github-production-release-asset/123/12345678-1234-1234-1234-123456789abc"
        fun hash(query: String) = DirectDownloader.resumeTargetHash((url + query).toHttpUrl())
        assertEquals(hash("?sig=a&file=1"), hash("?sig=b&file=1"))
        assertNotEquals(hash("?sig=a&file=1"), hash("?sig=a&file=2"))
    }
    @Test fun differentExportsHaveDistinctReceipts() {
        val choice = Choice("137", Kind.VIDEO, "mp4", "HD")
        val task = DownloadTask(Analysis("https://example.com/media", "x",listOf(choice),false),choice,null)
        assertNotEquals(DownloadHistory.identity(task), DownloadHistory.identity(task.copy(choice=choice.copy(clip=ClipRange(1,3)))))
    }
}
