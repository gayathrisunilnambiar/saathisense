# SaathiSense — Full Implementation Plan

> Passive mental wellness monitoring for elderly Indians with family-coordinated response.
> Android (Kotlin + Jetpack Compose) · FastAPI backend · Firebase · Python ML

---

## Table of Contents

1. [Architecture Overview](#1-architecture-overview)
2. [Repository Setup](#2-repository-setup)
3. [Tech Stack & Model Choices](#3-tech-stack--model-choices)
4. [Dependencies](#4-dependencies)
5. [Phase 1 — Project Scaffold & Auth](#phase-1--project-scaffold--auth)
6. [Phase 2 — Elderly User Interface](#phase-2--elderly-user-interface)
7. [Phase 3 — Passive Sensing Layer](#phase-3--passive-sensing-layer)
8. [Phase 4 — Backend & ML Model](#phase-4--backend--ml-model)
9. [Phase 5 — Family Dashboard](#phase-5--family-dashboard)
10. [Phase 6 — Alert & Coordination System](#phase-6--alert--coordination-system)
11. [Phase 7 — Integration & Pilot Prep](#phase-7--integration--pilot-prep)
12. [Research Instrumentation](#research-instrumentation)
13. [Build Timeline](#build-timeline)

---

## 1. Architecture Overview

```
┌─────────────────────────────────────────────────────────────┐
│                    ONE ANDROID APP (single APK)             │
│                                                             │
│  Role = ELDER                    Role = FAMILY              │
│  ┌─────────────────┐             ┌─────────────────┐        │
│  │  Single screen  │             │  Full dashboard │        │
│  │  emoji check-in │             │  alerts, trends │        │
│  │  (notification) │             │  coordination   │        │
│  └─────────────────┘             └─────────────────┘        │
│                                                             │
│  WorkManager (background, runs regardless of active role)   │
│  ├── UsageStats polling (screen time by app category)       │
│  ├── CallLog reading (call frequency + duration)            │
│  ├── First-unlock proxy (sleep pattern)                     │
│  └── Score computation → FastAPI backend                    │
└─────────────────────────────────────────────────────────────┘
         │                              │
         ▼                              ▼
  FastAPI Backend                  Firebase
  ├── Anomaly model                ├── Auth (role management)
  ├── Baseline learning            ├── Firestore (scores, alerts)
  ├── Conformal calibration        ├── FCM (push notifications)
  └── GDS ground truth store       └── Real-time family alerts

WhatsApp (WATI API)
└── Weekly GDS-3 questions → elderly user → response stored
```

### Role Flow

```
App launch
  → Firebase Auth check
      → Not authenticated → Onboarding (family registers)
      → role = FAMILY     → FamilyHomeScreen
      → role = ELDER      → ElderHomeScreen
                             (role is IMMUTABLE after setup)

WorkManager jobs run in background regardless of foreground screen
```

---

## 2. Repository Setup

### Monorepo Structure

```
saathisense/
├── android/                  # Android app (Kotlin + Compose)
│   ├── app/
│   │   ├── src/main/
│   │   │   ├── java/com/saathisense/
│   │   │   │   ├── auth/
│   │   │   │   ├── elder/
│   │   │   │   ├── family/
│   │   │   │   ├── sensing/
│   │   │   │   ├── data/
│   │   │   │   └── core/
│   │   │   └── res/
│   │   ├── google-services.json   # gitignored
│   │   └── build.gradle.kts
│   └── build.gradle.kts
├── backend/                  # FastAPI + ML
│   ├── app/
│   │   ├── api/
│   │   ├── models/
│   │   ├── sensing/
│   │   └── main.py
│   ├── ml/
│   │   ├── baseline.py
│   │   ├── anomaly.py
│   │   └── conformal.py
│   ├── requirements.txt
│   └── Dockerfile
├── research/                 # Pilot data collection & analysis
│   ├── gds_collection.py
│   ├── analysis.ipynb
│   └── README.md
├── .env.example
├── .gitignore
└── README.md
```

### .gitignore essentials

```gitignore
# Secrets
google-services.json
*.keystore
.env
backend/.env

# Android
.gradle/
build/
*.apk
*.aab

# Python
__pycache__/
*.pyc
venv/
.env

# Research data (never commit pilot user data)
research/data/
research/*.csv
```

---

## 3. Tech Stack & Model Choices

### Android

| Layer | Choice | Reason |
|---|---|---|
| Language | Kotlin | Standard for modern Android |
| UI | Jetpack Compose | Declarative, easier to maintain two role UIs |
| Auth | Firebase Auth | Email/password, role stored in Firestore |
| Background jobs | WorkManager | Persists across reboots, battery-safe |
| Passive sensing | Android UsageStatsManager + CallLog API | Only available on Android — core reason for platform choice |
| Notifications | Firebase Cloud Messaging (FCM) | Push alerts to family |
| WhatsApp messages | WATI API (whatsapp-based) | Weekly GDS-3 delivery without app interaction |
| DI | Hilt | Standard Android dependency injection |
| Local storage | Room | For on-device signal buffering before upload |
| Networking | Retrofit + OkHttp | Backend API calls |
| Async | Kotlin Coroutines + Flow | Standard Kotlin async pattern |

### Backend

| Layer | Choice | Reason |
|---|---|---|
| Framework | FastAPI (Python) | You've used this in CIDAS — reuse familiarity |
| Database | Firebase Firestore | Consistent with Android client |
| ML model | Isolation Forest (sklearn) | Personalised anomaly detection — works on small per-user datasets without retraining from scratch |
| Baseline model | Rolling window statistics (pandas) | 21-day rolling mean + std per signal, per user |
| Conformal prediction | MAPIE (Python library) | Wraps any sklearn model, provides coverage guarantees — same pattern as NS-MCP |
| Alert calibration | Conformal prediction intervals | Alert fires only when MAPIE confidence ≥ threshold |
| Deployment | Docker + Cloud Run (GCP free tier) | Simple, free for pilot scale |

### ML Model Detail

**Why Isolation Forest over LSTM:**
- You have ~10–15 pilot users. LSTM needs substantial data per user to learn a personal sequence model. Isolation Forest detects anomalies from a 21-day baseline with as few as 50–100 data points per user.
- It's inherently personalised — fit one model per user on their own baseline window.
- Explainable: feature importance tells you which signal (screen time vs call frequency vs mood) drove each anomaly flag.
- Upgrade path: swap to LSTM after 3+ months of pilot data.

**Signal vector per day (per user):**
```python
{
  "mood_score": 1-5,          # daily emoji check-in
  "gds3_score": 0-3,          # weekly (interpolated daily)
  "screen_entertainment_min": float,   # YouTube + Hotstar + games
  "screen_social_min": float,          # WhatsApp + calls app
  "call_count": int,
  "call_duration_min": float,
  "first_unlock_hour": float,          # sleep proxy
  "total_screen_min": float
}
```

**Conformal prediction wrapper:**
```python
from mapie.regression import MapieRegressor
# Wraps Isolation Forest anomaly score
# Produces prediction intervals
# Alert fires when lower bound of interval < threshold
```

---

## 4. Dependencies

### Android `build.gradle.kts` (app level)

```kotlin
dependencies {
    // Compose BOM
    implementation(platform("androidx.compose:compose-bom:2024.05.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.0")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Firebase
    implementation(platform("com.google.firebase:firebase-bom:33.1.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-messaging-ktx")

    // WorkManager
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // Hilt DI
    implementation("com.google.dagger:hilt-android:2.51")
    kapt("com.google.dagger:hilt-compiler:2.51")
    implementation("androidx.hilt:hilt-work:1.2.0")
    kapt("androidx.hilt:hilt-compiler:1.2.0")

    // Room (local DB for signal buffering)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")

    // Retrofit + OkHttp
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // DataStore (preferences)
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Charts (for family dashboard trend graph)
    implementation("com.patrykandpatrick.vico:compose-m3:1.15.0")

    // Coil (image loading for family dashboard)
    implementation("io.coil-kt:coil-compose:2.6.0")
}
```

### `AndroidManifest.xml` permissions

```xml
<!-- Passive sensing — must be explicitly granted by user -->
<uses-permission android:name="android.permission.PACKAGE_USAGE_STATS"
    tools:ignore="ProtectedPermissions" />
<uses-permission android:name="android.permission.READ_CALL_LOG" />

<!-- Notifications -->
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />

<!-- Network -->
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
```

### Backend `requirements.txt`

```
fastapi==0.111.0
uvicorn[standard]==0.30.1
firebase-admin==6.5.0
scikit-learn==1.5.0
mapie==0.8.3
pandas==2.2.2
numpy==1.26.4
python-dotenv==1.0.1
httpx==0.27.0
pydantic==2.7.3
apscheduler==3.10.4
```

---

## Phase 1 — Project Scaffold & Auth

### Claude Code Prompt 1.1 — Android project scaffold

```
Create an Android project for an app called SaathiSense with the following setup:

Package name: com.saathisense.app
Min SDK: 26 (Android 8.0 — required for UsageStatsManager reliability)
Target SDK: 34
Language: Kotlin
UI: Jetpack Compose with Material3

Add ALL dependencies listed in the implementation plan exactly as specified.

Create the following package structure under com.saathisense.app:
- auth/ (login, onboarding)
- elder/ (elder home screen, check-in)
- family/ (family dashboard, alerts, coordination)
- sensing/ (WorkManager jobs, UsageStats, CallLog readers)
- data/ (Room database, Firestore repository, Retrofit API)
- core/ (navigation, theme, constants, models)

Create a MainActivity.kt that:
1. Sets up Hilt
2. Checks Firebase Auth state on launch
3. Routes to one of three destinations based on auth state:
   - Not authenticated → OnboardingScreen
   - Authenticated + role == "ELDER" → ElderHomeScreen
   - Authenticated + role == "FAMILY" → FamilyHomeScreen
4. Role is read from Firestore document: users/{uid}/role (String field)
5. Role is fetched once at launch and cached in a ViewModel — never re-fetched mid-session
6. Role is IMMUTABLE: once set during onboarding it cannot be changed from within the app

Create a MainViewModel.kt that:
1. Exposes a StateFlow<AuthState> where AuthState is a sealed class:
   sealed class AuthState {
     object Loading : AuthState()
     object Unauthenticated : AuthState()
     data class Authenticated(val uid: String, val role: String) : AuthState()
   }
2. Listens to Firebase Auth state changes
3. On authentication, fetches role from Firestore and emits Authenticated state

Create SaathiSenseTheme with:
- Large typography scale (elderly users need bigger text)
- High contrast colour scheme: deep navy primary, warm white background
- Minimum touch target size: 56dp (WCAG accessibility)

Add google-services.json placeholder note in README.
```

### Claude Code Prompt 1.2 — Onboarding & role assignment

```
Build the onboarding flow for SaathiSense. This is used by the FAMILY MEMBER who sets up the app.

OnboardingScreen.kt — a pager with 3 steps:

STEP 1: Family member account creation
- Email + password fields (large text, 18sp minimum)
- "Create account" button
- Firebase Auth createUserWithEmailAndPassword
- On success → Step 2

STEP 2: Register the elderly person
- Fields: elderly person's name (String), age (Int), languages spoken
  (multi-select chips: Kannada, Tamil, Hindi, Telugu, English),
  neighbourhood (String, free text), interests (multi-select chips:
  Chess, Morning walks, Bhajans, Gardening, Cooking, Reading, TV/Movies, Other)
- Mobility level (single select: Mobile, Needs support, Limited mobility)
- Preferred wake time (TimePicker, default 7:00am)
- "Continue" button

STEP 3: Set up elder device
- Instructions screen explaining:
  "Install SaathiSense on [elderly person's name]'s phone.
   When they open it, enter this code: [6-digit code]"
- Generate a 6-digit join code stored in Firestore:
  family_links/{code} → { familyUid, elderName, elderProfile, createdAt, used: false }
- Show a large QR code (use ZXing Android library) encoding the join code
- "Done — I'll set up their phone now" button → completes onboarding for family member

On the ELDER's phone:
- ElderJoinScreen.kt: single text field for the 6-digit code + "Join" button
- On submit: look up family_links/{code} in Firestore
  - If found and not used: create elder account (anonymous Firebase Auth),
    write to Firestore:
      users/{elderUid}: { role: "ELDER", familyUid, name, profile, joinedAt }
      users/{familyUid}: { elderUid } (update family doc)
    Mark family_links/{code} as used: true
  - Role is set to "ELDER" permanently — no mechanism to change it
- On success → ElderHomeScreen

Store the entire elderProfile in Firestore under users/{elderUid}/profile for use
by the suggestion engine later.
```

---

## Phase 2 — Elderly User Interface

### Claude Code Prompt 2.1 — Elder home screen

```
Build ElderHomeScreen.kt for SaathiSense.

This is the ONLY screen the elderly person ever sees. It must be extremely simple.

Layout (full screen, vertical centre):
1. A warm greeting at the top: "Good morning, [Name]" in 28sp
2. Today's check-in card (if not yet done today):
   - Text: "How are you feeling today?" in 22sp
   - 5 emoji buttons in a horizontal row, large (72dp each):
     😊  🙂  😐  😔  😢
     (1)  (2)  (3)  (4)  (5)
   - On tap: save response + show "Thank you, [Name]" confirmation
   - Card disappears after response recorded for today
3. If already responded today:
   - Show a simple "You're all done for today ✓" message in 22sp
   - Show a small streak counter: "You've checked in X days in a row"
4. Bottom: a subtle "Need help? Call family" button that triggers a phone call
   to the registered family member's number

Notification setup:
- Schedule a daily notification at 8:30am using AlarmManager (exact alarm)
- Notification text: "Good morning! How are you feeling today? 😊🙂😐😔😢"
- Add 5 notification action buttons (one per emoji) using NotificationCompat.Action
- Tapping any action button records the check-in WITHOUT opening the app
- This is critical: elderly person should never need to open the app for daily check-in

Check-in data model (Room entity):
data class CheckIn(
  val date: String,        // "YYYY-MM-DD"
  val moodScore: Int,      // 1-5
  val recordedAt: Long,    // timestamp
  val synced: Boolean      // false until uploaded to backend
)

Store check-ins locally in Room first, sync to Firestore in background.
Mark as synced=true after successful upload.

Design requirements:
- Background: warm off-white (#FFF8F0)
- All text: minimum 18sp
- Touch targets: minimum 56dp
- No navigation bar, no hamburger menu, no settings icon visible to elder
- Single-purpose screen — nothing else is accessible from here
```

### Claude Code Prompt 2.2 — Weekly GDS-3 via WhatsApp

```
Build the weekly GDS-3 question delivery system.

This runs as a WorkManager PeriodicWorkRequest scheduled for Sunday at 7pm.

GdsDeliveryWorker.kt:
1. Fetch the elder's phone number from Firestore (users/{elderUid}/profile/phone)
2. Call WATI API to send a WhatsApp template message with the 3 GDS questions:

   Q1: "Are you basically satisfied with your life?"
   Q2: "Do you feel that your life is empty?"
   Q3: "Do you feel happy most of the time?"

   Each sent as a separate message, 30 seconds apart.
   Reply options: "Yes" or "No" (WATI quick reply buttons)

3. WATI webhook endpoint (backend, FastAPI):
   POST /webhook/wati
   - Receives reply
   - Maps to score: Q1 No=1, Q2 Yes=1, Q3 No=1 (GDS scoring convention)
   - Stores in Firestore: elders/{elderUid}/gds_responses/{date}
   - Total score 0-3 (higher = more depressive indicators)

WATI setup:
- Use WATI sandbox for development (free tier)
- Store WATI API token in .env / Android BuildConfig
- Template message name: "saathisense_gds_weekly"

Fallback: if elder has no WhatsApp, deliver the 3 questions as
in-app cards on Monday morning in ElderHomeScreen (after the mood check-in card).
Show one question at a time with large Yes/No buttons.

WorkManager constraints:
- Requires network
- Battery not low
- Schedule: WEEKLY, on Sunday, starting at 19:00 local time
```

---

## Phase 3 — Passive Sensing Layer

### Claude Code Prompt 3.1 — Permission request flow

```
Build the permission request flow for passive sensing in SaathiSense.

This is shown to the FAMILY MEMBER during onboarding setup of the elder's phone.

PermissionSetupScreen.kt:
Show 3 permission cards, each with:
- Plain language explanation (no technical jargon)
- What it collects (exactly)
- What it does NOT collect (privacy reassurance)
- A "Grant" button

Card 1 — App usage access:
  "See which apps are used and for how long"
  Collects: Daily minutes in YouTube, games, WhatsApp
  Does NOT collect: what videos watched, messages content
  → Opens Settings.ACTION_USAGE_ACCESS_SETTINGS (system settings page)

Card 2 — Call log access:
  "See how many calls are made each day"
  Collects: Number of calls, total duration per day
  Does NOT collect: who was called, conversation content
  → Runtime permission: READ_CALL_LOG

Card 3 — Notification permission (Android 13+):
  "Send daily check-in reminder"
  → Runtime permission: POST_NOTIFICATIONS

After all 3 granted → show confirmation screen and proceed.
If any permission denied → explain it is optional but will reduce accuracy.
Store granted permissions in DataStore so this screen is never shown again.

Important: PACKAGE_USAGE_STATS cannot be requested programmatically.
It requires the user to manually enable it in Settings.
Show clear visual instructions with a screenshot guide for this step.
```

### Claude Code Prompt 3.2 — Sensing workers

```
Build the passive sensing WorkManager jobs for SaathiSense.

Create SensingWorker.kt as a CoroutineWorker that runs DAILY at 11pm.
It collects signals for the past 24 hours and stores them in Room.

SIGNAL 1 — Screen time by category (UsageStatsManager):
fun collectScreenTime(context: Context): ScreenTimeSignals {
  val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE)
      as UsageStatsManager
  val endTime = System.currentTimeMillis()
  val startTime = endTime - 24 * 60 * 60 * 1000

  val stats = usageStatsManager.queryUsageStats(
      UsageStatsManager.INTERVAL_DAILY, startTime, endTime)

  // Categorise by package name:
  val entertainmentPackages = setOf(
      "com.google.android.youtube", "com.hotstar.android",
      "com.amazon.avod.thirdpartyclient", "com.netflix.mediaclient",
      "in.startv.hotstar"
  )
  val socialPackages = setOf(
      "com.whatsapp", "com.facebook.katana", "com.google.android.talk"
  )
  val gamePackages = setOf(
      // detect by category: AppMetadataManager or hardcode common ones
      "com.supercell.clashofclans", "com.king.candycrushsaga"
      // add more from common elderly game apps
  )

  return ScreenTimeSignals(
      entertainmentMinutes = stats.filter { it.packageName in entertainmentPackages }
          .sumOf { it.totalTimeInForeground } / 60000f,
      socialMinutes = stats.filter { it.packageName in socialPackages }
          .sumOf { it.totalTimeInForeground } / 60000f,
      totalMinutes = stats.sumOf { it.totalTimeInForeground } / 60000f
  )
}

SIGNAL 2 — Call frequency (CallLog):
fun collectCallLog(context: Context): CallSignals {
  val cursor = context.contentResolver.query(
      CallLog.Calls.CONTENT_URI,
      arrayOf(CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE),
      "${CallLog.Calls.DATE} > ?",
      arrayOf((System.currentTimeMillis() - 86400000).toString()),
      null
  )
  // Count incoming + outgoing calls, sum duration
  // Return: callCount (Int), totalDurationMinutes (Float)
}

SIGNAL 3 — First unlock time (sleep proxy):
fun collectFirstUnlock(context: Context): Float {
  val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE)
      as UsageStatsManager
  val events = usageStatsManager.queryEvents(
      getMidnightTimestamp(), System.currentTimeMillis()
  )
  // Find first SCREEN_NON_INTERACTIVE → SCREEN_INTERACTIVE transition
  // Return hour of first unlock as Float (e.g., 6.5 = 6:30am)
  // Return -1.0 if permission not available
}

Room entity for daily signals:
@Entity(tableName = "daily_signals")
data class DailySignal(
  @PrimaryKey val date: String,     // "YYYY-MM-DD"
  val elderUid: String,
  val moodScore: Float,             // from check-in (1-5), -1 if missing
  val gds3Score: Float,             // weekly (0-3), interpolated, -1 if missing
  val entertainmentMin: Float,
  val socialMin: Float,
  val totalScreenMin: Float,
  val callCount: Int,
  val callDurationMin: Float,
  val firstUnlockHour: Float,       // -1 if unavailable
  val synced: Boolean
)

After collecting all signals, merge with today's check-in from CheckIn table
and write to DailySignal. Then call SyncWorker to upload unsynced records.

SyncWorker.kt (separate, runs after SensingWorker completes):
- Reads all DailySignal records where synced = false
- Posts to backend: POST /api/signals/batch
- On 200 response: marks records as synced = true
- Uses exponential backoff on failure (built into WorkManager)
```

---

## Phase 4 — Backend & ML Model

### Claude Code Prompt 4.1 — FastAPI backend scaffold

```
Build the FastAPI backend for SaathiSense.

Project structure:
backend/
├── app/
│   ├── main.py
│   ├── api/
│   │   ├── signals.py       # receive daily signals from Android
│   │   ├── scores.py        # return wellness scores to family dashboard
│   │   ├── alerts.py        # trigger and manage family alerts
│   │   └── webhook.py       # WATI WhatsApp webhook
│   ├── models/
│   │   ├── signal.py        # Pydantic models
│   │   ├── score.py
│   │   └── alert.py
│   └── core/
│       ├── firebase.py      # firebase-admin SDK setup
│       └── config.py        # env vars
├── ml/
│   ├── baseline.py          # rolling baseline per user
│   ├── anomaly.py           # Isolation Forest per user
│   └── conformal.py         # MAPIE wrapper
└── main.py

main.py:
- FastAPI app with CORS
- Include all routers
- Startup event: initialise firebase-admin with service account
- Health check endpoint: GET /health

POST /api/signals/batch
- Accepts list of DailySignal objects
- Verifies Firebase ID token in Authorization header
- Stores signals in Firestore: elders/{elderUid}/signals/{date}
- Triggers ML pipeline for this elder if >= 21 days of data exist
- Returns 200

GET /api/scores/{elderUid}
- Returns last 30 days of wellness scores
- Used by family dashboard

POST /webhook/wati
- Receives WhatsApp reply
- Parses GDS-3 response
- Stores in Firestore

Firebase auth middleware:
def verify_firebase_token(authorization: str = Header(...)):
    token = authorization.replace("Bearer ", "")
    decoded = firebase_admin.auth.verify_id_token(token)
    return decoded["uid"]
```

### Claude Code Prompt 4.2 — ML pipeline

```
Build the ML pipeline for SaathiSense wellness scoring.

File: backend/ml/baseline.py
Build a per-user baseline model using 21-day rolling statistics.

class UserBaseline:
    def __init__(self, elder_uid: str):
        self.elder_uid = elder_uid
        self.signals = []  # list of DailySignal dicts

    def load_from_firestore(self, db):
        # Fetch last 60 days of signals for this user
        # Sort by date ascending

    def compute_baseline(self) -> dict:
        # Use the first 21 days as baseline window
        # For each signal feature, compute: mean, std
        # Return: { "entertainment_mean": float, "entertainment_std": float, ... }

    def compute_delta(self, today_signal: dict, baseline: dict) -> dict:
        # For each feature: delta = (today - mean) / (std + epsilon)
        # Z-score normalisation relative to personal baseline
        # Return normalised delta vector


File: backend/ml/anomaly.py
Isolation Forest per user — trained on their own baseline data.

class WellnessAnomalyDetector:
    def __init__(self):
        self.models = {}  # elder_uid -> fitted IsolationForest

    def fit(self, elder_uid: str, signal_matrix: np.ndarray):
        # signal_matrix: shape (n_days, n_features)
        # n_features = 7: mood, gds3, entertainment_delta, social_delta,
        #               total_screen_delta, call_count_delta, first_unlock_delta
        model = IsolationForest(
            n_estimators=100,
            contamination=0.1,      # expect ~10% anomalous days
            random_state=42
        )
        model.fit(signal_matrix)
        self.models[elder_uid] = model

    def score(self, elder_uid: str, today_vector: np.ndarray) -> float:
        # Returns anomaly score: lower = more anomalous
        # IsolationForest.decision_function returns negative scores for anomalies
        model = self.models[elder_uid]
        return float(model.decision_function([today_vector])[0])

    def predict(self, elder_uid: str, today_vector: np.ndarray) -> int:
        # Returns -1 (anomaly) or 1 (normal)
        return int(self.models[elder_uid].predict([today_vector])[0])


File: backend/ml/conformal.py
MAPIE wrapper for calibrated alert confidence.

from mapie.anomaly_detection import AnomalyDetector as MapieAnomalyDetector

class CalibratedWellnessDetector:
    def __init__(self, base_detector: IsolationForest):
        self.mapie = MapieAnomalyDetector(
            estimator=base_detector,
            method="permutation"
        )

    def fit_calibrate(self, signal_matrix: np.ndarray):
        # Uses last 7 days as calibration set
        # Remaining as training
        train = signal_matrix[:-7]
        calib = signal_matrix[-7:]
        self.mapie.fit(train)
        self.mapie.conformalize(calib)

    def predict_with_confidence(self, today_vector: np.ndarray,
                                 alpha: float = 0.1) -> tuple[int, float]:
        # Returns (prediction, p_value)
        # Alert fires only when p_value < 0.1 (90% confidence)
        prediction, p_values = self.mapie.predict(
            [today_vector], alpha=alpha
        )
        return int(prediction[0]), float(p_values[0])


Wellness scoring pipeline (called after each signal upload):

def run_wellness_pipeline(elder_uid: str, db) -> WellnessScore:
    baseline_model = UserBaseline(elder_uid)
    baseline_model.load_from_firestore(db)

    if len(baseline_model.signals) < 21:
        return WellnessScore(status="insufficient_data", days_remaining=21-len(...))

    baseline = baseline_model.compute_baseline()
    today_signal = baseline_model.signals[-1]
    delta_vector = baseline_model.compute_delta(today_signal, baseline)

    signal_matrix = build_signal_matrix(baseline_model.signals)

    detector = CalibratedWellnessDetector(
        IsolationForest(n_estimators=100, contamination=0.1, random_state=42)
    )
    detector.fit_calibrate(signal_matrix)

    prediction, confidence = detector.predict_with_confidence(
        np.array(list(delta_vector.values()))
    )

    score = WellnessScore(
        elder_uid=elder_uid,
        date=today_signal["date"],
        prediction=prediction,     # -1 anomaly, 1 normal
        confidence=confidence,
        delta_vector=delta_vector,
        top_signal=max(delta_vector, key=lambda k: abs(delta_vector[k]))
    )

    # Save score to Firestore
    db.collection("elders").document(elder_uid) \
      .collection("wellness_scores").document(score.date).set(score.dict())

    # Trigger alert logic
    check_and_trigger_alert(elder_uid, score, db)

    return score
```

### Claude Code Prompt 4.3 — Alert engine

```
Build the tiered alert engine for SaathiSense.

File: backend/app/api/alerts.py

Alert tiers based on consecutive anomalous days:

TIER_1 = 3   # 3-5 consecutive anomalous days → gentle nudge
TIER_2 = 7   # 6-10 consecutive anomalous days → active attention
TIER_3 = 14  # 11+ consecutive anomalous days → consider professional support

def check_and_trigger_alert(elder_uid: str, today_score: WellnessScore, db):
    # Fetch last 14 wellness scores from Firestore
    recent_scores = fetch_recent_scores(elder_uid, db, n=14)
    consecutive_anomalies = count_consecutive_anomalies(recent_scores)

    # Only alert if MAPIE confidence >= 90% (p_value < 0.1)
    if today_score.confidence >= 0.9 and today_score.prediction == -1:

        tier = determine_tier(consecutive_anomalies)
        if tier is None:
            return  # not enough consecutive anomalies

        # Avoid alert fatigue: don't re-alert same tier within 3 days
        last_alert = fetch_last_alert(elder_uid, db)
        if last_alert and last_alert.tier == tier and days_since(last_alert) < 3:
            return

        alert = Alert(
            elder_uid=elder_uid,
            tier=tier,
            consecutive_anomalous_days=consecutive_anomalies,
            top_signal=today_score.top_signal,
            suggested_actions=generate_suggestions(tier, today_score, db),
            created_at=datetime.utcnow(),
            status="unread"
        )

        # Save alert to Firestore
        db.collection("alerts").add(alert.dict())

        # Send FCM push notification to ALL family members
        family_uid = fetch_family_uid(elder_uid, db)
        family_tokens = fetch_fcm_tokens(family_uid, db)

        send_fcm_alert(family_tokens, alert)

def generate_suggestions(tier: int, score: WellnessScore, db) -> list[str]:
    elder_profile = fetch_elder_profile(score.elder_uid, db)
    interests = elder_profile.get("interests", [])

    base_suggestions = {
        1: ["Give {name} a call today", "Send a voice note"],
        2: ["Plan a visit this weekend",
            "Arrange an outing — {name} enjoys {interest}",
            "Call {name}'s friend {friend_name} to check in"],
        3: ["Visit in person this week",
            "Mention this to {name}'s doctor at the next appointment",
            "Consider a full GDS-15 screen (link provided)"]
    }

    # Personalise with elder's interests and known contacts
    suggestions = base_suggestions[tier]
    if interests:
        suggestions = [s.replace("{interest}", interests[0]) for s in suggestions]

    return suggestions
```

---

## Phase 5 — Family Dashboard

### Claude Code Prompt 5.1 — Family home screen

```
Build FamilyHomeScreen.kt for SaathiSense.

This is the family member's main view. It has 3 tabs:

TAB 1 — Overview (default):
- Elder's name + profile photo (or initial avatar) at top
- "Wellness this week" card:
  - 7-day trend chart using Vico library (line chart)
  - X-axis: days of week, Y-axis: normalised wellness score (0-1)
  - Colour: green (normal) → amber (mild concern) → red (anomaly)
- "Today's signals" breakdown card:
  - 4 mini-cards: Mood, Screen time, Calls, Wake time
  - Each shows today's value vs personal average
  - Green/amber/red dot indicator
- Last check-in time: "Appa checked in today at 8:47am ✓"
- If no check-in today: "Appa hasn't checked in yet today"

TAB 2 — Alerts:
- List of all alerts, newest first
- Each alert card shows:
  - Tier badge (1/2/3) with colour
  - "Appa's mood has been lower for X days"
  - Top contributing signal: "Main signal: reduced screen time"
  - Suggested actions as tappable chips
  - "Claim this action" button → shows who among family members is handling it
  - Status: Unread / Claimed / Resolved
- Mark as resolved when action is logged

TAB 3 — History:
- Calendar view (Material3 DatePicker in display mode)
- Tapping a date shows: mood score, GDS-3 score, passive signal summary
- 30-day and 90-day view toggle
- Export button: generates PDF summary for doctor (basic, just data table)

All data fetched from Firestore with real-time listeners (snapshotListeners).
Use StateFlow + collectAsState in Compose.
```

### Claude Code Prompt 5.2 — Coordination layer

```
Build the family coordination feature in SaathiSense.

When a Tier 2 or Tier 3 alert fires, it goes to ALL family members simultaneously.

CoordinationScreen.kt (accessible from alert detail):

Shows the alert with:
- Which family members have seen it (read receipts from Firestore)
- Action claim UI:
  - List of suggested actions (from backend)
  - Each action has a "I'll do this" button
  - Once claimed, shows claimant's name and timestamp
  - Other family members see: "Priya will visit this Saturday"
- Outcome logging (shown 48 hours after claim):
  - Simple question: "How did it go?"
  - Three options: "Much better 😊" / "About the same 😐" / "Still concerned 😔"
  - Outcome stored in Firestore and fed back to ML model as label

Caregiver load tracker (visible in Settings screen):
- Last 30 days: who responded to how many alerts
- Simple bar chart: Priya ████████ 8, Suresh ██ 2, Meera █ 1
- If one person > 70% of responses: show message:
  "Priya has been handling most check-ins. Consider sharing the load."
- This is informational only — never accusatory

Add family member flow:
- Settings → Add family member → generates new join code
- New member enters code → assigned role FAMILY
- Gets added to users/{familyUid}/familyMembers array
- Immediately starts receiving FCM alerts
```

---

## Phase 6 — Alert & Coordination System

### Claude Code Prompt 6.1 — FCM push notifications

```
Implement FCM push notifications for SaathiSense family alerts.

Android side — FCMService.kt (extends FirebaseMessagingService):

1. onNewToken: save FCM token to Firestore
   users/{uid}/fcmTokens/{tokenId} = { token, updatedAt }

2. onMessageReceived: handle incoming alert
   - Parse alert tier from data payload
   - Show high-priority notification with:
     - Title: "SaathiSense — [Elder name]" (Tier 1: 🟡, Tier 2: 🟠, Tier 3: 🔴)
     - Body: alert message from payload
     - Large icon: elder's avatar
     - Actions: "View" (opens CoordinationScreen) + "Claim" (quick claim from notification)
   - For Tier 3: set notification importance to IMPORTANCE_HIGH, use full-screen intent

Backend — send_fcm_alert() in alerts.py:
def send_fcm_alert(tokens: list[str], alert: Alert):
    for token in tokens:
        message = messaging.Message(
            data={
                "alertId": alert.id,
                "tier": str(alert.tier),
                "elderUid": alert.elder_uid,
                "message": alert.get_notification_body(),
                "topSignal": alert.top_signal
            },
            android=messaging.AndroidConfig(
                priority="high",
                notification=messaging.AndroidNotification(
                    title=alert.get_notification_title(),
                    body=alert.get_notification_body(),
                    color="#D4380D" if alert.tier == 3 else "#D46B08"
                )
            ),
            token=token
        )
        try:
            messaging.send(message)
        except messaging.UnregisteredError:
            # Remove stale token from Firestore
            remove_stale_token(token)

Alert message templates by tier:
TIER_1: "{name} seems a bit quieter than usual this week. Consider calling today."
TIER_2: "{name}'s mood has been lower for {n} days. A visit or outing may help."
TIER_3: "{name}'s wellness has been low for {n} days. Consider raising this with their doctor."
```

---

## Phase 7 — Integration & Pilot Prep

### Claude Code Prompt 7.1 — End-to-end integration test

```
Write integration tests for SaathiSense covering the full signal pipeline.

Create: android/app/src/test/java/com/saathisense/SensingPipelineTest.kt

Test 1 — Sensing worker produces correct signal structure:
- Mock UsageStatsManager with fake data: 90 min YouTube, 30 min WhatsApp
- Mock CallLog: 3 calls, 25 min total
- Run SensingWorker collect functions
- Assert DailySignal has correct field values
- Assert Room insert succeeds

Test 2 — Check-in notification action records mood:
- Simulate notification action tap for emoji 2 (slightly happy)
- Assert CheckIn record inserted with moodScore=2
- Assert confirmation notification shown

Test 3 — Role routing:
- Mock Firebase Auth returning uid="test123", role="ELDER"
- Assert MainActivity routes to ElderHomeScreen composable
- Mock role="FAMILY" → assert routes to FamilyHomeScreen

Create: backend/tests/test_wellness_pipeline.py

Test 4 — Baseline computation:
- Generate 30 days of synthetic signal data for one user
- Assert baseline mean and std computed correctly for each feature

Test 5 — Anomaly detection fires on multi-signal dip:
- Train model on 21 days of "normal" data
- Submit a day with: mood=1, entertainment=10min (vs 90min baseline), calls=0
- Assert prediction == -1 (anomaly)
- Assert confidence >= 0.8

Test 6 — Conformal prediction holds coverage:
- Train + calibrate on synthetic data
- On held-out normal days: assert false positive rate < 0.15
- On held-out anomalous days: assert detection rate > 0.7

Test 7 — Alert tier logic:
- 3 consecutive anomalous days → Tier 1 alert generated
- 7 consecutive → Tier 2
- 14 consecutive → Tier 3
- 2 days gap → counter resets

Test 8 — Alert fatigue prevention:
- Tier 2 alert fired yesterday
- Another anomalous day today (same tier)
- Assert NO new alert generated (within 3-day window)
```

### Claude Code Prompt 7.2 — Pilot setup utilities

```
Build pilot setup utilities for SaathiSense research.

File: research/pilot_setup.py

1. Participant enrollment script:
   - Takes: participant_id, elder_name, age, family_contact
   - Creates Firebase user accounts (using Admin SDK)
   - Generates join code
   - Writes baseline metadata to Firestore
   - Outputs enrollment confirmation CSV

2. GDS-15 collection script (for ground truth):
   Called at weeks 0, 4, 8 of pilot
   - Sends 15 GDS questions via WATI to family member's WhatsApp
   - Family member reads questions to elder and replies on their behalf
   - Stores scored responses in Firestore: research/{participantId}/gds15/{week}

3. Data export script (for analysis):
   - Reads all signals + wellness scores + GDS ground truth for all participants
   - Exports to CSV with anonymised IDs
   - Columns: date, participant_id, mood_score, gds3_score,
     entertainment_min, social_min, call_count, first_unlock_hour,
     wellness_score, anomaly_flag, gds15_score_week

File: research/analysis.ipynb

Sections:
1. Data loading and cleaning
2. Descriptive statistics per participant
3. Correlation matrix: passive signals vs GDS-15 score
4. ROC curve: model anomaly flag vs GDS-15 deterioration as ground truth
5. Feature importance: which signal most predictive?
6. Intervention effectiveness: mood scores before vs after family action logged
7. Caregiver load distribution analysis

Key finding to report:
- Sensitivity and specificity of passive model vs monthly GDS-15
- Which signals have highest feature importance for Indian elderly
- Whether family-coordinated interventions correlate with mood recovery

File: research/README.md
Full IRB-lite ethics protocol for student pilot:
- Consent form template (English + Kannada)
- Data handling policy (what is stored, where, how long)
- Participant withdrawal process
- Data anonymisation steps before analysis
```

---

## Research Instrumentation

### Ground Truth Collection Protocol

| Week | Action | Tool |
|---|---|---|
| Week 0 | Baseline GDS-15 + PHQ-4 | WATI WhatsApp |
| Week 2 | Mid-point mood check (3 questions) | WhatsApp |
| Week 4 | GDS-15 repeat | WATI WhatsApp |
| Week 6 | PHQ-4 repeat | WhatsApp |
| Week 8 | Final GDS-15 + exit interview | In person or video call |

### Key Research Variables

```
Primary outcome:
  Sensitivity = TP / (TP + FN)
  where TP = model flagged anomaly AND GDS-15 worsened that week

  Specificity = TN / (TN + FP)
  where TN = model normal AND GDS-15 stable

Secondary outcomes:
  - Feature importance ranking across 7 signal features
  - Correlation: consecutive_anomalous_days vs GDS-15 delta
  - Intervention effect: mood scores T+1 to T+7 after family action logged
  - Caregiver load Gini coefficient across family members
```

### SOP Framing (2–3 sentences)

> "SaathiSense asks whether a multimodal passive sensing model — fusing daily mood check-ins, digital behaviour patterns, and call frequency — can detect early depression onset in Indian elderly more sensitively than monthly clinical screening. The system applies conformal prediction to calibrate alert confidence, ensuring families are notified only when the model has sufficient certainty — treating abstention as a safety property. This population, characterised by WhatsApp-heavy communication, YouTube-dominant entertainment, and family-mediated care structures, is almost entirely absent from the passive sensing depression literature, which has studied Western cohorts almost exclusively."

---

## Build Timeline

| Week | Focus | Deliverable |
|---|---|---|
| 1 | Phase 1 — Scaffold + auth | Project builds, login routes correctly by role |
| 2 | Phase 2 — Elder UI | Check-in screen, notification actions, WATI setup |
| 3 | Phase 3 — Sensing layer | WorkManager jobs, Room DB, signal collection |
| 4 | Phase 4 — Backend | FastAPI running, signals stored, health check passes |
| 5 | Phase 4 cont. — ML | Baseline + Isolation Forest + MAPIE pipeline end-to-end |
| 6 | Phase 5 — Family dashboard | Trend chart, alert list, coordination screen |
| 7 | Phase 6 + 7 — Alerts + integration tests | FCM working, all tests passing |
| 8 | Pilot prep + soft launch | 3–5 beta families onboarded |
| 9–16 | Pilot running | Data collection, weekly GDS checks |
| 17–18 | Analysis | Research notebook, findings |

**Total: ~18 weeks from start to findings**
Build: 7 weeks · Pilot: 8 weeks · Analysis: 2 weeks · Overlap possible.

---

## Environment Variables

```bash
# .env (backend) — never commit
FIREBASE_SERVICE_ACCOUNT_PATH=./firebase-service-account.json
WATI_API_TOKEN=your_wati_token
WATI_PHONE_NUMBER_ID=your_wati_phone_id
ALERT_CONFIDENCE_THRESHOLD=0.9
ANOMALY_CONTAMINATION=0.1
BASELINE_WINDOW_DAYS=21
TIER1_CONSECUTIVE_DAYS=3
TIER2_CONSECUTIVE_DAYS=7
TIER3_CONSECUTIVE_DAYS=14
ALERT_COOLDOWN_DAYS=3
```

```kotlin
// Android local.properties — never commit
BACKEND_BASE_URL=https://your-cloudrun-url.run.app
WATI_WEBHOOK_SECRET=your_webhook_secret
```

---

*SaathiSense — built by Gayathri Sunil Nambiar, RVCE Bengaluru, 2025–26*
