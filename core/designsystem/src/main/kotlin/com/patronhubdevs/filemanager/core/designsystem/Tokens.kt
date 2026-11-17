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
