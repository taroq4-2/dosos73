package com.os73.dosos73

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.Locale
import java.util.UUID

internal object Captions {
    fun task(main: DownloadTask, language: String): DownloadTask {
        val choice = Choice("subtitle",Kind.FILE,"srt",language)
        return main.copy(id = UUID.nameUUIDFromBytes(("caption:" + main.id).toByteArray()).toString(),
            analysis = main.analysis.copy(title = main.analysis.title + "." + language, choices = listOf(choice)), choice = choice)
    }
    fun associate(c: Context, media: Uri, caption: Uri) {
        check(c.getSharedPreferences("caption-files",Context.MODE_PRIVATE).edit().putString(media.toString(),caption.toString()).commit())
    }
    fun uri(c: Context, media: Uri): Uri? = c.getSharedPreferences("caption-files",Context.MODE_PRIVATE)
        .getString(media.toString(),null)?.let(Uri::parse)

    private val timestamp = Regex("""(\d+):(\d{2}):(\d{2}),(\d{3})""")
    private fun millis(s: String): Long? = timestamp.matchEntire(s)?.destructured?.let { (h,m,sec,ms) ->
        h.toLongOrNull()?.takeIf { it < 10000 }?.let { ((it*60+m.toInt())*60+sec.toInt())*1000+ms.toInt() }
    }
    private fun stamp(n: Long) = "%02d:%02d:%02d,%03d".format(Locale.ROOT,n/3600000,n/60000%60,n/1000%60,n%1000)
    fun forRange(source: File, clip: ClipRange?): File {
        if (clip == null) return source
        val output = File(source.parentFile,"clip.srt")
        var number = 0
        val from = clip.start * 1000
        val until = clip.end * 1000
        output.bufferedWriter().use { writer ->
            for (block in source.readText().replace("\r","").trim().split(Regex("""\n\s*\n"""))) {
                val lines = block.lines()
                val i = lines.indexOfFirst { " --> " in it }
                if (i < 0) continue
                val a = millis(lines[i].substringBefore(" --> ").trim()) ?: continue
                val b = millis(lines[i].substringAfter(" --> ").substringBefore(' ').trim()) ?: continue
                if (a < until && b > from) {
                    writer.appendLine((++number).toString())
                    writer.appendLine(stamp(maxOf(a,from)-from) + " --> " + stamp(minOf(b,until)-from))
                    lines.drop(i+1).forEach(writer::appendLine)
                    writer.appendLine()
                }
            }
        }
        check(number > 0) { "No subtitle cues in this interval" }
        return output
    }
}
