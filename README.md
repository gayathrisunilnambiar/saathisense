# SaathiSense

Passive mental wellness monitoring for elderly Indians with family-coordinated response.

---

## What it does

SaathiSense monitors an elderly person's daily digital behaviour — screen time, call frequency, sleep proxy, and mood check-ins — and uses a personalised anomaly detection model to alert family members when patterns suggest a mental wellness decline. Alerts are tiered by severity and include contextualised suggested actions. Family members can claim actions and log outcomes, closing the loop back into the model.

No camera. No microphone. No content is ever read. Only behavioural patterns.

This is the app powering an 8-week pilot study (10–15 elderly participants) testing whether passive multimodal sensing detects early depression onset more sensitively than monthly GDS-15 screening.

---

## Architecture

```
┌──────────────────────────────────────────────────────┐
│               ONE ANDROID APP (single APK)           │
│                                                      │
│  Role = ELDER               Role = FAMILY            │
│  ┌────────────────┐          ┌────────────────────┐  │
│  │ Single screen  │          │ Dashboard          │  │
│  │ Emoji check-in │          │ Alerts, trends     │  │
│  │ Weekly GDS-3   │          │ Coordination       │  │
│  │ (notifications)│          │                    │  │
│  └────────────────┘          └────────────────────┘  │
│                                                      │
│  WorkManager (background, regardless of active role) │
│  ├── SensingWorker  — UsageStats + CallLog + sleep   │
│  ├── GdsDeliveryWorker   — Sunday 7pm GDS-3 prompt    │
│  ├── GdsCompletionWorker — scores + writes response   │
│  └── SyncWorker → FastAPI backend                    │
└──────────────────────────────────────────────────────┘
         │                            │
         ▼                            ▼
  FastAPI Backend               Supabase (PostgreSQL, ap-south-1)
  ├── Isolation Forest           ├── Auth (email for family,
  │   (per user)                 │   anonymous for elder)
  ├── 21-day baseline            ├── Row-level security on all tables
  ├── MAPIE conformal            ├── Realtime (family dashboard)
  │   calibration                └── Research data export function
  └── Tiered alert engine
         │
         ▼
  Firebase Cloud Messaging (FCM only — push notifications)
```

### Role model

- **FAMILY** — registers with email, sees the full dashboard, receives alerts, coordinates actions
- **ELDER** — joins via a 6-digit code, sees only a single check-in screen
- Roles are **immutable** after setup

### Firebase's role

Firebase is used **only** for FCM push delivery. Auth, database, and realtime are all Supabase. The backend authenticates to FCM's HTTP v1 API via a Google service account (`google-auth` library) — there is no `firebase-admin` dependency.

---

## Repository structure

```
saathisense/
├── android/                        # Kotlin + Jetpack Compose
│   └── app/src/main/java/com/saathisense/app/
│       ├── auth/                   # Onboarding, elder join
│       ├── elder/                  # Elder home screen, check-in, debug overlay
│       ├── family/                 # Family dashboard, alerts, coordination
│       ├── sensing/                # WorkManager jobs: sensing, GDS delivery, sync
│       ├── data/room/              # Room entities + DAOs (CheckIn, DailySignal, GdsResponse)
│       ├── data/supabase/          # Supabase DTOs
│       └── core/                   # Navigation, theme, DI (Hilt), SupabaseClient, FCMService
│   └── app/src/debug/              # Debug-only manifest overrides (exported receivers for adb testing)
├── backend/                        # FastAPI + ML
│   ├── app/
│   │   ├── api/                    # signals, scores, alerts
│   │   ├── models/                 # Pydantic models
│   │   ├── core/                   # config, Supabase client, FCM (HTTP v1), auth (JWT verify)
│   │   └── ml_pipeline.py          # End-to-end scoring pipeline
│   ├── ml/
│   │   ├── baseline.py             # 21-day rolling baseline + z-score delta
│   │   ├── anomaly.py              # Isolation Forest per user
│   │   └── conformal.py            # MAPIE conformal prediction wrapper
│   └── tests/
├── supabase/
│   ├── schema.sql                  # Full PostgreSQL schema + RLS + research export function
│   └── SETUP.md                    # Deployment checklist
├── research/
│   ├── pilot_setup.py              # Enrollment, GDS-15 collection, data export
│   ├── seed_test_data.py           # Synthetic 21-day baseline + anomaly data for testing
│   ├── clear_test_data.py          # Removes synthetic records before real pilot data
│   └── analysis.ipynb              # ROC, feature importance, intervention effect
├── backend/.env.example
└── .gitignore
```

---

