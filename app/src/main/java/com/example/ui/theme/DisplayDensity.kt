package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.compositionLocalOf

enum class DisplayDensity(
    val label: String,
    val description: String,
) {
    STANDARD(
        label = "Standard",
        description = "Balanced spacing, full chart bars, and detailed labels",
    ),
    COMPACT(
        label = "Compact",
        description = "High-density charts & cards tuned for 360dp worker phones",
    ),
}

val LocalDisplayDensity = compositionLocalOf { DisplayDensity.STANDARD }

object DisplayDensityPreferences {
    private const val PREFS_NAME = "markhor_ui_prefs"
    private const val KEY_DISPLAY_DENSITY = "display_density"

    fun load(context: Context): DisplayDensity {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_DISPLAY_DENSITY, DisplayDensity.STANDARD.name)
        return DisplayDensity.entries.firstOrNull { it.name == raw } ?: DisplayDensity.STANDARD
    }

    fun save(context: Context, density: DisplayDensity) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISPLAY_DENSITY, density.name)
            .apply()
    }
}
