package ru.enzo.muzzz

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Log {
    fun file(c: Context) = File(c.filesDir, "muzzz.log")

    @Synchronized
    fun add(c: Context, line: String) {
        val time = SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(Date())
        file(c).appendText("$time $line\n")
    }

    fun read(c: Context) = file(c).let { if (it.exists()) it.readText() else "" }
}
