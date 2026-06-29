package com.saathisense.app.sensing

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore("permissions")
private val PERMISSIONS_SETUP_DONE = booleanPreferencesKey("setup_done")

data class PermissionCardData(
    val title: String,
    val collectsWhat: String,
    val doesNotCollect: String,
    val buttonLabel: String,
    var granted: Boolean = false
)

@Composable
fun PermissionSetupScreen(onAllGranted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var usageGranted by remember { mutableStateOf(checkUsageAccess(context)) }
    var callLogGranted by remember { mutableStateOf(false) }
    var notificationGranted by remember { mutableStateOf(false) }

    val callLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> callLogGranted = granted }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationGranted = granted }

    val allGranted = usageGranted && callLogGranted && notificationGranted

    LaunchedEffect(allGranted) {
        if (allGranted) {
            context.dataStore.edit { it[PERMISSIONS_SETUP_DONE] = true }
            onAllGranted()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "Set up passive monitoring",
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "These help SaathiSense understand daily patterns — no personal content is ever read.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
        )
        Spacer(modifier = Modifier.height(24.dp))

        PermissionCard(
            title = "App usage access",
            collectsWhat = "Daily minutes in YouTube, games, WhatsApp",
            doesNotCollect = "What videos watched, message contents",
            isGranted = usageGranted,
            onGrant = {
                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        PermissionCard(
            title = "Call log access",
            collectsWhat = "Number of calls, total duration per day",
            doesNotCollect = "Who was called, conversation content",
            isGranted = callLogGranted,
            onGrant = { callLogLauncher.launch(Manifest.permission.READ_CALL_LOG) }
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionCard(
                title = "Notification permission",
                collectsWhat = "Sends daily check-in reminder at 8:30 AM",
                doesNotCollect = "Any notification content from other apps",
                isGranted = notificationGranted,
                onGrant = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            )
            Spacer(modifier = Modifier.height(12.dp))
        } else {
            LaunchedEffect(Unit) { notificationGranted = true }
        }

        Spacer(modifier = Modifier.weight(1f))

        if (!allGranted) {
            TextButton(onClick = {
                scope.launch {
                    context.dataStore.edit { it[PERMISSIONS_SETUP_DONE] = true }
                    onAllGranted()
                }
            }) {
                Text("Skip — some features will be limited", fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    collectsWhat: String,
    doesNotCollect: String,
    isGranted: Boolean,
    onGrant: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isGranted) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (isGranted) {
                    Icon(
                        Icons.Default.Check, contentDescription = "Granted",
                        tint = Color(0xFF2E7D32), modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("Collects: $collectsWhat", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Does NOT collect: $doesNotCollect",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
            if (!isGranted) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onGrant,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Grant", fontSize = 18.sp)
                }
            }
        }
    }
}

private fun checkUsageAccess(context: Context): Boolean {
    return try {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        val mode = appOps.checkOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        )
        mode == android.app.AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }
}
