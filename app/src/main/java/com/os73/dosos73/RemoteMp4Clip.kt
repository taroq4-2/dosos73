package com.os73.dosos73

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Seekable, bounded range reader. Every response must identify the exact same HTTP object. */
internal class ClipSource(private val engine: DirectDownloader, private val url: String,
    private val total: Long, private val etag: String, private val target: String,
    private val onRead: (Int) -> Unit) : MediaDataSource() {
    @Volatile var failed = false
        private set
    private var base = -1L
    private var cache = ByteArray(0)
    override fun getSize() = total
    override fun close() { cache = ByteArray(0); base = -1 }
    @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (position < 0 || position >= total) return -1
        if (base < 0 || position !in base until (base + cache.size)) {
            val length = minOf(256 * 1024L, total - position).toInt()
            val end = position + length - 1
            val cp = ResumeCheckpoint("", target, etag, total, position)
            try { engine.request(url, resume = cp, rangeEnd = end).use { response ->
                if (response.code != 206 || response.header("ETag") != etag ||
                    DirectDownloader.resumeTargetHash(response.request.url) != target ||
                    response.header("Content-Range") != "bytes $position-$end/$total")
                    throw IOException("Changed representation")
                HttpRepresentation.requireIdentity(response, true)
                val data = ByteArray(length)
                val stream = response.body?.byteStream() ?: throw IOException("Missing range")
                java.io.DataInputStream(stream).readFully(data)
                if (stream.read() != -1) throw IOException("Invalid range length")
                onRead(length)
                cache = data
                base = position
            } } catch (e: IOException) { failed = true; throw e }
        }
        val index = (position - base).toInt()
        val count = minOf(size, cache.size - index)
        cache.copyInto(buffer, offset, index, index + count)
        return count
    }
}

internal object RemoteMp4Clip {
    suspend fun tryExport(engine: DirectDownloader, url: String, output: File, range: ClipRange, taskId: String,
        report: (Float) -> Unit): Boolean = runInterruptible(Dispatchers.IO) {
        val source = engine.request(url, range = "bytes=0-0").use { r ->
            val length = HttpRepresentation.parseRange(r.header("Content-Range"))
            val tag = ResumeCheckpoint.strongTag(r.header("ETag"))
            if (r.code != 206 || length == null || length.first != 0L || length.last != 0L || tag == null)
                return@runInterruptible false
            HttpRepresentation.requireIdentity(r, true)
            ClipSource(engine, url, length.total, tag, DirectDownloader.resumeTargetHash(r.request.url)) {
                if (QuietTransfer.enabled(taskId)) kotlinx.coroutines.runBlocking { QuietTransfer.charge(taskId, it) }
            }
        }
        var finished = false
        source.use {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(source)
                val tracks = (0 until extractor.trackCount).associateWith(extractor::getTrackFormat)
                val selected = tracks.filterValues { format ->
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    mime.startsWith("audio/") || mime.startsWith("video/")
                }
                if (selected.isEmpty() || selected.values.none { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true })
                    return@runInterruptible false
                val video = selected.values.first { it.getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
                val startUs = range.start * 1_000_000
                val endUs = range.end * 1_000_000
                require(video.containsKey(MediaFormat.KEY_DURATION) && endUs <= video.getLong(MediaFormat.KEY_DURATION))
                val mux = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    if (video.containsKey(MediaFormat.KEY_ROTATION)) mux.setOrientationHint(video.getInteger(MediaFormat.KEY_ROTATION))
                    val mapping = selected.mapValues { (index, format) -> extractor.selectTrack(index); mux.addTrack(format) }
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val origin = extractor.sampleTime
                    if (origin < 0) return@runInterruptible false
                    mux.start()
                    var buffer = ByteBuffer.allocateDirect(256 * 1024)
                    val info = MediaCodec.BufferInfo()
                    var lastReport = 0L
                    var wroteVideo = false
                    while (extractor.sampleTrackIndex >= 0 && extractor.sampleTime < endUs) {
                        if (Thread.interrupted()) throw InterruptedException()
                        val size = extractor.sampleSize
                        if (size !in 1..8_388_608) return@runInterruptible false
                        if (size > buffer.capacity()) buffer = ByteBuffer.allocateDirect(size.toInt())
                        buffer.clear()
                        val n = extractor.readSampleData(buffer, 0)
                        if (n != size.toInt()) throw IOException("Incomplete media sample")
                        val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                        info.set(0, n, (extractor.sampleTime - origin).coerceAtLeast(0), flags)
                        mux.writeSampleData(mapping.getValue(extractor.sampleTrackIndex), buffer, info)
                        if (selected.getValue(extractor.sampleTrackIndex) === video) wroteVideo = true
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastReport >= 250) { report(((extractor.sampleTime-origin).toFloat() / (endUs-origin).coerceAtLeast(1)).coerceIn(0f,1f)); lastReport = now }
                        if (!extractor.advance()) break
                    }
                    if (source.failed) throw IOException("Incomplete clip source")
                    mux.stop()
                    finished = wroteVideo && output.length() > 0
                    finished
                } finally { mux.release() }
            } finally { extractor.release(); if (!finished) output.delete() }
        }
    }
}
