package com.saathisense.app.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.saathisense.app.core.theme.AmberWarning
import com.saathisense.app.core.theme.MintGreen
import com.saathisense.app.core.theme.RedAlert

/**
 * Three-segment horizontal bar: mint (good) → amber (watch) → red (alert).
 * [position] is 0.0–1.0; marker is drawn as a white circle with dark border.
 */
@Composable
fun SaathiProgressBar(
    position: Float,                  // 0.0 (good) → 1.0 (alert)
    modifier: Modifier = Modifier
) {
    val clampedPos = position.coerceIn(0f, 1f)
    val barHeight = 10.dp
    val markerRadius = 8.dp

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(markerRadius * 2)
    ) {
        val totalWidth = size.width
        val segW = totalWidth / 3f
        val barTop = (size.height - barHeight.toPx()) / 2f
        val cornerPx = barHeight.toPx() / 2f

        // Segment 1 — mint
        drawRoundRect(
            color = MintGreen,
            topLeft = Offset(0f, barTop),
            size = Size(segW, barHeight.toPx()),
            cornerRadius = CornerRadius(cornerPx, cornerPx)
        )
        // Segment 2 — amber
        drawRect(
            color = AmberWarning.copy(alpha = 0.55f),
            topLeft = Offset(segW, barTop),
            size = Size(segW, barHeight.toPx())
        )
        // Segment 3 — red
        drawRoundRect(
            color = RedAlert.copy(alpha = 0.55f),
            topLeft = Offset(segW * 2, barTop),
            size = Size(segW, barHeight.toPx()),
            cornerRadius = CornerRadius(cornerPx, cornerPx)
        )

        // Position marker
        val markerX = clampedPos * totalWidth
        val markerY = size.height / 2f
        drawCircle(color = Color.White, radius = markerRadius.toPx(), center = Offset(markerX, markerY))
        drawCircle(
            color = Color(0xFF1B4332),
            radius = markerRadius.toPx(),
            center = Offset(markerX, markerY),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f)
        )
    }
}
