package org.vorkinn.devi

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The launcher icon's cyan and violet, which are the same in both themes.
internal val BRAND_CYAN = Color(0xFF56D4F5)
internal val BRAND_VIOLET = Color(0xFF9E94FF)

// Midnight navy, from the launcher icon's background. Each step up is a little lighter.
private val NAVY_DIM = Color(0xFF0B0F1D)
private val NAVY_CANVAS = Color(0xFF0F1426)
private val NAVY_BAND = Color(0xFF151C34)
private val NAVY_BAR = Color(0xFF18203B)
private val NAVY_CHIP = Color(0xFF222C4E)
private val NAVY_BRIGHT = Color(0xFF2A355C)
private val NAVY_HAIRLINE = Color(0xFF212B4A)
private val NAVY_OUTLINE = Color(0xFF3A476E)
private val NAVY_TEXT = Color(0xFFECF1FA)
private val NAVY_QUIET_TEXT = Color(0xFF94A2C0)
private val NAVY_ON_CYAN = Color(0xFF052636)
private val NAVY_CYAN_CONTAINER = Color(0xFF153A59)
private val NAVY_ON_CYAN_CONTAINER = Color(0xFFC7EDFF)
private val NAVY_ON_VIOLET = Color(0xFF16124A)
private val NAVY_VIOLET_CONTAINER = Color(0xFF282659)
private val NAVY_ON_VIOLET_CONTAINER = Color(0xFFE2DFFF)
private val NAVY_LILAC = Color(0xFFC9BFFF)
private val NAVY_ON_LILAC = Color(0xFF1F1A52)
private val NAVY_LILAC_CONTAINER = Color(0xFF3A3477)
private val NAVY_ON_LILAC_CONTAINER = Color(0xFFE8E3FF)
// Light enough to read on the navy and on the bars, with little enough blue in it to stay plainly red.
private val NAVY_ERROR = Color(0xFFFF4C4C)
private val NAVY_ON_ERROR = Color(0xFF2D0508)
private val NAVY_ERROR_CONTAINER = Color(0xFF5C1A20)
private val NAVY_ON_ERROR_CONTAINER = Color(0xFFFFD9DB)

// Cool slate, which is the same hue as the navy and never pure white. Each step down is a little darker.
private val SLATE_BRIGHT = Color(0xFFFBFCFE)
private val SLATE_CANVAS = Color(0xFFF5F7FB)
private val SLATE_BAND = Color(0xFFEBF0F8)
private val SLATE_BAR = Color(0xFFE4EBF6)
private val SLATE_CHIP = Color(0xFFDCE4F2)
private val SLATE_DIM = Color(0xFFD3DBEA)
private val SLATE_HAIRLINE = Color(0xFFD7E0EE)
private val SLATE_OUTLINE = Color(0xFF8C9AB5)
private val SLATE_TEXT = Color(0xFF111827)
private val SLATE_QUIET_TEXT = Color(0xFF4B5873)
private val SLATE_BLUE = Color(0xFF2558B8)
private val SLATE_BLUE_CONTAINER = Color(0xFFD4E3FF)
private val SLATE_ON_BLUE_CONTAINER = Color(0xFF0D2554)
private val SLATE_TEAL = Color(0xFF0F6D85)
private val SLATE_TEAL_CONTAINER = Color(0xFFD1F0F8)
private val SLATE_ON_TEAL_CONTAINER = Color(0xFF073442)
private val SLATE_INDIGO = Color(0xFF5B4BC4)
private val SLATE_INDIGO_CONTAINER = Color(0xFFE4DFFF)
private val SLATE_ON_INDIGO_CONTAINER = Color(0xFF1A1160)
// A shade darker than the red of the dots and badges, which is too faint for small text on the bars.
private val SLATE_ERROR = Color(0xFFC01F2B)
private val SLATE_ERROR_CONTAINER = Color(0xFFFFDAD9)
private val SLATE_ON_ERROR_CONTAINER = Color(0xFF5C0A12)

