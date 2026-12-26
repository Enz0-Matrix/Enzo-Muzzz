package ru.enzo.muzzz.player

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Server and web tracks saved on the phone. The system DownloadManager does the work in the background. */
object Offline {
    private fun index(c: Context) = JSONObject(c.playerPrefs().getString("offline", "{}")!!)
    private fun save(c: Context, index: JSONObject) =
        c.playerPrefs().edit().putString("offline", index.toString()).apply()

    fun canDownload(c: Context, t: Track): Boolean {
        return !t.radio && t.url.startsWith("http")
    }

    fun download(c: Context, items: List<Track>): Int {
        val manager = c.getSystemService(DownloadManager::class.java)
        val index = index(c)
        var count = 0
        items.filter { canDownload(c, it) && !index.has(it.url) }.forEach {
            val name = UUID.randomUUID().toString()
            val request = DownloadManager.Request(Uri.parse(it.url))
            val server = Jellyfin.server(c)
            // The server key goes only to the server.
            if (server != null && it.url.startsWith("$server/")) {
                request.addRequestHeader("Authorization", Jellyfin.authorization(c))
            }
            val torrents = Torrent.server(c)
            if (torrents != null && it.url.startsWith("$torrents/")) {
                Torrent.authorization(c)?.let { key -> request.addRequestHeader("Authorization", key) }
            }
            request.setTitle(it.title)
                .setDestinationInExternalFilesDir(c, Environment.DIRECTORY_MUSIC, name)
            index.put(it.url, JSONObject().put("id", manager.enqueue(request)).put("file", name)
                .put("title", it.title).put("subtitle", it.subtitle))
            count++
        }
        save(c, index)
        return count
    }

    /** The local copy, only once it is complete. */
    fun file(c: Context, url: String): File? {
        val entry = index(c).optJSONObject(url) ?: return null
        val done = c.getSystemService(DownloadManager::class.java)
            .query(DownloadManager.Query().setFilterById(entry.getLong("id"))).use {
                it.moveToFirst() && it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) ==
                    DownloadManager.STATUS_SUCCESSFUL
            }
        val file = File(c.getExternalFilesDir(Environment.DIRECTORY_MUSIC), entry.getString("file"))
        return file.takeIf { done && it.exists() }
    }

    fun has(c: Context, url: String) = index(c).has(url)

    fun list(c: Context): List<Track> {
        val index = index(c)
        return index.keys().asSequence().map {
            val e = index.getJSONObject(it)
            val state = if (file(c, it) != null) "на телефоне" else "ещё качается или не удалось"
            Track(e.getString("title"), "${e.optString("subtitle")} · $state", it)
        }.sortedBy { it.title }.toList()
    }

    fun delete(c: Context, url: String) {
        val index = index(c)
        val entry = index.optJSONObject(url) ?: return
        c.getSystemService(DownloadManager::class.java).remove(entry.getLong("id"))
        index.remove(url)
        save(c, index)
    }
}
