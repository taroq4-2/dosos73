package com.os73.dosos73

import android.content.Context
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/** Optional, local-only positions. Store opaque file identities, never file names or source links. */
internal object PlaybackPreferences {
    private const val PREFS = "local_playback"
    private const val ENABLED = "remember_positions"
    private const val POSITIONS = "positions"
    private const val MAX_FILES = 24
    private const val MIN_DURATION = 60_000
    private const val MARGIN = 5_000
    private val remember = MutableStateFlow(false)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun enabled(context: Context): Boolean = prefs(context).getBoolean(ENABLED, false)

    @Synchronized
    fun changes(context: Context): StateFlow<Boolean> {
        remember.value = enabled(context)
        return remember
    }

    @Synchronized
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(ENABLED, enabled).apply {
            if (!enabled) remove(POSITIONS)
        }.apply()
        remember.value = enabled
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(POSITIONS).apply()
    }

    @Synchronized
    fun position(context: Context, file: SavedFile): Int =
        if (enabled(context)) read(context)[key(file)] ?: 0 else 0

    @Synchronized
    fun save(context: Context, file: SavedFile, duration: Int, position: Int) {
        if (duration < MIN_DURATION || !enabled(context)) return
        val positions = read(context)
        val key = key(file)
        val previous = positions.remove(key)
        if (position in MARGIN until (duration - MARGIN)) {
            if (position == previous) return
            positions[key] = position
        } else if (previous == null) return
        persist(context, positions)
    }

    @Synchronized
    fun remove(context: Context, file: SavedFile) {
        if (!enabled(context)) return
        val positions = read(context)
        if (positions.remove(key(file)) != null) persist(context, positions)
    }

    private fun key(file: SavedFile): String = MessageDigest.getInstance("SHA-256")
        .digest("${file.uri}\n${file.bytes}\n${file.date}".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 0xff) }

    private fun read(context: Context): LinkedHashMap<String, Int> {
        val entries = prefs(context).getString(POSITIONS, null)?.let {
            runCatching { JSONArray(it) }.getOrNull()
        } ?: JSONArray()
        return linkedMapOf<String, Int>().apply {
            for (index in (entries.length() - MAX_FILES).coerceAtLeast(0) until entries.length()) {
                val entry = entries.optJSONArray(index) ?: continue
                val key = entry.optString(0)
                val position = entry.optInt(1)
                if (key.length == 64 && position >= MARGIN) put(key, position)
            }
        }
    }

    private fun persist(context: Context, positions: Map<String, Int>) {
        val entries = JSONArray()
        for ((key, position) in positions.entries.toList().takeLast(MAX_FILES)) {
            entries.put(JSONArray().put(key).put(position))
        }
        prefs(context).edit().putString(POSITIONS, entries.toString()).apply()
    }
}
