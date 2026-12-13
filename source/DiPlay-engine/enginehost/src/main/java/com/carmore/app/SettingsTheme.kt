package com.carmore.app

import android.content.Context

/** Shared CarMore appearance helper for the unified app pages. */
object SettingsTheme {

    private const val THEME_CLASS = "n8"

    fun isDark(context: Context): Boolean = runCatching {
        val cls = Class.forName(THEME_CLASS)
        val field = cls.getDeclaredField("a")
        field.isAccessible = true
        val mode = field.get(null) as? String ?: "light"
        mode == "dark" ||
            (mode == "system" &&
                (context.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES)
    }.getOrDefault(false)

    // The shell returns a Holo window with a second framed panel on older head units.
    // Material draws the alert as a single surface, in the same day/night mode as the shell.
    fun dialogTheme(context: Context): Int =
        if (isDark(context)) android.R.style.Theme_Material_Dialog_Alert
        else android.R.style.Theme_Material_Light_Dialog_Alert
}