internal val DeviDarkColorScheme =
    darkColorScheme(
        primary = BRAND_CYAN,
        onPrimary = NAVY_ON_CYAN,
        primaryContainer = NAVY_CYAN_CONTAINER,
        onPrimaryContainer = NAVY_ON_CYAN_CONTAINER,
        inversePrimary = SLATE_BLUE,
        secondary = BRAND_VIOLET,
        onSecondary = NAVY_ON_VIOLET,
        secondaryContainer = NAVY_VIOLET_CONTAINER,
        onSecondaryContainer = NAVY_ON_VIOLET_CONTAINER,
        tertiary = NAVY_LILAC,
        onTertiary = NAVY_ON_LILAC,
        tertiaryContainer = NAVY_LILAC_CONTAINER,
        onTertiaryContainer = NAVY_ON_LILAC_CONTAINER,
        background = NAVY_CANVAS,
        onBackground = NAVY_TEXT,
        surface = NAVY_CANVAS,
        onSurface = NAVY_TEXT,
        surfaceVariant = NAVY_CHIP,
        onSurfaceVariant = NAVY_QUIET_TEXT,
        surfaceTint = BRAND_CYAN,
        inverseSurface = NAVY_TEXT,
        inverseOnSurface = NAVY_BAR,
        error = NAVY_ERROR,
        onError = NAVY_ON_ERROR,
        errorContainer = NAVY_ERROR_CONTAINER,
        onErrorContainer = NAVY_ON_ERROR_CONTAINER,
        outline = NAVY_OUTLINE,
        outlineVariant = NAVY_HAIRLINE,
        scrim = Color.Black,
        surfaceBright = NAVY_BRIGHT,
        surfaceDim = NAVY_DIM,
        surfaceContainerLowest = NAVY_DIM,
        surfaceContainerLow = NAVY_BAND,
        surfaceContainer = NAVY_BAR,
        surfaceContainerHigh = NAVY_CHIP,
        surfaceContainerHighest = NAVY_BRIGHT,
    )

internal val DeviLightColorScheme =
    lightColorScheme(
        primary = SLATE_BLUE,
        onPrimary = Color.White,
        primaryContainer = SLATE_BLUE_CONTAINER,
        onPrimaryContainer = SLATE_ON_BLUE_CONTAINER,
        inversePrimary = BRAND_CYAN,
        secondary = SLATE_TEAL,
        onSecondary = Color.White,
        secondaryContainer = SLATE_TEAL_CONTAINER,
        onSecondaryContainer = SLATE_ON_TEAL_CONTAINER,
        tertiary = SLATE_INDIGO,
        onTertiary = Color.White,
        tertiaryContainer = SLATE_INDIGO_CONTAINER,
        onTertiaryContainer = SLATE_ON_INDIGO_CONTAINER,
        background = SLATE_CANVAS,
        onBackground = SLATE_TEXT,
        surface = SLATE_CANVAS,
        onSurface = SLATE_TEXT,
        surfaceVariant = SLATE_CHIP,
        onSurfaceVariant = SLATE_QUIET_TEXT,
        surfaceTint = SLATE_BLUE,
        inverseSurface = NAVY_BAR,
        inverseOnSurface = NAVY_TEXT,
        error = SLATE_ERROR,
        onError = Color.White,
        errorContainer = SLATE_ERROR_CONTAINER,
        onErrorContainer = SLATE_ON_ERROR_CONTAINER,
        outline = SLATE_OUTLINE,
        outlineVariant = SLATE_HAIRLINE,
        scrim = Color.Black,
        surfaceBright = SLATE_BRIGHT,
        surfaceDim = SLATE_DIM,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = SLATE_BAND,
        surfaceContainer = SLATE_BAR,
        surfaceContainerHigh = SLATE_CHIP,
        surfaceContainerHighest = SLATE_DIM,
    )

private val MATERIAL_TYPOGRAPHY = Typography()

// Tighter than Material's, as a list of rows takes more of them than a list of cards. Numbers in labels are all one
// width, so that versions and ages line up from one row to the next.
internal val DeviTypography =
    MATERIAL_TYPOGRAPHY.copy(
        titleLarge =
            MATERIAL_TYPOGRAPHY.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        titleMedium =
            MATERIAL_TYPOGRAPHY.titleMedium.copy(
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
            ),
        titleSmall =
            MATERIAL_TYPOGRAPHY.titleSmall.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
            ),
        labelMedium =
            MATERIAL_TYPOGRAPHY.labelMedium.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
        labelSmall =
            MATERIAL_TYPOGRAPHY.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
    )

internal val DeviShapes =
    Shapes(small = RoundedCornerShape(6.dp), medium = RoundedCornerShape(8.dp), large = RoundedCornerShape(14.dp))

/**
 * Devi's colours, type and shapes.
 *
 * @param darkTheme midnight navy rather than cool slate, which follows the phone unless told otherwise
 */
@Composable
fun DeviTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DeviDarkColorScheme else DeviLightColorScheme,
        typography = DeviTypography,
        shapes = DeviShapes,
        content = content,
    )
}
