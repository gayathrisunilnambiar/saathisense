package com.saathisense.app.elder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.saathisense.app.R
import com.saathisense.app.core.theme.*
import com.saathisense.app.core.ui.*
import java.time.LocalTime
import java.util.Calendar

private val EMOJI_ITEMS = listOf(
    "😊" to "Very happy",
    "🙂" to "Happy",
    "😐" to "Okay",
    "😔" to "Sad",
    "😢" to "Very sad"
)

@Composable
fun ElderHomeScreen(viewModel: ElderViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        scheduleCheckInNotification(context)
    }

    val hour = LocalTime.now().hour
    val greeting = when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else       -> "Good evening"
    }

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
            return@Box
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(52.dp))

            // Greeting pill card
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

            // Main check-in card OR all-done card
            if (uiState.todayCheckIn == null) {
                CheckInCard(onMoodSelected = { score -> viewModel.recordCheckIn(score) })
            } else {
                AllDoneCard(streakDays = uiState.streakDays)
            }

            Spacer(Modifier.weight(1f))

            // Call family button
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

                EMOJI_ITEMS.forEachIndexed { index, (emoji, label) ->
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

@Composable
private fun AllDoneCard(streakDays: Int) {
    SaathiCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(32.dp),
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
                // Streak badge — dark green pill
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
