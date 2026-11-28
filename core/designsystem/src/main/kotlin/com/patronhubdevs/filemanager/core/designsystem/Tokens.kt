package com.patronhubdevs.filemanager.core.designsystem

import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Centralized design tokens. Screens must reference these instead of hard-coding values so the
 * whole app can be re-tuned in one place.
 */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object IconSize {
    val sm = 18.dp
    val md = 24.dp
    val lg = 32.dp
}

object Dimens {
    /** Minimum interactive target (accessibility guideline). */
    val touchTarget = 48.dp
    val listRowVerticalPadding = 8.dp
    val gridMinCell = 104.dp
    val gridThumb = 72.dp
    val progressHeight = 6.dp
    val brandBadge = 36.dp
    val categoryTileMinWidth = 96.dp
    val borderWidth = 1.dp

    /** At or above this width (dp) navigation switches from bottom bar to rail and content is capped. */
    val wideBreakpoint = 600.dp
    val contentMaxWidth = 840.dp
}

object Elevation {
    val none = 0.dp
    val low = 1.dp
    val medium = 3.dp
}

/** Restrained corner radii: small and consistent, no pill-shaped cards. */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Semantic status colors. Status is never conveyed by color alone: always pair with an icon or text. */
@Immutable
class SemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

internal val LightSemanticColors = SemanticColors(
    success = Color(0xFF1B7F3B), onSuccess = Color.White,
    successContainer = Color(0xFFD7F5DD), onSuccessContainer = Color(0xFF00210C),
    warning = Color(0xFF8A5100), onWarning = Color.White,
    warningContainer = Color(0xFFFFDDB8), onWarningContainer = Color(0xFF2C1600),
)

internal val DarkSemanticColors = SemanticColors(
    success = Color(0xFF7ADB8E), onSuccess = Color(0xFF003914),
    successContainer = Color(0xFF00531F), onSuccessContainer = Color(0xFFD7F5DD),
    warning = Color(0xFFFFB86B), onWarning = Color(0xFF4A2800),
    warningContainer = Color(0xFF6A3C00), onWarningContainer = Color(0xFFFFDDB8),
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

/**
 * Restrained per-type accents for file icons (images, video, audio, documents, archives, APKs).
 * Muted so a long list does not turn into a rainbow; type is also always carried by the icon shape
 * and the label, never by color alone.
 */
enum class AccentRole { IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APK, FOLDER, NEUTRAL }

@Immutable
class TypeAccent(val color: Color, val container: Color)

private fun accent(light: Long, lightBg: Long, dark: Long, darkBg: Long, isDark: Boolean) =
    if (isDark) TypeAccent(Color(dark), Color(darkBg)) else TypeAccent(Color(light), Color(lightBg))

/** Returns the accent for [role]. WCAG contrast of each color on its own container was computed offline (script, not a device): every pair >= 4.5:1 in light and dark. */
fun typeAccent(role: AccentRole, isDark: Boolean): TypeAccent? = when (role) {
    AccentRole.IMAGE -> accent(0xFF8A3B7D, 0xFFFBE3F5, 0xFFF1B0E3, 0xFF5A1F51, isDark)
    AccentRole.VIDEO -> accent(0xFFA3321F, 0xFFFFE1DB, 0xFFFFB4A3, 0xFF6B1B0E, isDark)
    AccentRole.AUDIO -> accent(0xFF00696B, 0xFFCDF4F5, 0xFF4FDADD, 0xFF004F51, isDark)
    AccentRole.DOCUMENT -> accent(0xFF1B5FBF, 0xFFD8E3FF, 0xFFABC7FF, 0xFF00458F, isDark)
    AccentRole.ARCHIVE -> accent(0xFF7A5A00, 0xFFFFEBBE, 0xFFF0C25E, 0xFF4F3B00, isDark)
    AccentRole.APK -> accent(0xFF176B32, 0xFFD7F5DD, 0xFF7ADB8E, 0xFF00531F, isDark)
    AccentRole.FOLDER, AccentRole.NEUTRAL -> null
}
