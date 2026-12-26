package ru.enzo.muzzz.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PageAudioTest {
    private val base = "https://example.org/book/one/"

    @Test fun findsFilesInPage() = assertEquals(
        listOf("https://example.org/a/01.mp3", "https://cdn.example.org/02%20x.mp3?k=1"),
        PageAudio.links(base, """<audio src="/a/01.mp3"></audio>
            <script>var p=[{"file":"https:\/\/cdn.example.org\/02 x.mp3?k=1"},{"file":"/a/01.mp3"}]</script>"""))

    @Test fun readsPlainPlaylist() = assertEquals(
        listOf("https://example.org/book/one/1.mp3", "https://example.org/2.mp3"),
        PageAudio.links(base, "#EXTM3U\n1.mp3\nFile2=https://example.org/2.mp3\n"))

    @Test fun findsPlaylistReference() = assertEquals(
        listOf("https://example.org/pl/book.txt"),
        PageAudio.playlistLinks(base, """new Playerjs({id:"p", file:"/pl/book.txt"})"""))
}
