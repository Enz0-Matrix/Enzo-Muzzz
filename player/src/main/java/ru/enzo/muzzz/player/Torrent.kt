package ru.enzo.muzzz.player

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The home server side of torrents: TorrServer streams, qBittorrent keeps. All calls block. */
object Torrent {
    class Item(val hash: String, val title: String, val size: Long)

    fun server(c: Context): String? = c.playerPrefs().getString("tsServer", null)
    fun qbit(c: Context): String? = c.playerPrefs().getString("qbServer", null)

    /** "example.org" means https; a password must not travel in the clear by accident. */
    fun address(typed: String): String? {
        val text = typed.trim().trimEnd('/')
        if (text.isEmpty()) return null
        return if (text.contains("://")) text else "https://$text"
    }

    fun authorization(c: Context): String? {
        val user = c.playerPrefs().getString("tsUser", "")!!
        if (user.isEmpty()) return null
        val pair = "$user:${c.playerPrefs().getString("tsPassword", "")}"
        return "Basic " + Base64.encodeToString(pair.toByteArray(), Base64.NO_WRAP)
    }

    private fun connect(c: Context, path: String): HttpURLConnection {
        val base = server(c) ?: error("не задан адрес TorrServer")
        val http = URL("$base$path").openConnection() as HttpURLConnection
        http.connectTimeout = 10_000
        http.readTimeout = 30_000
        authorization(c)?.let { http.setRequestProperty("Authorization", it) }
        return http
    }

    private fun answer(http: HttpURLConnection): String {
        if (http.responseCode !in 200..299) error("ответ сервера ${http.responseCode}")
        return http.inputStream.bufferedReader().use { it.readText() }
    }

    private fun ask(c: Context, body: JSONObject): String {
        val http = connect(c, "/torrents")
        http.doOutput = true
        http.setRequestProperty("Content-Type", "application/json")
        http.outputStream.use { it.write(body.toString().toByteArray()) }
        return answer(http)
    }

    fun list(c: Context): List<Item> {
        val array = JSONArray(ask(c, JSONObject().put("action", "list")).ifBlank { "[]" })
        return (0 until array.length()).map { array.getJSONObject(it) }.map {
            Item(it.getString("hash"), it.optString("title").ifBlank { it.optString("name", "Без названия") },
                it.optLong("torrent_size"))
        }
    }

    fun addMagnet(c: Context, link: String): String {
        val status = JSONObject(ask(c, JSONObject().put("action", "add").put("link", link).put("save_to_db", true)))
        val hash = status.getString("hash")
        // Keeps the trackers for handing the same torrent to qBittorrent later.
        c.playerPrefs().edit().putString("magnet:$hash", link).apply()
        return hash
    }

    private fun stored(c: Context, hash: String) = File(c.filesDir, "torrent-$hash")

    fun addFile(c: Context, bytes: ByteArray): String {
        val boundary = "----muzzz${System.nanoTime()}"
        val http = connect(c, "/torrent/upload")
        http.doOutput = true
        http.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        http.outputStream.use { out ->
            out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"save\"\r\n\r\ntrue\r\n" +
                "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.torrent\"\r\n" +
                "Content-Type: application/x-bittorrent\r\n\r\n").toByteArray())
            out.write(bytes)
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }
        val text = answer(http).trim()
        // One file is answered with an object, several with an array.
        val status = if (text.startsWith("[")) JSONArray(text).getJSONObject(0) else JSONObject(text)
        val hash = status.getString("hash")
        stored(c, hash).writeBytes(bytes)
        return hash
    }

    /** Audio files of a torrent. Waits while the server is still fetching the file list. */
    fun files(c: Context, hash: String, title: String): List<Track> {
        repeat(20) {
            val status = JSONObject(ask(c, JSONObject().put("action", "get").put("hash", hash)))
            val files = status.optJSONArray("file_stats")
            if (files != null && files.length() > 0) {
                return (0 until files.length()).map { files.getJSONObject(it) }
                    .filter { PageAudio.isAudioFile(it.getString("path")) }
                    .sortedBy { it.getString("path") }
                    .map {
                        val name = it.getString("path").substringAfterLast('/').substringBeforeLast('.')
                        Track(name, title, "${server(c)}/play/$hash/${it.getInt("id")}")
                    }
            }
            Thread.sleep(1_500)
        }
        error("список файлов не получен: возможно, нет раздающих")
    }

    fun remove(c: Context, hash: String) {
        ask(c, JSONObject().put("action", "rem").put("hash", hash))
        stored(c, hash).delete()
    }

    /** Hands the torrent to qBittorrent for permanent download on the server. */
    fun keepOnServer(c: Context, hash: String) {
        val base = qbit(c) ?: error("не задан адрес qBittorrent")
        val prefs = c.playerPrefs()
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        fun post(path: String, type: String, body: ByteArray, cookie: String?): HttpURLConnection {
            val http = URL("$base$path").openConnection() as HttpURLConnection
            http.connectTimeout = 10_000
            http.readTimeout = 30_000
            http.doOutput = true
            http.setRequestProperty("Referer", base)
            http.setRequestProperty("Content-Type", type)
            cookie?.let { http.setRequestProperty("Cookie", it) }
            http.outputStream.use { it.write(body) }
            return http
        }
        val login = "username=${enc(prefs.getString("qbUser", "")!!)}&password=${enc(prefs.getString("qbPassword", "")!!)}"
        val session = post("/api/v2/auth/login", "application/x-www-form-urlencoded", login.toByteArray(), null)
        answer(session)
        val cookie = session.getHeaderField("Set-Cookie")?.substringBefore(';') ?: error("qBittorrent не принял пароль")

        val fields = mutableListOf<Pair<String, String>>()
        prefs.getString("qbPath", "")!!.takeIf { it.isNotBlank() }?.let { fields += "savepath" to it }
        val file = stored(c, hash)
        val boundary = "----muzzz${System.nanoTime()}"
        val out = java.io.ByteArrayOutputStream()
        fun text(s: String) = out.write(s.toByteArray())
        if (!file.exists()) fields += "urls" to (prefs.getString("magnet:$hash", null) ?: "magnet:?xt=urn:btih:$hash")
        fields.forEach { (name, value) ->
            text("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
        }
        if (file.exists()) {
            text("--$boundary\r\nContent-Disposition: form-data; name=\"torrents\"; filename=\"a.torrent\"\r\n" +
                "Content-Type: application/x-bittorrent\r\n\r\n")
            out.write(file.readBytes())
            text("\r\n")
        }
        text("--$boundary--\r\n")
        val result = answer(post("/api/v2/torrents/add", "multipart/form-data; boundary=$boundary",
            out.toByteArray(), cookie))
        if (result.startsWith("Fails")) error("qBittorrent отказал: возможно, такой торрент уже есть")
    }
}
