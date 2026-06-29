package com.saathisense.app.family

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottomAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStartAxis
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.saathisense.app.R
import com.saathisense.app.core.theme.*
import com.saathisense.app.core.ui.*
import com.saathisense.app.data.api.AlertDto
import com.saathisense.app.data.api.WellnessScoreDto

// ── Bottom nav definitions ────────────────────────────────────────────────────

private sealed class FamilyTab(val label: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) {
    object Home     : FamilyTab("Home",    Icons.Filled.Home,         Icons.Outlined.Home)
    object Alerts   : FamilyTab("Alerts",  Icons.Filled.Notifications, Icons.Outlined.Notifications)
    object History  : FamilyTab("History", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth)
    object Settings : FamilyTab("Settings",Icons.Filled.Settings,     Icons.Outlined.Settings)
}

private val FAMILY_TABS = listOf(
    FamilyTab.Home, FamilyTab.Alerts, FamilyTab.History, FamilyTab.Settings
)

// ── Root screen ───────────────────────────────────────────────────────────────

@Composable
fun FamilyHomeScreen(
    onNavigateToCoordination: (String) -> Unit,
    viewModel: FamilyViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }

    val unreadAlertCount = uiState.alerts.count { it.status == "unread" }

    if (uiState.isLoading) {
        Box(
            Modifier
                .fillMaxSize()
                .background(BackgroundMint),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator(color = DarkGreen) }
        return
    }

    Scaffold(
        containerColor = BackgroundMint,
        bottomBar = {
            NavigationBar(
                containerColor = Color.White,
                modifier = Modifier.height(60.dp)
            ) {
                FAMILY_TABS.forEachIndexed { index, tab ->
                    val isSelected = selectedTab == index
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { selectedTab = index },
                        icon = {
                            Box {
                                Icon(
                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                    tint = if (isSelected) DarkGreen else Color(0xFF9E9E9E)
                                )
                                if (tab is FamilyTab.Alerts && unreadAlertCount > 0) {
                                    Badge(
                                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
                                        containerColor = RedAlert
                                    ) {
                                        Text("$unreadAlertCount", color = Color.White, fontSize = 10.sp)
                                    }
                                }
                            }
                        },
                        label = {
                            Text(
                                tab.label,
                                fontSize = 11.sp,
                                color = if (isSelected) DarkGreen else Color(0xFF9E9E9E)
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MintGreen
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> OverviewTab(uiState)
                1 -> AlertsTab(
                    alerts = uiState.alerts,
                    elderName = uiState.elderName,
                    onClaim = { alertId, action -> viewModel.claimAction(alertId, action) },
                    onResolve = { alertId, outcome -> viewModel.resolveAlert(alertId, outcome) },
                    onViewDetail = { alertId -> onNavigateToCoordination(alertId) }
                )
                2 -> HistoryTab(scores = uiState.recentScores)
                3 -> SettingsTab(viewModel = viewModel)
            }
        }
    }
}

// ── Tab 1: Overview ───────────────────────────────────────────────────────────

@Composable
private fun OverviewTab(uiState: FamilyUiState) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 20.dp)
    ) {
        // ── Wellness score card (LimeHealth-style) ──────────────────────────
        item {
            WellnessScoreCard(uiState = uiState)
        }

        // ── Signal mini-cards row ───────────────────────────────────────────
        item {
            val latest = uiState.recentScores.lastOrNull()
            if (latest != null) {
                Text(
                    "Today's signals",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val d = latest.deltaVector
                    SignalMiniCard(
                        emoji = "😊", label = "Mood",
                        value = moodLabel(latest.deltaVector["mood_score_delta"] ?: 0f),
                        baseline = "3/5",
                        delta = d["mood_score_delta"] ?: 0f
                    )
                    SignalMiniCard(
                        emoji = "📱", label = "Screen time",
                        value = deltaLabel(d["entertainment_min_delta"] ?: 0f),
                        baseline = "avg",
                        delta = d["entertainment_min_delta"] ?: 0f
                    )
                    SignalMiniCard(
                        emoji = "📞", label = "Calls",
                        value = deltaLabel(d["call_count_delta"] ?: 0f),
                        baseline = "avg",
                        delta = d["call_count_delta"] ?: 0f
                    )
                    SignalMiniCard(
                        emoji = "🌅", label = "Wake time",
                        value = deltaLabel(d["first_unlock_hour_delta"] ?: 0f),
                        baseline = "avg",
                        delta = d["first_unlock_hour_delta"] ?: 0f
                    )
                }
            } else {
                SaathiCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            "Signal data will appear after the first day of monitoring.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextMuted
                        )
                    }
                }
            }
        }

        // ── Active alert suggestion (if any unread alert) ───────────────────
        item {
            val topAlert = uiState.alerts.firstOrNull { it.status == "unread" }
            if (topAlert != null) {
                SuggestedActionCard(alert = topAlert, elderName = uiState.elderName)
            }
        }
    }
}

