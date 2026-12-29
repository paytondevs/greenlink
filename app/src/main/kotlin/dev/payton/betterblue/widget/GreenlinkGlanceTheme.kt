package dev.payton.betterblue.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.glance.GlanceTheme
import androidx.glance.material3.ColorProviders
import dev.payton.betterblue.ui.theme.DarkColors
import dev.payton.betterblue.ui.theme.LightColors

private val FallbackGlanceColors = ColorProviders(
    light = LightColors,
    dark = DarkColors,
)

/**
 * Material 3 Expressive Glance theme: automatically adopts Material You dynamic
 * wallpaper colors on Android 12+ (API 31+) and Greenlink's Light/Dark M3 palette
 * on API 28–30.
 */
@Composable
fun GreenlinkGlanceTheme(
    content: @Composable () -> Unit,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceTheme(content = content)
    } else {
        GlanceTheme(
            colors = FallbackGlanceColors,
            content = content,
        )
    }
}

/**
 * Resolves the live [ColorScheme] matching the launcher's current night mode and
 * Material You wallpaper palette for Canvas-rendered progress gauges and wavy bars.
 */
fun resolveWidgetColorScheme(context: Context): ColorScheme {
    val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    val isDark = nightMask == Configuration.UI_MODE_NIGHT_YES
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> DarkColors
        else -> LightColors
    }
}
