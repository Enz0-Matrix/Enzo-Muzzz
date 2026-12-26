package ru.enzo.muzzz.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Track(val title: String, val subtitle: String, val url: String, val radio: Boolean = false,
                 val folder: String? = null, val art: String? = null)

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
                    ContentUris.withAppendedId(base, c.getLong(0)).toString(),
                    art = ContentUris.withAppendedId(base, c.getLong(0)).toString())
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

    private val latin = mapOf('а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e",
        'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o",
        'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya")

    fun translit(text: String) = text.lowercase().map { latin[it] ?: it.toString() }.joinToString("")

    /**
     * Stations from the open catalogue radio-browser.info. A query is looked up as a name, as the same
     * name in Latin letters and as a genre, so "Рок" or "Маяк" find more than the exact spelling. Blocking.
     */
    fun searchRadio(query: String): List<Track> {
        val text = query.trim()
        if (text.isEmpty()) return request("countrycode=RU")
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val asked = listOf("name=${enc(text)}", "name=${enc(translit(text))}", "tag=${enc(text.lowercase())}").distinct()
        val results = asked.map { runCatching { request(it) } }
        val found = results.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.url }
        if (found.isEmpty()) results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        return found
    }

    /** One catalogue question; tries its servers in turn. */
    private fun request(what: String): List<Track> {
        val params = "hidebroken=true&limit=100&order=clickcount&reverse=true&$what"
        var failure: Exception? = null
        for (mirror in mirrors) {
            try {
                val http = URL("https://$mirror.api.radio-browser.info/json/stations/search?$params")
                    .openConnection() as HttpURLConnection
                http.connectTimeout = 5_000
                http.readTimeout = 10_000
                http.setRequestProperty("User-Agent", "audio-player/0.9")
                val array = JSONArray(http.inputStream.bufferedReader().use { it.readText() })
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
}
