package com.os73.dosos73

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal data class LibraryFilterPreset(
    val name: String,
    val category: Int,
    val sort: Int,
    val ascending: Boolean,
    val collection: String,
    val largeOnly: Boolean,
)

internal class LibraryFilterPresets(context: Context) {
    private val preferences = context.getSharedPreferences("library_filter_presets", Context.MODE_PRIVATE)

    fun read(): List<LibraryFilterPreset> {
        val raw = preferences.getString("rows", null) ?: return emptyList()
        val array = JSONArray(raw)
        return List(array.length().coerceAtMost(MAX_PRESETS)) { index ->
            val row = array.getJSONObject(index)
            LibraryFilterPreset(
                row.getString("name").take(MAX_NAME),
                row.getInt("category").coerceIn(libraryCategories.indices),
                row.getInt("sort").coerceIn(0, 2),
                row.getBoolean("ascending"),
                row.getString("collection").take(LibraryPreferences.MAX_COLLECTION),
                row.getBoolean("large"),
            )
        }
    }

    fun save(rows: List<LibraryFilterPreset>) {
        require(rows.size <= MAX_PRESETS)
        val array = JSONArray()
        rows.forEach { row ->
            array.put(JSONObject()
                .put("name", row.name)
                .put("category", row.category)
                .put("sort", row.sort)
                .put("ascending", row.ascending)
                .put("collection", row.collection)
                .put("large", row.largeOnly))
        }
        check(preferences.edit().putString("rows", array.toString()).commit())
    }

    companion object {
        const val MAX_PRESETS = 8
        const val MAX_NAME = 40
    }
}
