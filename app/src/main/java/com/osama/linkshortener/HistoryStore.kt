package com.osama.linkshortener

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object HistoryStore {
    private const val PREFS = "link_history"
    private const val KEY = "items"
    private const val MAX = 50

    data class Entry(val shortUrl: String, val longUrl: String, val time: Long)

    fun load(ctx: Context): MutableList<Entry> {
        val out = mutableListOf<Entry>()
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Entry(o.getString("s"), o.getString("l"), o.getLong("t")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun save(ctx: Context, items: List<Entry>) {
        val arr = JSONArray()
        for (e in items) {
            arr.put(JSONObject().put("s", e.shortUrl).put("l", e.longUrl).put("t", e.time))
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun add(ctx: Context, entry: Entry) {
        val items = load(ctx)
        items.removeAll { it.longUrl == entry.longUrl }
        items.add(0, entry)
        save(ctx, items.take(MAX))
    }

    fun findByLong(ctx: Context, longUrl: String): Entry? =
        load(ctx).firstOrNull { it.longUrl == longUrl }

    fun delete(ctx: Context, entry: Entry) {
        val items = load(ctx)
        items.removeAll { it.shortUrl == entry.shortUrl && it.longUrl == entry.longUrl }
        save(ctx, items)
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY).apply()
    }
}