@Composable
private fun WellnessScoreCard(uiState: FamilyUiState) {
    val latestScore = uiState.recentScores.lastOrNull()
    val (statusLabel, badgeVariant, barPos) = when {
        latestScore == null           -> Triple("Collecting data", BadgeVariant.Neutral, 0.1f)
        latestScore.prediction == 1   -> Triple("Good", BadgeVariant.Good, 0.15f)
        latestScore.confidence < 0.7f -> Triple("Watch", BadgeVariant.Watch, 0.55f)
        else                          -> Triple("Alert", BadgeVariant.Alert, 0.85f)
    }

    SaathiCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {

            // Header row: avatar + name + check-in status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ElderAvatar(name = uiState.elderName, size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(uiState.elderName, style = MaterialTheme.typography.titleMedium)
                    val (dot, checkText) = if (uiState.todayCheckedIn)
                        Color(0xFF2E7D32) to "Checked in at ${uiState.lastCheckInTime}"
                    else
                        AmberWarning to "Hasn't checked in yet"
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(8.dp).background(dot, RoundedCornerShape(50)))
                        Text(checkText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                SaathiBadge(label = statusLabel, variant = badgeVariant)
            }

            // Score label
            Text("Wellness Score", style = MaterialTheme.typography.labelMedium)

            // 3-segment progress bar
            SaathiProgressBar(position = barPos)

            Text(
                "Based on signals from the past 7 days",
                style = MaterialTheme.typography.labelSmall
            )

            // Trend sparkline (last 7 days) if data available
            if (uiState.recentScores.size >= 3) {
                val modelProducer = remember { CartesianChartModelProducer() }
                LaunchedEffect(uiState.recentScores) {
                    modelProducer.runTransaction {
                        lineSeries {
                            series(uiState.recentScores.takeLast(7).map {
                                if (it.prediction == 1) 1f else 0f
                            })
                        }
                    }
                }
                CartesianChartHost(
                    chart = rememberCartesianChart(
                        rememberLineCartesianLayer(),
                        startAxis = rememberStartAxis(),
                        bottomAxis = rememberBottomAxis()
                    ),
                    modelProducer = modelProducer,
                    modifier = Modifier.fillMaxWidth().height(90.dp)
                )
            }
        }
    }
}

