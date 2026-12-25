package ru.enzo.muzzz.player

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.widget.Button
import android.widget.LinearLayout

/** The two halves of the app, always on top: the player and the audio router. */
fun modeSwitch(context: Context, skin: Skin, routing: Boolean, other: () -> Unit) = LinearLayout(context).also { box ->
    fun part(label: String, selected: Boolean) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        stateListAnimator = null
        setTypeface(if (skin.mono) Typeface.MONOSPACE else typeface, Typeface.BOLD)
        setTextColor(if (selected) skin.background else skin.text)
        background = if (selected) ColorDrawable(skin.accent)
        else Plate(skin, resources.displayMetrics.density)
        if (!selected) setOnClickListener { other() }
        box.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }
    part("♫ Плеер", !routing)
    part("⇄ Маршруты", routing)
}

fun currentSkin(context: Context): Skin =
    Skin.all.firstOrNull { it.name == context.playerPrefs().getString("theme", null) } ?: Skin.all[0]
