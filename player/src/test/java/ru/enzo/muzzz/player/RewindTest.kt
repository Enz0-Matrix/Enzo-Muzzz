package ru.enzo.muzzz.player

import org.junit.Assert.assertEquals
import org.junit.Test

class RewindTest {
    @Test fun growsWithPause() = assertEquals(
        listOf(0L, 3_000L, 10_000L, 30_000L),
        listOf(5_000L, 60_000L, 600_000L, 7_200_000L).map { rewindAfter(it) })
}
