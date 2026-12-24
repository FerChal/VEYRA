package com.veyra.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class BrowserEntry(
    val title: String,
    val url: String,
    val time: Long = System.currentTimeMillis()
)

object BrowserStorage {

    private const val PREFS = "veyra_browser_data"
    private const val BOOKMARKS = "bookmarks"
    private const val HISTORY = "history"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readList(context: Context, key: String): List<BrowserEntry> {
        val raw = prefs(context).getString(key, "[]") ?: "[]"

        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(
                        BrowserEntry(
                            title = item.optString("title"),
                            url = item.optString("url"),
                            time = item.optLong("time")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeList(
        context: Context,
        key: String,
        entries: List<BrowserEntry>
    ) {
        val array = JSONArray()

        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("title", entry.title)
                    put("url", entry.url)
                    put("time", entry.time)
                }
            )
        }

        prefs(context).edit()
            .putString(key, array.toString())
            .apply()
    }

    fun getBookmarks(context: Context): List<BrowserEntry> =
        readList(context, BOOKMARKS)

    fun addBookmark(context: Context, entry: BrowserEntry) {
        val current = getBookmarks(context).toMutableList()

        if (current.none { it.url == entry.url }) {
            current.add(0, entry)
            writeList(context, BOOKMARKS, current)
        }
    }

    fun removeBookmark(context: Context, url: String) {
        val updated = getBookmarks(context).filterNot { it.url == url }
        writeList(context, BOOKMARKS, updated)
    }

    fun isBookmarked(context: Context, url: String): Boolean =
        getBookmarks(context).any { it.url == url }

    fun getHistory(context: Context): List<BrowserEntry> =
        readList(context, HISTORY)

    fun addHistory(context: Context, entry: BrowserEntry) {
        if (entry.url.isBlank()) return

        val updated = getHistory(context)
            .filterNot { it.url == entry.url }
            .toMutableList()

        updated.add(0, entry)

        writeList(context, HISTORY, updated.take(300))
    }

    fun clearHistory(context: Context) {
        writeList(context, HISTORY, emptyList())
    }
}
