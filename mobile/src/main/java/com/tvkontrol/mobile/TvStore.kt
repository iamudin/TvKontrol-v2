package com.tvkontrol.mobile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedTv(val id: String, val name: String)

/** The list of TVs paired with this phone, kept on the phone. */
class TvStore(context: Context) {
    private val prefs = context.getSharedPreferences("tvs", Context.MODE_PRIVATE)

    fun load(): List<SavedTv> {
        val arr = JSONArray(prefs.getString("list", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            SavedTv(o.getString("id"), o.getString("name"))
        }
    }

    fun add(tv: SavedTv) = save(load().filterNot { it.id == tv.id } + tv)

    fun remove(id: String) = save(load().filterNot { it.id == id })

    private fun save(list: List<SavedTv>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
        prefs.edit().putString("list", arr.toString()).apply()
    }
}
