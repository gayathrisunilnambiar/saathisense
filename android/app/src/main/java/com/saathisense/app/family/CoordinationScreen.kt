package com.saathisense.app.family

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.saathisense.app.core.theme.*
import com.saathisense.app.core.ui.*
import com.saathisense.app.data.api.AlertDto

private val OUTCOMES = listOf(
    "Much better 😊" to "better",
    "About the same 😐" to "same",
    "Still concerned 😔" to "concerned"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoordinationScreen(
    alertId: String,
    onBack: () -> Unit,
    viewModel: FamilyViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val alert = uiState.alerts.find { it.id == alertId }

    LaunchedEffect(alertId) { viewModel.markAlertRead(alertId) }

    Scaffold(
        containerColor = BackgroundMint,
        topBar = {
            TopAppBar(
                title = { Text("Alert Details", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = DarkGreen)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BackgroundMint)
            )
        }
    ) { padding ->
        if (alert == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DarkGreen)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item { AlertDetailCard(alert = alert, elderName = uiState.elderName) }
            item { ActionsCard(alert = alert, onClaim = { action -> viewModel.claimAction(alertId, action) }) }
            if (alert.status == "claimed") {
                item { OutcomeCard(onOutcomeSelected = { outcome -> viewModel.resolveAlert(alertId, outcome) }) }
            }
        }
    }
}

@Composable
private fun AlertDetailCard(alert: AlertDto, elderName: String) {
    val accentColor = when (alert.tier) {
        1    -> AmberWarning
        2    -> Color(0xFFD46B08)
        else -> RedAlert
    }

    SaathiCard(modifier = Modifier.fillMaxWidth()) {
        Row {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(accentColor, RoundedCornerShape(topStart = CardRadius, bottomStart = CardRadius))
            )
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tier ${alert.tier} Alert", style = MaterialTheme.typography.titleLarge)
                    SaathiBadge(
                        label = when (alert.status) {
                            "resolved" -> "Resolved"
                            "claimed"  -> "Claimed"
                            else       -> "Active"
                        },
                        variant = when (alert.status) {
                            "resolved" -> BadgeVariant.Good
                            "claimed"  -> BadgeVariant.Neutral
                            else       -> tierBadgeVariant(alert.tier)
                        }
                    )
                }

                Text(
                    buildAlertDetailBody(alert.tier, elderName, alert.consecutiveAnomalousDays),
                    style = MaterialTheme.typography.bodyLarge
                )

                if (alert.topSignal.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .background(MintGreen, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "Main signal: ${alert.topSignal.replace("_delta", "").replace("_", " ")}",
                            fontSize = 14.sp, color = DarkGreen, fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionsCard(alert: AlertDto, onClaim: (String) -> Unit) {
    SaathiCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Suggested actions", style = MaterialTheme.typography.titleLarge)

            alert.suggestedActions.forEach { action ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(action, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    if (alert.status !in listOf("claimed", "resolved")) {
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onClaim(action) },
                            shape = RoundedCornerShape(ButtonRadius),
                            colors = ButtonDefaults.buttonColors(containerColor = MintGreen, contentColor = DarkGreen),
                            modifier = Modifier.height(40.dp),
                            elevation = ButtonDefaults.buttonElevation(0.dp)
                        ) {
                            Text("I'll do this", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF0F0F0))
            }
        }
    }
}

@Composable
private fun OutcomeCard(onOutcomeSelected: (String) -> Unit) {
    SaathiCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("How did it go?", style = MaterialTheme.typography.titleLarge)
            Text(
                "Your feedback helps improve future alerts.",
                style = MaterialTheme.typography.bodyMedium
            )
            OUTCOMES.forEach { (label, value) ->
                SaathiSecondaryButton(
                    label = label,
                    onClick = { onOutcomeSelected(value) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun buildAlertDetailBody(tier: Int, name: String, days: Int) = when (tier) {
    1    -> "$name has shown unusual patterns for $days consecutive days. A simple check-in call can help."
    2    -> "$name's mood and behaviour signals have been lower for $days days. Consider planning a visit."
    else -> "$name's wellness has been significantly lower for $days days. Please consider speaking with their doctor."
}
