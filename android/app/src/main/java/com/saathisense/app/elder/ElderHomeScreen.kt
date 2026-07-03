package com.saathisense.app.elder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.saathisense.app.BuildConfig
import com.saathisense.app.MainViewModel
import com.saathisense.app.R
import com.saathisense.app.core.models.AuthState
import com.saathisense.app.core.theme.*
import com.saathisense.app.core.ui.*
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.util.*

private val EMOJI_ITEMS = listOf(
    "😊" to "Very happy",
    "🙂" to "Happy",
    "😐" to "Okay",
    "😔" to "Sad",
    "😢" to "Very sad"
)

@Composable
fun ElderHomeScreen(
    viewModel: ElderViewModel = hiltViewModel(),
    mainViewModel: MainViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val authState by mainViewModel.authState.collectAsState()
    val debugInfo by viewModel.debugInfo.collectAsState()
    val context = LocalContext.current

    var showDebug by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        scheduleCheckInNotification(context)
    }

    // Reload fresh debug data each time the overlay is opened.
    LaunchedEffect(showDebug) {
        if (showDebug) {
            val role = (authState as? AuthState.Authenticated)?.role ?: "UNKNOWN"
            viewModel.loadDebugInfo(role)
        }
    }

    val hour = LocalTime.now().hour
    val greeting = when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else       -> "Good evening"
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // ── Main screen content ──────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundMint)
        ) {
            if (uiState.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = DarkGreen
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(52.dp))

                    Box(
                        modifier = Modifier
                            .background(Color.White, RoundedCornerShape(50))
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "$greeting, ${uiState.elderName} 🌅",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 24.sp,
                                color = DarkGreen
                            ),
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(36.dp))

                    if (uiState.todayCheckIn == null) {
                        CheckInCard(onMoodSelected = { score -> viewModel.recordCheckIn(score) })
                    } else {
                        AllDoneCard(
                            streakDays = uiState.streakDays,
                            onLongPress = { showDebug = true },
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    if (uiState.familyPhoneNumber.isNotEmpty()) {
                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${uiState.familyPhoneNumber}"))
                                context.startActivity(intent)
                            },
                            shape = RoundedCornerShape(ButtonRadius),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MintGreen,
                                contentColor = DarkGreen
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(MinTouchTarget)
                        ) {
                            Icon(
                                Icons.Default.Phone,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Need help? Call family", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    Spacer(Modifier.height(32.dp))
                }
            }
        }

        // ── Debug overlay — stripped from release builds by R8 ───────
        if (BuildConfig.DEBUG && showDebug) {
            DebugOverlay(
                info = debugInfo,
                onDismiss = { showDebug = false },
            )
        }
    }
}

