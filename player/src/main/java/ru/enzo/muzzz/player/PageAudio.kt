package ru.enzo.muzzz.player

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder

/**
 * Finds the audio a web page openly links to (book chapters, podcast files, playlists).
 * Nothing protected is unlocked: only addresses written in the page or in its playlist files.
 */
object PageAudio {
    class Result(val title: String, val tracks: List<Track>)

    private const val AUDIO = "mp3|m4a|m4b|aac|ogg|opus|flac"
    private val quoted = Regex("""["']([^"'<>\r\n]+?\.(?:$AUDIO)(?:\?[^"'<>\s]*)?)["']""", RegexOption.IGNORE_CASE)
    private val playlists = Regex(
        """(?:file|src|href|data-[\w-]+|pl)\s*[=:]\s*["']([^"'<>\r\n]+?\.(?:m3u|pls|txt|json)(?:\?[^"'<>\s]*)?)["']""",
        RegexOption.IGNORE_CASE)

    private fun clean(text: String) = text.replace("\\/", "/").replace("&amp;", "&").replace("&quot;", "\"")

    private fun absolute(base: String, link: String): String? = runCatching {
        URI(base).resolve(link.trim().replace(" ", "%20")).toString()
    }.getOrNull()?.takeIf { it.startsWith("http") }

    /** All audio addresses written in a page or playlist, in order, without repeats. */
    fun links(base: String, body: String): List<String> {
        val text = clean(body)
        val found = quoted.findAll(text).map { it.groupValues[1] }.toList() +
            // Plain playlists (m3u, pls) have the address alone on a line, without quotes.
            text.lineSequence().map { it.trim().substringAfter("=", it.trim()) }
                .filter { Regex("""^[^"'<>]+\.(?:$AUDIO)(\?\S*)?$""", RegexOption.IGNORE_CASE).matches(it) }.toList()
        return found.mapNotNull { absolute(base, it) }.distinct()
    }

    fun playlistLinks(base: String, body: String) =
        playlists.findAll(clean(body)).mapNotNull { absolute(base, it.groupValues[1]) }.distinct().take(5).toList()

    fun isAudioFile(url: String) =
        Regex("""\.(?:$AUDIO)$""", RegexOption.IGNORE_CASE).containsMatchIn(url.substringBefore('?'))

    private fun name(url: String) = runCatching {
        URLDecoder.decode(url.substringBefore('?').substringAfterLast('/'), "UTF-8").substringBeforeLast('.')
    }.getOrDefault(url)

    /** Returns the text of a page, or null when the address is audio itself. Blocking. */
    private fun fetch(url: String): Pair<String, String>? {
        val http = URL(url).openConnection() as HttpURLConnection
        http.connectTimeout = 10_000
        http.readTimeout = 15_000
        http.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) audio-player")
        try {
            if (http.responseCode !in 200..299) error("сайт ответил ${http.responseCode}")
            val type = http.contentType?.lowercase() ?: ""
            if (type.startsWith("audio/") && !type.contains("url")) return null
            val bytes = http.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16_384)
                while (out.size() < 4_000_000) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
            val charset = if (type.contains("1251")) charset("windows-1251") else Charsets.UTF_8
            return http.url.toString() to String(bytes, charset)
        } finally {
            http.disconnect()
        }
    }

    fun open(url: String): Result {
        val host = runCatching { URL(url).host }.getOrDefault(url)
        if (isAudioFile(url)) return Result(name(url), listOf(Track(name(url), host, url)))
        val page = fetch(url)
            ?: return Result(host, listOf(Track(host, url, url, radio = true)))
        val (address, body) = page
        var found = links(address, body)
        if (found.isEmpty()) {
            found = playlistLinks(address, body).flatMap { list ->
                runCatching { fetch(list)?.let { links(it.first, it.second) } }.getOrNull() ?: emptyList()
            }.distinct()
        }
        val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(body)?.groupValues?.get(1)?.let { clean(it).trim().take(60) }?.ifBlank { null } ?: host
        return Result(title, found.map { Track(name(it), title, it) })
    }
}
