package ru.enzo.muzzz.player

/** How far to step back after a pause in a book, so the thread is not lost. */
fun rewindAfter(pauseMs: Long): Long = when {
    pauseMs < 10_000 -> 0
    pauseMs < 5 * 60_000 -> 3_000
    pauseMs < 60 * 60_000 -> 10_000
    else -> 30_000
}

/** Tracks longer than this are treated as books. */
const val BOOK_MS = 10 * 60 * 1000L