@Composable
private fun SuggestedActionCard(alert: AlertDto, elderName: String) {
    val accentColor = when (alert.tier) {
        1    -> AmberWarning
        2    -> Color(0xFFD46B08)
        else -> RedAlert
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(16.dp))
    ) {
        // Left accent bar
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(accentColor, RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
        )
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Suggested actions for $elderName", style = MaterialTheme.typography.titleMedium)
            alert.suggestedActions.take(2).forEach { action ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("• $action", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// ── Tab 2: Alerts ─────────────────────────────────────────────────────────────

@Composable
private fun AlertsTab(
    alerts: List<AlertDto>,
    elderName: String,
    onClaim: (String, String) -> Unit,
    onResolve: (String, String) -> Unit,
    onViewDetail: (String) -> Unit
) {
    if (alerts.isEmpty()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(BackgroundMint),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    painter = painterResource(R.drawable.ic_wellness_heart),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(80.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "$elderName is doing well",
                    style = MaterialTheme.typography.titleLarge,
                    color = DarkGreen, textAlign = TextAlign.Center
                )
                Text(
                    "No active alerts",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextMuted, textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 20.dp)
    ) {
        item {
            Text("Alerts", style = MaterialTheme.typography.headlineMedium)
        }
        items(alerts) { alert ->
            FamilyAlertCard(
                alert = alert,
                elderName = elderName,
                onClaim = { action -> onClaim(alert.id, action) },
                onViewDetail = { onViewDetail(alert.id) }
            )
        }
    }
}

@Composable
private fun FamilyAlertCard(
    alert: AlertDto,
    elderName: String,
    onClaim: (String) -> Unit,
    onViewDetail: () -> Unit
) {
    val accentColor = when (alert.tier) {
        1    -> AmberWarning
        2    -> Color(0xFFD46B08)
        else -> RedAlert
    }
    val badgeVariant = tierBadgeVariant(alert.tier)
    val timeAgo = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
        .format(java.util.Date(alert.createdAt))

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row {
            // Left accent bar
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(accentColor, RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
            )

            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {

                // Header row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "$elderName · $timeAgo",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    SaathiBadge(
                        label = "Tier ${alert.tier}",
                        variant = badgeVariant
                    )
                }

                // Alert body
                Text(
                    buildAlertBody(alert.tier, elderName, alert.consecutiveAnomalousDays),
                    style = MaterialTheme.typography.bodyLarge
                )

                // Top signal chip
                if (alert.topSignal.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .background(MintGreen, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "📱 ${alert.topSignal.replace("_delta", "").replace("_", " ")} ↓",
                            fontSize = 14.sp, color = DarkGreen, fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Claimed indicator or action buttons
                if (alert.status == "claimed") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null,
                            tint = Color(0xFF2E7D32), modifier = Modifier.size(18.dp))
                        Text("Claimed", color = Color(0xFF2E7D32), style = MaterialTheme.typography.bodyMedium)
                    }
                } else if (alert.status != "resolved") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onClaim(alert.suggestedActions.firstOrNull() ?: "") },
                            shape = RoundedCornerShape(ButtonRadius),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DarkGreen, contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Text("Claim", fontSize = 15.sp)
                        }
                        OutlinedButton(
                            onClick = onViewDetail,
                            shape = RoundedCornerShape(ButtonRadius),
                            border = ButtonDefaults.outlinedButtonBorder,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DarkGreen),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Text("View Detail", fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun buildAlertBody(tier: Int, name: String, days: Int) = when (tier) {
    1    -> "$name seems quieter than usual for $days days. Consider calling today."
    2    -> "$name's mood has been lower for $days days. A visit or outing may help."
    else -> "$name's wellness has been low for $days days. Consider speaking with their doctor."
}

// ── Tab 3: History ────────────────────────────────────────────────────────────

@Composable
private fun HistoryTab(scores: List<WellnessScoreDto>) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 20.dp)
    ) {
        item {
            Text("Wellness History", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Last ${scores.size} days",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
        }

        if (scores.isEmpty()) {
            item {
                SaathiCard(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.padding(24.dp)) {
                        Text(
                            "History appears after 21 days of data collection.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextMuted
                        )
                    }
                }
            }
        } else {
            items(scores.reversed()) { score ->
                val isNormal = score.prediction == 1
                val dotColor = if (isNormal) Color(0xFF2E7D32) else RedAlert
                SaathiCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .background(dotColor, RoundedCornerShape(50))
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(score.date, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        SaathiBadge(
                            label = if (isNormal) "Good" else "Concern",
                            variant = if (isNormal) BadgeVariant.Good else BadgeVariant.Alert
                        )
                    }
                }
            }
        }
    }
}

// ── Tab 4: Settings (minimal) ─────────────────────────────────────────────────

@Composable
private fun SettingsTab(viewModel: FamilyViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(20.dp))
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        SaathiCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Family members", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Add another family member to share alerts and coordinate care.",
                    style = MaterialTheme.typography.bodyLarge, color = TextMuted
                )
                SaathiSecondaryButton(
                    label = "Add family member",
                    onClick = { /* Navigation handled by nav host */ },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        SaathiCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("About SaathiSense", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Version 1.0\nBuilt by Gayathri Sunil Nambiar, RVCE Bengaluru",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────

private fun deltaLabel(delta: Float) = when {
    delta > 0.5f  -> "↑ higher"
    delta < -0.5f -> "↓ lower"
    else           -> "≈ normal"
}

private fun moodLabel(delta: Float) = when {
    delta > 0.5f  -> "Good"
    delta < -0.5f -> "Low"
    else           -> "Okay"
}
