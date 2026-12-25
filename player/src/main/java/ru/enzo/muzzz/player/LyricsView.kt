package ru.enzo.muzzz.player

import android.content.Context
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.widget.ScrollView
import android.widget.TextView

/**
 * Full lyrics with finger scrolling. Follows the music by itself: exactly for timed lyrics,
 * in proportion to the track for plain ones. After a touch it waits a while before following again.
 */
class LyricsView(context: Context, private val skin: Skin) : ScrollView(context) {
    private val text = TextView(context).apply {
        textSize = 19f
        gravity = Gravity.CENTER_HORIZONTAL
        setTextColor(skin.text)
        setLineSpacing(0f, 1.3f)
    }
    private var lines = listOf<Pair<Long, String>>()
    private var starts = listOf<Int>()
    private var current = -1
    private var touchedAt = -60_000L

    init {
        addView(text)
        isVerticalScrollBarEnabled = true
    }

    fun show(newLines: List<Pair<Long, String>>) {
        if (newLines == lines && text.length() > 0) return
        lines = newLines
        current = -1
        var offset = 0
        starts = lines.map { val start = offset; offset += it.second.length + 1; start }
        text.text = if (lines.isEmpty()) "Слов для этого трека нет" else lines.joinToString("\n") { it.second }
        scrollTo(0, 0)
    }

    fun follow(position: Long, duration: Long) {
        if (lines.isEmpty()) return
        val idle = SystemClock.uptimeMillis() - touchedAt > 6_000
        if (lines.first().first < 0) {
            val room = text.height - height
            if (idle && duration > 0 && room > 0) smoothScrollTo(0, (room * position / duration).toInt())
            return
        }
        val now = lines.indexOfLast { it.first in 0..position }
        if (now != current) {
            current = now
            val all = SpannableString(lines.joinToString("\n") { it.second })
            if (now >= 0) all.setSpan(ForegroundColorSpan(skin.accent), starts[now],
                starts[now] + lines[now].second.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.text = all
        }
        val layout = text.layout ?: return
        if (idle && now >= 0) {
            smoothScrollTo(0, maxOf(0, layout.getLineTop(layout.getLineForOffset(starts[now])) - height / 3))
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touchedAt = SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(event)
    }
}
