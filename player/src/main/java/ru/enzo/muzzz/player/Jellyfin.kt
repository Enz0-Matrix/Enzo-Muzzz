package ru.enzo.muzzz.player

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/** Minimal Jellyfin client. The password is used once; only the token is kept. All calls block. */
object Jellyfin {
    fun server(c: Context): String? = c.playerPrefs().getString("jfServer", null)

    /** Header for API and stream requests; added at load time so the token never travels in item ids. */
    fun authorization(c: Context): String {
        val prefs = c.playerPrefs()
        val device = prefs.getString("jfDevice", null) ?: UUID.randomUUID().toString()
            .also { prefs.edit().putString("jfDevice", it).apply() }
        val token = prefs.getString("jfToken", null)?.let { ", Token=\"$it\"" } ?: ""
        return "MediaBrowser Client=\"Enzo-Muzzz\", Device=\"Android\", DeviceId=\"$device\", Version=\"0.11\"$token"
    }

    fun login(c: Context, address: String, user: String, password: String) {
        var base = address.trim().trimEnd('/')
        if (!base.contains("://")) base = "https://$base"
        logout(c)
        val body = JSONObject().put("Username", user).put("Pw", password).toString()
        val answer = request(c, "$base/Users/AuthenticateByName", body)
        c.playerPrefs().edit().putString("jfServer", base)
            .putString("jfToken", answer.getString("AccessToken"))
            .putString("jfUser", answer.getJSONObject("User").getString("Id")).apply()
    }

    fun logout(c: Context) =
        c.playerPrefs().edit().remove("jfServer").remove("jfToken").remove("jfUser").apply()

    /** Libraries (no folder, no search), the content of a folder, or search results. */
    fun list(c: Context, folder: String?, search: String): List<Track> {
        val base = server(c) ?: return emptyList()
        val user = c.playerPrefs().getString("jfUser", null)
        val url = when {
            search.isNotBlank() -> "$base/Items?userId=$user&recursive=true&limit=200" +
                "&includeItemTypes=Audio,AudioBook,MusicAlbum,Playlist&searchTerm=" + URLEncoder.encode(search, "UTF-8")
            folder == null -> "$base/UserViews?userId=$user"
            else -> "$base/Items?userId=$user&parentId=$folder&sortBy=IsFolder,ParentIndexNumber,IndexNumber,SortName"
        }
        val items = request(c, url, null).getJSONArray("Items")
        return (0 until items.length()).map { items.getJSONObject(it) }.mapNotNull {
            val id = it.getString("Id")
            val type = it.optString("Type")
            val name = it.getString("Name")
            val by = it.optString("AlbumArtist").ifBlank { it.optString("Album") }
            when {
                it.optBoolean("IsFolder") -> Track("📁 $name", by, "", folder = id)
                type == "Audio" || type == "AudioBook" -> Track(name, by, "$base/Audio/$id/stream?static=true",
                    art = "$base/Items/$id/Images/Primary?maxWidth=600")
                else -> null
            }
        }
    }

    /** Lyrics the server has for a track: start in ms (-1 if not timed) and line. */
    fun lyrics(c: Context, trackUrl: String): List<Pair<Long, String>> {
        val base = server(c) ?: return emptyList()
        if (!trackUrl.startsWith("$base/Audio/")) return emptyList()
        val id = trackUrl.removePrefix("$base/Audio/").substringBefore('/')
        val lines = request(c, "$base/Audio/$id/Lyrics", null).getJSONArray("Lyrics")
        return (0 until lines.length()).map { lines.getJSONObject(it) }
            .map { (if (it.has("Start")) it.getLong("Start") / 10_000 else -1L) to it.optString("Text") }
    }

    private fun request(c: Context, url: String, body: String?): JSONObject {
        val http = URL(url).openConnection() as HttpURLConnection
        http.connectTimeout = 10_000
        http.readTimeout = 20_000
        http.setRequestProperty("Authorization", authorization(c))
        if (body != null) {
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/json")
            http.outputStream.use { it.write(body.toByteArray()) }
        }
        if (http.responseCode !in 200..299) error("ответ сервера ${http.responseCode}")
        return JSONObject(http.inputStream.bufferedReader().use { it.readText() })
    }
}
