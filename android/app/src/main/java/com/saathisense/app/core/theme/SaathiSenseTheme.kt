package com.saathisense.app.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── Brand palette ────────────────────────────────────────────────────────────
val DarkGreen      = Color(0xFF1B4332)
val MintGreen      = Color(0xFFD8F3DC)
val SageGreen      = Color(0xFF95D5B2)
val ForestMid      = Color(0xFF2D6A4F)
val AmberWarning   = Color(0xFFD46B08)
val RedAlert       = Color(0xFFD4380D)
val CardWhite      = Color(0xFFFFFFFF)
val BackgroundMint = Color(0xFFD8F3DC)
val TextPrimary    = Color(0xFF1B4332)
val TextMuted      = Color(0xFF52796F)

private val SaathiColorScheme = lightColorScheme(
    primary            = DarkGreen,
    onPrimary          = CardWhite,
    primaryContainer   = MintGreen,
    onPrimaryContainer = DarkGreen,
    secondary          = SageGreen,
    onSecondary        = DarkGreen,
    tertiary           = AmberWarning,
    onTertiary         = CardWhite,
    background         = BackgroundMint,
    onBackground       = TextPrimary,
    surface            = CardWhite,
    onSurface          = TextPrimary,
    surfaceVariant     = MintGreen,
    onSurfaceVariant   = TextMuted,
    error              = RedAlert,
    onError            = CardWhite,
    outline            = SageGreen,
    outlineVariant     = Color(0xFFB7E4C7),
)

// ── Typography — minimum 18sp, bold headlines ────────────────────────────────
val SaathiTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 36.sp, fontWeight = FontWeight.Bold,
        lineHeight = 44.sp, color = TextPrimary
    ),
    displayMedium = TextStyle(
        fontSize = 28.sp, fontWeight = FontWeight.Bold,
        lineHeight = 36.sp, color = TextPrimary
    ),
    headlineLarge = TextStyle(
        fontSize = 28.sp, fontWeight = FontWeight.Bold,
        lineHeight = 36.sp, color = TextPrimary
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp, fontWeight = FontWeight.Bold,
        lineHeight = 32.sp, color = TextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp, fontWeight = FontWeight.Bold,
        lineHeight = 30.sp, color = TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
        lineHeight = 28.sp, color = TextPrimary
    ),
    bodyLarge = TextStyle(
        fontSize = 18.sp, fontWeight = FontWeight.Normal,
        lineHeight = 26.sp, color = TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 16.sp, fontWeight = FontWeight.Normal,
        lineHeight = 24.sp, color = TextMuted
    ),
    labelLarge = TextStyle(
        fontSize = 18.sp, fontWeight = FontWeight.Medium,
        lineHeight = 24.sp, color = TextPrimary
    ),
    labelMedium = TextStyle(
        fontSize = 14.sp, fontWeight = FontWeight.Medium,
        lineHeight = 20.sp, color = TextMuted
    ),
    labelSmall = TextStyle(
        fontSize = 14.sp, fontWeight = FontWeight.Normal,
        lineHeight = 18.sp, color = TextMuted
    ),
)

private val SaathiShapes = Shapes(
    small      = RoundedCornerShape(8.dp),
    medium     = RoundedCornerShape(12.dp),
    large      = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun SaathiSenseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SaathiColorScheme,
        typography  = SaathiTypography,
        shapes      = SaathiShapes,
        content     = content
    )
}

val MinTouchTarget = 56.dp
val CardRadius     = 16.dp
val ButtonRadius   = 24.dp
