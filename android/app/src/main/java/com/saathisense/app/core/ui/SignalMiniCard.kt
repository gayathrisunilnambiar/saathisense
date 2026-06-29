package com.saathisense.app.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saathisense.app.core.theme.AmberWarning
import com.saathisense.app.core.theme.CardWhite
import com.saathisense.app.core.theme.DarkGreen
import com.saathisense.app.core.theme.RedAlert
import com.saathisense.app.core.theme.SageGreen
import com.saathisense.app.core.theme.TextMuted

enum class SignalStatus { Normal, Mild, Significant }

fun deltaToStatus(delta: Float): SignalStatus = when {
    kotlin.math.abs(delta) < 0.8f  -> SignalStatus.Normal
    kotlin.math.abs(delta) < 1.5f  -> SignalStatus.Mild
    else                            -> SignalStatus.Significant
}

fun statusBorderColor(status: SignalStatus): Color = when (status) {
    SignalStatus.Normal      -> SageGreen
    SignalStatus.Mild        -> AmberWarning
    SignalStatus.Significant -> RedAlert
}

/**
 * Small card used in the Family Overview row.
 * [emoji] — icon character; [label] — signal name; [value] — today's value string;
 * [baseline] — comparison string; [delta] — z-score for border colour.
 */
@Composable
fun SignalMiniCard(
    emoji: String,
    label: String,
    value: String,
    baseline: String,
    delta: Float,
    modifier: Modifier = Modifier
) {
    val status = deltaToStatus(delta)
    val borderColor = statusBorderColor(status)

    Card(
        modifier = modifier.width(88.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(width = 3.dp, color = borderColor)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(emoji, fontSize = 22.sp, textAlign = TextAlign.Center)
            Text(
                label,
                fontSize = 11.sp,
                color = TextMuted,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Text(
                value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = DarkGreen,
                textAlign = TextAlign.Center
            )
            Text(
                "avg $baseline",
                fontSize = 11.sp,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
