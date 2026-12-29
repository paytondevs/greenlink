package dev.payton.betterblue.ui.theme

import android.os.Build
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.payton.betterblue.R
import dev.payton.betterblue.data.ThemePreference
import dev.payton.betterblue.data.VehicleTitleStyle

/**
 * Bundled Google Sans family used across the entire Greenlink interface.
 */
val GoogleSansFontFamily: FontFamily = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_bold, FontWeight.Bold),
)

/**
 * Bundled Google Sans Flex Rounded (ROND=100) for expressive hero numerals
 * such as the priority battery/range readout.
 */
val GoogleSansRoundedFontFamily: FontFamily = FontFamily(
    Font(R.font.google_sans_rounded_bold, FontWeight.Normal),
    Font(R.font.google_sans_rounded_bold, FontWeight.Medium),
    Font(R.font.google_sans_rounded_bold, FontWeight.SemiBold),
    Font(R.font.google_sans_rounded_bold, FontWeight.Bold),
)

data class TitleFontAxes(
    val weight: Float,
    val width: Float,
    val roundness: Float,
)

fun VehicleTitleStyle.targetAxes(): TitleFontAxes = when (this) {
    VehicleTitleStyle.NORMAL -> TitleFontAxes(weight = 600f, width = 100f, roundness = 0f)
    VehicleTitleStyle.BOLD_CONDENSED -> TitleFontAxes(weight = 850f, width = 68f, roundness = 0f)
    VehicleTitleStyle.THIN_CONDENSED -> TitleFontAxes(weight = 220f, width = 68f, roundness = 0f)
    VehicleTitleStyle.BOLD_EXPANDED_ROUNDED -> TitleFontAxes(weight = 850f, width = 132f, roundness = 100f)
    VehicleTitleStyle.THIN_EXPANDED_SHARP -> TitleFontAxes(weight = 220f, width = 132f, roundness = 0f)
}

@OptIn(ExperimentalTextApi::class)
fun variableGoogleSansFlexFamily(
    weight: Float,
    width: Float,
    roundness: Float,
): FontFamily {
    val w = weight.toInt().coerceIn(100, 1000)
    val wd = width.coerceIn(25f, 151f)
    val r = roundness.coerceIn(0f, 100f)
    return FontFamily(
        Font(
            resId = R.font.google_sans_flex_variable,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(w),
                FontVariation.width(wd),
                FontVariation.Setting("ROND", r),
                FontVariation.opticalSizing(24.sp),
            ),
        ),
    )
}

/**
 * Material 3 Expressive spring physics tokens — springy, nonlinear spatial motion
 * paired with critically-damped organic effects curves.
 */
object ExpressiveMotion {
    fun <T> fastSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.60f,
        stiffness = 780f,
    )

    fun <T> defaultSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.62f,
        stiffness = 360f,
    )

    fun <T> slowSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.68f,
        stiffness = 220f,
    )

    fun <T> defaultEffects(): SpringSpec<T> = spring(
        dampingRatio = 1.0f,
        stiffness = 620f,
    )

    fun <T> fastEffects(): SpringSpec<T> = spring(
        dampingRatio = 1.0f,
        stiffness = 1400f,
    )
}

private val BaseTypography = Typography()

private val GreenlinkTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = GoogleSansFontFamily),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = GoogleSansFontFamily),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = GoogleSansFontFamily),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = GoogleSansFontFamily),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = GoogleSansFontFamily),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = GoogleSansFontFamily),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = GoogleSansFontFamily),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = GoogleSansFontFamily),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = GoogleSansFontFamily),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = GoogleSansFontFamily),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = GoogleSansFontFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = GoogleSansFontFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = GoogleSansFontFamily),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = GoogleSansFontFamily),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = GoogleSansFontFamily),
)

internal val LightColors = lightColorScheme(
    primary = Color(0xFF0B57A4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD4E3FF),
    onPrimaryContainer = Color(0xFF001C3A),
    secondary = Color(0xFF006A6A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E7),
    onSecondaryContainer = Color(0xFF002020),
    tertiary = Color(0xFF3E5AA9),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDBE1FF),
    onTertiaryContainer = Color(0xFF00174B),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF181C22),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF181C22),
    surfaceVariant = Color(0xFFE0E5EE),
    onSurfaceVariant = Color(0xFF43474E),
    outline = Color(0xFF73777F),
    outlineVariant = Color(0xFFC3C7CF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F4FA),
    surfaceContainer = Color(0xFFEAEFF7),
    surfaceContainerHigh = Color(0xFFE3E9F2),
    surfaceContainerHighest = Color(0xFFDCE3ED),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFA5C8FF),
    onPrimary = Color(0xFF00315F),
    primaryContainer = Color(0xFF004787),
    onPrimaryContainer = Color(0xFFD4E3FF),
    secondary = Color(0xFF7AD6D5),
    onSecondary = Color(0xFF003737),
    secondaryContainer = Color(0xFF004F4F),
    onSecondaryContainer = Color(0xFF97F2F1),
    tertiary = Color(0xFFB5C4FF),
    onTertiary = Color(0xFF062978),
    tertiaryContainer = Color(0xFF234190),
    onTertiaryContainer = Color(0xFFDBE1FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF10141A),
    onBackground = Color(0xFFE1E6EE),
    surface = Color(0xFF10141A),
    onSurface = Color(0xFFE1E6EE),
    surfaceVariant = Color(0xFF42474E),
    onSurfaceVariant = Color(0xFFC2C7CE),
    outline = Color(0xFF8C9198),
    outlineVariant = Color(0xFF42474E),
    surfaceContainerLowest = Color(0xFF0B0E13),
    surfaceContainerLow = Color(0xFF161B22),
    surfaceContainer = Color(0xFF1C212A),
    surfaceContainerHigh = Color(0xFF252C36),
    surfaceContainerHighest = Color(0xFF2F3743),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
fun BetterBlueTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = ExpressiveShapes,
        typography = GreenlinkTypography,
        content = content,
    )
}
