package ru.enzo.muzzz.player

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Playlists, favorites and "where did I stop", all in the player preferences. */
object Store {
    const val FAVORITES = "★ Избранное"

    class Bookmark(val track: Track, val position: Long)

    fun bookmarks(c: Context): List<Bookmark> {
        val array = JSONArray(c.playerPrefs().getString("bookmarks", "[]"))
        return (0 until array.length()).map { array.getJSONObject(it) }.map {
            Bookmark(Track(it.getString("title"), it.optString("subtitle"), it.getString("url"),
                art = it.optString("art").ifBlank { null }), it.getLong("position"))
        }
    }

    fun setBookmarks(c: Context, items: List<Bookmark>) {
        val array = JSONArray()
        items.forEach { array.put(json(it.track).put("position", it.position)) }
        c.playerPrefs().edit().putString("bookmarks", array.toString()).apply()
    }

    private fun json(t: Track) = JSONObject().put("title", t.title).put("subtitle", t.subtitle)
        .put("url", t.url).put("radio", t.radio).put("art", t.art)

    private fun tracks(array: JSONArray) = (0 until array.length()).map { array.getJSONObject(it) }.map {
        Track(it.getString("title"), it.optString("subtitle"), it.getString("url"),
            // Favorites saved by older versions were all stations and have no flag.
            radio = it.optBoolean("radio", true), art = it.optString("art").ifBlank { null })
    }

    private fun lists(c: Context) = JSONObject(c.playerPrefs().getString("playlists", "{}")!!)

    fun names(c: Context): List<String> = listOf(FAVORITES) + lists(c).keys().asSequence().sorted().toList()

    fun get(c: Context, name: String): List<Track> = tracks(
        if (name == FAVORITES) JSONArray(c.playerPrefs().getString("favorites", "[]"))
        else lists(c).optJSONArray(name) ?: JSONArray())

    private fun put(c: Context, name: String, items: List<Track>) {
        val array = JSONArray()
        items.forEach { array.put(json(it)) }
        val editor = c.playerPrefs().edit()
        if (name == FAVORITES) editor.putString("favorites", array.toString())
        else editor.putString("playlists", lists(c).put(name, array).toString())
        editor.apply()
    }

    fun add(c: Context, name: String, items: List<Track>) =
        put(c, name, (get(c, name) + items.filter { it.folder == null }).distinctBy { it.url })

    fun remove(c: Context, name: String, url: String) = put(c, name, get(c, name).filter { it.url != url })

    fun delete(c: Context, name: String) {
        val all = lists(c)
        all.remove(name)
        c.playerPrefs().edit().putString("playlists", all.toString()).remove("resume:$name").apply()
    }

    fun isFavorite(c: Context, url: String) = get(c, FAVORITES).any { it.url == url }

    /** Called by the service while playing. queue is a playlist name or null. */
    fun remember(c: Context, queue: String?, url: String, position: Long, duration: Long) {
        val editor = c.playerPrefs().edit()
        if (queue != null) editor.putString("resume:$queue", "$position $url").putString("lastQueue", queue)
        if (duration > BOOK_MS) editor.putLong("pos:$url", if (position > duration - 15_000) 0 else position)
        editor.apply()
    }

    /** Track address and position where the playlist was left. */
    fun resume(c: Context, name: String): Pair<String, Long>? =
        c.playerPrefs().getString("resume:$name", null)?.split(" ", limit = 2)
            ?.let { it[1] to it[0].toLong() }

    /** Saved place inside a long track (audiobook). */
    fun position(c: Context, url: String) = c.playerPrefs().getLong("pos:$url", 0)
}
