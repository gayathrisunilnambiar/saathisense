package com.saathisense.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saathisense.app.core.theme.AmberWarning
import com.saathisense.app.core.theme.CardWhite
import com.saathisense.app.core.theme.DarkGreen
import com.saathisense.app.core.theme.MintGreen
import com.saathisense.app.core.theme.RedAlert

enum class BadgeVariant { Good, Watch, Alert, Tier1, Tier2, Tier3, Neutral }

@Composable
fun SaathiBadge(
    label: String,
    variant: BadgeVariant,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (variant) {
        BadgeVariant.Good    -> MintGreen to DarkGreen
        BadgeVariant.Watch   -> Color(0xFFFFF3CD) to AmberWarning
        BadgeVariant.Alert   -> Color(0xFFFFE4DE) to RedAlert
        BadgeVariant.Tier1   -> Color(0xFFFFF3CD) to AmberWarning
        BadgeVariant.Tier2   -> Color(0xFFFFE4CC) to Color(0xFFD46B08)
        BadgeVariant.Tier3   -> Color(0xFFFFE4DE) to RedAlert
        BadgeVariant.Neutral -> Color(0xFFF0F0F0) to Color(0xFF666666)
    }
    Box(
        modifier = modifier
            .background(bg, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Left accent bar used on alert cards */
@Composable
fun TierAccentColor(tier: Int): Color = when (tier) {
    1    -> AmberWarning
    2    -> Color(0xFFD46B08)
    else -> RedAlert
}

fun tierBadgeVariant(tier: Int) = when (tier) {
    1    -> BadgeVariant.Tier1
    2    -> BadgeVariant.Tier2
    else -> BadgeVariant.Tier3
}
