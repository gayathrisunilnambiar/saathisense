package com.saathisense.app.core.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saathisense.app.core.theme.ButtonRadius
import com.saathisense.app.core.theme.CardWhite
import com.saathisense.app.core.theme.DarkGreen
import com.saathisense.app.core.theme.MintGreen
import com.saathisense.app.core.theme.MinTouchTarget

/** Dark green filled — primary CTA */
@Composable
fun SaathiPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(ButtonRadius),
        colors = ButtonDefaults.buttonColors(
            containerColor = DarkGreen,
            contentColor = CardWhite,
            disabledContainerColor = DarkGreen.copy(alpha = 0.38f),
            disabledContentColor = CardWhite.copy(alpha = 0.38f)
        ),
        modifier = modifier.height(MinTouchTarget)
    ) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Mint filled — secondary / soft action */
@Composable
fun SaathiSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(ButtonRadius),
        colors = ButtonDefaults.buttonColors(
            containerColor = MintGreen,
            contentColor = DarkGreen
        ),
        modifier = modifier.height(MinTouchTarget),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
    ) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Dark green outline — tertiary */
@Composable
fun SaathiOutlinedButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(ButtonRadius),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = DarkGreen),
        modifier = modifier.height(48.dp)
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}