## Tech stack

| Layer | Choice | Why |
|---|---|---|
| Android | Kotlin + Jetpack Compose | Single APK, two role UIs |
| Background jobs | WorkManager | Persists across reboots, battery-safe |
| Passive sensing | UsageStatsManager + CallLog API | Core Android APIs, no third-party SDK |
| Local storage | Room (schema v2) | Signal + check-in + GDS response buffering before upload |
| Auth | Supabase Auth | Email/password (family), anonymous (elder) |
| Database | Supabase (PostgreSQL, Mumbai region) | RLS on all tables, data residency for pilot compliance |
| Push notifications | FCM (HTTP v1 API) | Tiered alert delivery, no other Android alternative |
| GDS-3 delivery | Native Android notifications | Sunday 7pm prompt with Yes/No actions, no WhatsApp dependency |
| Backend | FastAPI | Python |
| ML model | Isolation Forest (scikit-learn) | Personalised anomaly detection on small datasets |
| Calibration | MAPIE conformal prediction | Alert fires only at ≥90% confidence |
| DI | Hilt | Throughout the Android app |

---

## ML model

Each elder gets their own Isolation Forest, trained on their personal 21-day baseline. This means "anomaly" is defined relative to *that person's normal*, not a population average.

**Signal vector (per day, per user):**

| Signal | Source | Notes |
|---|---|---|
| `mood_score` | Daily emoji check-in (1–5) | From notification, no app open needed |
| `gds3_score` | Weekly GDS-3 via Android notification (0–3) | Interpolated between weeks |
| `entertainment_min` | UsageStats — YouTube, Hotstar, etc. | Minutes in foreground |
| `social_min` | UsageStats — WhatsApp, etc. | Minutes in foreground |
| `total_screen_min` | UsageStats — all apps | Minutes |
| `call_count` | CallLog | Incoming + outgoing |
| `call_duration_min` | CallLog | Total minutes |
| `first_unlock_hour` | UsageStats events | Hours since midnight (sleep proxy) |

**Pipeline** (runs once ≥21 days of signals exist for a user):

1. `UserBaseline` — 21-day rolling mean/std per signal
2. Z-score delta vector vs personal baseline
3. Isolation Forest (per user, `contamination=0.1`) scores the delta vector
4. MAPIE conformal wrapper produces a p-value
5. Alert fires only when p-value < 0.1 (≥90% confidence)

**Alert tiers** (by consecutive anomalous days):

| Tier | Trigger | Message |
|---|---|---|
| 1 | 3–6 consecutive anomalous days | "Seems quieter — consider calling" |
| 2 | 7–13 consecutive anomalous days | "Lower for X days — plan a visit" |
| 3 | 14+ consecutive anomalous days | "Consider raising with their doctor" |

Alert fatigue prevention: the same tier will not re-alert within 3 days.

---

## Setup

### Prerequisites

- Android Studio Iguana or newer
- Python 3.11+
- A Supabase project (free tier is enough for pilot scale), hosted in `ap-south-1` for data residency
- A Firebase project (FCM only — no Auth/Firestore needed)

### 1. Supabase

