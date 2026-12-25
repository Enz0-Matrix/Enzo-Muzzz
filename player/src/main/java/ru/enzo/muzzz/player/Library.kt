package ru.enzo.muzzz.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Track(val title: String, val subtitle: String, val url: String, val radio: Boolean = false,
                 val folder: String? = null)

object Library {
    /** Audio files of the phone, grouped by folder. */
    fun files(context: Context): List<Track> {
        val base: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.RELATIVE_PATH)
        val result = mutableListOf<Track>()
        context.contentResolver.query(base, columns, null, null,
            "${MediaStore.Audio.Media.RELATIVE_PATH}, ${MediaStore.Audio.Media.DISPLAY_NAME}")?.use { c ->
            while (c.moveToNext()) {
                val artist = c.getString(3)?.takeIf { it != MediaStore.UNKNOWN_STRING }
                result += Track(c.getString(2) ?: c.getString(1),
                    listOfNotNull(artist, c.getString(4)?.trimEnd('/')).joinToString(" · "),
                    ContentUris.withAppendedId(base, c.getLong(0)).toString())
            }
        }
        return result
    }

    /** Works without the catalogue. */
    val builtIn = listOf(
        Track("Radio Paradise", "встроенная", "https://stream.radioparadise.com/mp3-192", radio = true),
        Track("SomaFM Groove Salad", "встроенная", "https://ice1.somafm.com/groovesalad-128-mp3", radio = true),
    )

    private val mirrors = listOf("de1", "de2", "fi1", "nl1", "at1", "all")

    /** Stations from the open catalogue radio-browser.info; tries its servers in turn. Blocking. */
    fun searchRadio(query: String): List<Track> {
        val params = "hidebroken=true&limit=60&order=clickcount&reverse=true" +
            if (query.isBlank()) "&countrycode=RU" else "&name=" + URLEncoder.encode(query, "UTF-8")
        var failure: Exception? = null
        for (mirror in mirrors) {
            try {
                val http = URL("https://$mirror.api.radio-browser.info/json/stations/search?$params")
                    .openConnection() as HttpURLConnection
                http.connectTimeout = 5_000
                http.readTimeout = 10_000
                http.setRequestProperty("User-Agent", "audio-player/0.5")
                val array = JSONArray(http.inputStream.bufferedReader().use { it.readText() })
                if (array.length() == 0 && query.isBlank()) continue
                return (0 until array.length()).map { array.getJSONObject(it) }.map {
                    Track(it.getString("name").trim(),
                        "${it.optString("codec")} ${it.optInt("bitrate")} кбит/с",
                        it.optString("url_resolved").ifBlank { it.getString("url") }, radio = true)
                }
            } catch (e: Exception) {
                failure = e
            }
        }
        throw failure ?: IllegalStateException("пустой ответ")
    }

    fun favorites(context: Context): List<Track> {
        val array = JSONArray(context.playerPrefs().getString("favorites", "[]"))
        return (0 until array.length()).map { array.getJSONObject(it) }
            .map { Track(it.getString("title"), it.optString("subtitle"), it.getString("url"), radio = true) }
    }

    /** Adds or removes; returns true when added. */
    fun toggleFavorite(context: Context, track: Track): Boolean {
        val list = favorites(context)
        val added = list.none { it.url == track.url }
        val next = if (added) list + track else list.filter { it.url != track.url }
        val array = JSONArray()
        next.forEach { array.put(JSONObject().put("title", it.title).put("subtitle", it.subtitle).put("url", it.url)) }
        context.playerPrefs().edit().putString("favorites", array.toString()).apply()
        return added
    }
}
