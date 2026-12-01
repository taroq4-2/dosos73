package com.os73.dosos73

import android.os.SystemClock
import kotlinx.coroutines.delay

/** One shared budget for both range streams. No timer or job runs while idle. */
internal object QuietTransfer {
    private var owner: String? = null
    private var until = 0L
    private var next = 0L
    @Synchronized fun enabled(id: String) = owner == id && SystemClock.elapsedRealtime() < until
    @Synchronized fun toggle(id: String) {
        val now = SystemClock.elapsedRealtime()
        until = if (enabled(id)) 0L else now + 30 * 60_000L
        owner = id
        next = now
    }
    suspend fun charge(id: String, bytes: Int) {
        val wait = synchronized(this) {
            if (!enabled(id)) return
            val now = SystemClock.elapsedRealtime()
            next = maxOf(next, now) + (bytes * 1000L + 262143) / 262144
            minOf(next, until) - now
        }
        if (wait > 0) delay(wait)
    }
}