1. Create a project at [supabase.com](https://supabase.com), region `ap-south-1` (Mumbai)
2. Run `supabase/schema.sql` in the SQL editor to create tables, RLS policies, and the research export function
3. Follow `supabase/SETUP.md` for the full deployment checklist
4. Note your project URL, anon key, service role key, and JWT secret

### 2. Firebase (FCM only)

1. Create a Firebase project at [console.firebase.google.com](https://console.firebase.google.com)
2. Add an Android app with package name `com.saathisense.app`
3. Download `google-services.json` → place in `android/app/`
4. Enable **Cloud Messaging**
5. Generate a service account key (Project Settings → Service Accounts) → save as `firebase-service-account.json` in `backend/` — **never commit this file**

### 3. Android

```bash
cd android

# Generate Gradle wrapper (first time only)
gradle wrapper

# Open in Android Studio, or build from CLI:
./gradlew assembleDebug
```

Add to `android/local.properties` (gitignored):

```
SUPABASE_URL=https://your-project-ref.supabase.co
SUPABASE_ANON_KEY=your-anon-key
```

### 4. Backend

```bash
cd backend
python -m venv venv && source venv/bin/activate   # Windows: venv\Scripts\activate
pip install -r requirements.txt

cp .env.example .env
# Edit .env: SUPABASE_URL, SUPABASE_SERVICE_KEY, SUPABASE_JWT_SECRET,
# FIREBASE_SERVICE_ACCOUNT_PATH, FIREBASE_PROJECT_ID

uvicorn app.main:app --reload --port 8000
```

Health check: `curl http://localhost:8000/health`

### 5. Run tests

```bash
cd backend
pytest tests/ -v
```

---

## Running the system

### Local development (backend + Android emulator or device)

**Step 1 — start the backend**

```bash
cd backend
source venv/bin/activate          # Windows: venv\Scripts\activate
uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

`--host 0.0.0.0` makes the server reachable from Android devices on the same Wi-Fi network, not just localhost.

**Step 2 — configure the Android app to point at your backend**

Supabase is accessed directly from the Android app (no proxy needed) via `SUPABASE_URL`/`SUPABASE_ANON_KEY` in `local.properties`. The FastAPI backend is only used for signal ingestion, scoring, and alerts — point the app's backend base URL setting at your machine's local IP (or `10.0.2.2` for an emulator) if applicable to your build config.

**Step 3 — build and install the app**

```bash
cd android
./gradlew installDebug
```

Or press **Run ▶** in Android Studio.

---

### End-to-end flow walkthrough

#### A. Family onboarding (on the family member's device)

1. Open the app → tap **Get Started**
2. Enter an email and password → **Continue**
3. Fill in the elder's name, age, phone number, interests → **Continue →**
4. Note the **6-digit join code** shown on screen

#### B. Elder join (on the elder's device or a second emulator)

1. Open the app → tap **I'm the elderly person — join with a code**
2. Enter the 6-digit code → **Join**
3. You are now on the elder home screen — the single emoji check-in card

#### C. Grant permissions (on the elder's device)

UsageStats permission cannot be requested programmatically. Grant it manually:

1. Go to **Settings → Apps → Special app access → Usage access**
2. Find **SaathiSense** and toggle it on

Call log and notification permissions are requested through the app's permission setup screen during onboarding.

#### D. Record a check-in

Either:
- Tap an emoji on the elder home screen, **or**
- Wait for the daily check-in notification and tap an emoji action directly from the notification shade

#### E. Weekly GDS-3

`GdsDeliveryWorker` fires Sunday 7pm, posting a Q1 notification with Yes/No actions. `GdsAnswerReceiver` handles the answer and shows Q2, then Q3; `GdsCompletionWorker` then scores the response, writes it to Room, and syncs it to Supabase. A dismissed question is re-shown after 2 hours (max 2 retries), then marked incomplete.

On API 34+ physical devices, `GdsAnswerReceiver` is `exported="false"` in the release manifest for security. The debug build merges `android/app/src/debug/AndroidManifest.xml`, which overrides it to `exported="true"` so `adb shell am broadcast` can reach it during manual testing.

#### F. Trigger a sensing job manually (for testing)

WorkManager runs `SensingWorker` at 11pm automatically. To trigger it immediately during testing, find its job ID and force a run:

```bash
adb shell dumpsys jobscheduler | grep SensingWorker
adb shell cmd jobscheduler run -f com.saathisense.app <job-id>
```

Or in Android Studio: **View → Tool Windows → App Inspection → WorkManager** → select `SensingWorker` → **Run now**.

Note: `UsageStatsManager` returns zeros on emulators — this is expected, not a failure. Use a physical device for realistic sensing data.

#### G. Debug overlay (debug builds only)

Long-press the "You're all done for today" card on the elder home screen to open a debug overlay showing: auth state, role, UsageStats permission, CallLog permission, the last `DailySignal` recorded in Room, and the last successful sync timestamp. Stripped from release builds by `BuildConfig.DEBUG` + R8.

#### H. Verify signals reached the backend

```bash
curl -H "Authorization: Bearer SUPABASE_JWT" \
     http://localhost:8000/api/scores/{elderUid}
```

Or check the `daily_signals` table directly in the Supabase dashboard.

#### I. Trigger the ML pipeline manually (before 21 days of data)

The pipeline runs automatically when ≥21 days of signals exist. During development, lower the threshold temporarily in `backend/.env`:

```
BASELINE_WINDOW_DAYS=3
```

Restart the backend and upload a batch. The wellness score and any alerts will be written to Supabase, and the family dashboard updates via Supabase Realtime.

To generate synthetic test data instead of waiting on real signals, use `research/seed_test_data.py` (21 days normal + 5 days anomalous) and `research/clear_test_data.py` to remove it before real pilot enrollment.

---

### Running tests

**Backend unit tests** (no live Supabase connection needed):

```bash
cd backend
pytest tests/ -v
```

**Android unit tests:**

```bash
cd android
./gradlew test
```

**Android instrumented tests** (requires a connected device or emulator):

```bash
cd android
./gradlew connectedAndroidTest
```

---

### Running with Docker

```bash
cd backend

docker build -t saathisense-backend .

docker run -p 8000:8080 \
  -v $(pwd)/firebase-service-account.json:/app/firebase-service-account.json \
  --env-file .env \
  saathisense-backend
```

Health check: `curl http://localhost:8000/health`

---

## Permissions (Android)

| Permission | Purpose | Required? |
|---|---|---|
| `PACKAGE_USAGE_STATS` | Screen time by app | Recommended (manual grant in Settings) |
| `READ_CALL_LOG` | Call frequency + duration | Recommended |
| `POST_NOTIFICATIONS` | Check-in and GDS-3 reminders | Required on Android 13+ |
| `RECEIVE_BOOT_COMPLETED` | Reschedule jobs after reboot | Yes |
| `INTERNET` | Backend + Supabase sync | Yes |

The `PermissionSetupScreen` walks family members through each permission with plain-language explanations and explicit privacy reassurances.

---

## Pilot study protocol

The research pilot runs for 8 weeks with 10–15 elderly participants.

| Week | Milestone |
|---|---|
| 0 | Enroll, baseline GDS-15 |
| 4 | GDS-15 repeat |
| 8 | Final GDS-15 + exit interview |

Weekly GDS-3 (a 3-question subset) is collected continuously via Android notifications between the full GDS-15 checkpoints. Ground truth collection uses `research/pilot_setup.py`. Analysis is in `research/analysis.ipynb` (ROC curve, feature importance, intervention effect).

**Primary outcome:** sensitivity and specificity of the passive model vs monthly GDS-15 clinical screen.

---

## Environment variables

```bash
# backend/.env — see backend/.env.example
SUPABASE_URL=
SUPABASE_SERVICE_KEY=
SUPABASE_JWT_SECRET=

FIREBASE_SERVICE_ACCOUNT_PATH=./firebase-service-account.json
FIREBASE_PROJECT_ID=

ALERT_CONFIDENCE_THRESHOLD=0.9
ANOMALY_CONTAMINATION=0.1
BASELINE_WINDOW_DAYS=21
TIER1_CONSECUTIVE_DAYS=3
TIER2_CONSECUTIVE_DAYS=7
TIER3_CONSECUTIVE_DAYS=14
ALERT_COOLDOWN_DAYS=3
```

```
# android/local.properties (gitignored)
SUPABASE_URL=https://your-project-ref.supabase.co
SUPABASE_ANON_KEY=your-anon-key
```

---

## Design

Palette: `#F5F4F1` warm ground · `#FFFFFF` card surface · `#1B1A17` near-black · `#5B5854` secondary prose · `#1E6647` forest green accent · `#E8F3EC` green tint · `#92400E` amber warning · `#1E2329` terminal dark (debug overlay) · `#E6E3DE` border.

Georgia serif for eyebrows, system-ui for body, Courier New monospace for commands/identifiers.

The elder screen is intentionally minimal — a single check-in card, no navigation, no menus. The family dashboard uses tabs: Overview (Vico chart), Alerts, History.

---

## What's not yet built

- [ ] `google-services.json` and `firebase-service-account.json` (you supply these)
- [ ] `research/analysis.ipynb` content (scaffold exists)
- [ ] Caregiver load Gini chart
- [ ] PDF export from History tab
- [ ] Room v1→v2 real migration (currently `fallbackToDestructiveMigration` in debug builds only)
- [ ] LSTM upgrade path (planned post-pilot, needs 3+ months of data)

---

## Supabase schema

Full schema with RLS policies lives in `supabase/schema.sql`. Core tables:

```
users              — id, role (FAMILY | ELDER), profile fields
elder_profiles     — elder-specific profile data (age, interests, mobility, phone)
family_links       — join codes linking family accounts to elder accounts
daily_signals      — mood_score, gds3_score, entertainment_min, social_min,
                      total_screen_min, call_count, call_duration_min,
                      first_unlock_hour, per elder per date
gds_responses      — q1/q2/q3 answers + total_score, per elder per week
gds15_ground_truth — full GDS-15 responses at weeks 0/4/8, research only
wellness_scores    — prediction, confidence, delta_vector, top_signal
alerts             — elder_uid, tier, consecutive_anomalous_days,
                      top_signal, suggested_actions, status, claimed_by, outcome
alert_reads        — tracks which family members have seen which alerts
```

`export_research_data()` — a Postgres function returning a flat, anonymised CSV join of signals + wellness scores + GDS ground truth, for pilot analysis.