@Composable
private fun CheckInCard(onMoodSelected: (Int) -> Unit) {
    SaathiCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Text(
                "How are you feeling today?",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 22.sp, textAlign = TextAlign.Center
                ),
                textAlign = TextAlign.Center
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                var selected by remember { mutableIntStateOf(-1) }

                EMOJI_ITEMS.forEachIndexed { index, (emoji, _) ->
                    val score = index + 1
                    val isSelected = selected == score

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .background(
                                    color = if (isSelected) MintGreen else Color.White,
                                    shape = CircleShape
                                )
                                .border(
                                    width = if (isSelected) 3.dp else 1.5.dp,
                                    color = if (isSelected) DarkGreen else SageGreen,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            TextButton(
                                onClick = {
                                    selected = score
                                    onMoodSelected(score)
                                },
                                modifier = Modifier.size(72.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(emoji, fontSize = 34.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AllDoneCard(streakDays: Int, onLongPress: () -> Unit = {}) {
    SaathiCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .padding(32.dp)
                .fillMaxWidth()
                .combinedClickable(
                    onLongClick = onLongPress,
                    onLongClickLabel = "Open debug info",
                    onClick = {},
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_checkin_done),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(80.dp)
            )

            Text(
                "You're all done for today ✓",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 22.sp, color = DarkGreen, textAlign = TextAlign.Center
                ),
                textAlign = TextAlign.Center
            )

            if (streakDays > 1) {
                Box(
                    modifier = Modifier
                        .background(DarkGreen, RoundedCornerShape(50))
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    Text(
                        "🔥 $streakDays days in a row",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// ── Debug overlay ─────────────────────────────────────────────────────────────
// Gated by BuildConfig.DEBUG at the call site; R8 eliminates this in release.

private val DebugBg        = Color(0xFF161B22)
private val DebugScrim     = Color(0xCC000000)
private val DebugLabelColor = Color(0xFF8B949E)
private val DebugValueColor = Color(0xFFCDD9E5)
private val DebugGreen     = Color(0xFF56D364)
private val DebugAmber     = Color(0xFFE3B341)
private val DebugDivider   = Color(0xFF30363D)

@Composable
private fun DebugOverlay(info: DebugInfo?, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DebugScrim),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .padding(20.dp)
                .fillMaxWidth(),
            color = DebugBg,
            shape = RoundedCornerShape(10.dp),
            tonalElevation = 0.dp,
        ) {
            if (info == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = DebugGreen, strokeWidth = 2.dp)
                }
            } else {
                Column(
                    modifier = Modifier
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    // Title
                    Text(
                        text = "[ DEBUG INFO ]",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = DebugGreen,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = DebugDivider)
                    Spacer(Modifier.height(12.dp))

                    // Field 1 — Auth
                    DebugLabel("AUTH")
                    DebugValue(info.authUid ?: "NOT AUTHENTICATED")

                    Spacer(Modifier.height(10.dp))

                    // Field 2 — Role
                    DebugLabel("ROLE")
                    DebugValue(info.role)

                    Spacer(Modifier.height(10.dp))

                    // Field 3 — UsageStats
                    DebugLabel("USAGE STATS")
                    DebugValue(
                        text = if (info.usageStatsGranted) "GRANTED" else "DENIED",
                        color = if (info.usageStatsGranted) DebugGreen else DebugAmber,
                    )

                    Spacer(Modifier.height(10.dp))

                    // Field 4 — CallLog
                    DebugLabel("CALL LOG")
                    DebugValue(
                        text = if (info.callLogGranted) "GRANTED" else "DENIED",
                        color = if (info.callLogGranted) DebugGreen else DebugAmber,
                    )

                    Spacer(Modifier.height(10.dp))

                    // Field 5 — Last DailySignal
                    DebugLabel("LAST DAILY SIGNAL")
                    if (info.lastSignal == null) {
                        DebugValue("none")
                    } else {
                        val s = info.lastSignal
                        DebugValue("  date              ${s.date}")
                        DebugValue("  mood_score         ${s.moodScore}")
                        DebugValue("  entertainment_min  ${s.entertainmentMin}")
                        DebugValue("  call_count         ${s.callCount}")
                        DebugValue("  first_unlock_hour  ${s.firstUnlockHour}")
                        DebugValue(
                            text = "  synced             ${s.synced}",
                            color = if (s.synced) DebugGreen else DebugAmber,
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Field 6 — Last sync timestamp
                    DebugLabel("LAST SYNC")
                    DebugValue(
                        text = info.lastSyncTimestamp
                            ?.let { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(it)) }
                            ?: "NEVER",
                        color = if (info.lastSyncTimestamp != null) DebugValueColor else DebugAmber,
                    )

                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = DebugDivider)
                    Spacer(Modifier.height(12.dp))

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(
                            "[ DISMISS ]",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = DebugGreen,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DebugLabel(text: String) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        color = DebugLabelColor,
        letterSpacing = 0.08.sp,
    )
}

@Composable
private fun DebugValue(text: String, color: Color = DebugValueColor) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        color = color,
        lineHeight = 18.sp,
    )
}

// ── Alarm scheduling (unchanged) ─────────────────────────────────────────────

private fun scheduleCheckInNotification(context: Context) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, CheckInNotificationReceiver::class.java)
    val pendingIntent = PendingIntent.getBroadcast(
        context, 0, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 8)
        set(Calendar.MINUTE, 30)
        set(Calendar.SECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
    } else {
        alarmManager.setInexactRepeating(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, AlarmManager.INTERVAL_DAY, pendingIntent)
    }
}
