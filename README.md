# SaathiSense

Passive mental wellness monitoring for elderly Indians with family-coordinated response.

---

## What it does

SaathiSense monitors an elderly person's daily digital behaviour — screen time, call frequency, sleep proxy, and mood check-ins — and uses a personalised anomaly detection model to alert family members when patterns suggest a mental wellness decline. Alerts are tiered by severity and include contextualised suggested actions. Family members can claim actions and log outcomes, closing the loop back into the model.

No camera. No microphone. No content is ever read. Only behavioural patterns.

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
│  │ (notification) │          │ Coordination       │  │
│  └────────────────┘          └────────────────────┘  │
│                                                      │
│  WorkManager (background, regardless of active role) │
│  ├── UsageStats (screen time by app category)        │
│  ├── CallLog (call frequency + duration)             │
│  ├── First-unlock proxy (sleep pattern)              │
│  └── SyncWorker → FastAPI backend                    │
└──────────────────────────────────────────────────────┘
         │                            │
         ▼                            ▼
  FastAPI Backend               Firebase
  ├── Isolation Forest           ├── Auth (role management)
  ├── 21-day baseline            ├── Firestore (scores, alerts)
  ├── Conformal calibration      ├── FCM (push notifications)
  └── Tiered alert engine        └── Real-time family alerts

WhatsApp (WATI API)
└── Weekly GDS-3 questions → elder → response stored
```

### Role model

- **FAMILY** — registers, sees the full dashboard, receives alerts, coordinates actions
- **ELDER** — joins via a 6-digit code, sees only a single check-in screen
- Roles are **immutable** after setup

---

## Repository structure

```
saathisense/
├── android/                        # Kotlin + Jetpack Compose
│   └── app/src/main/java/com/saathisense/app/
│       ├── auth/                   # Onboarding, elder join
│       ├── elder/                  # Elder home screen, check-in notification
│       ├── family/                 # Family dashboard, alerts, coordination
│       ├── sensing/                # WorkManager jobs, UsageStats, CallLog
│       ├── data/                   # Room DB, Retrofit API, Firestore repo
│       └── core/                   # Navigation, theme, DI, shared composables
├── backend/                        # FastAPI + ML
│   ├── app/
│   │   ├── api/                    # signals, scores, alerts, WATI webhook
│   │   ├── models/                 # Pydantic models
│   │   ├── core/                   # Firebase init, config
│   │   └── ml_pipeline.py          # End-to-end scoring pipeline
│   ├── ml/
│   │   ├── baseline.py             # 21-day rolling baseline
│   │   ├── anomaly.py              # Isolation Forest per user
│   │   └── conformal.py            # Conformal prediction wrapper
│   └── tests/
│       └── test_wellness_pipeline.py
├── research/
│   ├── pilot_setup.py              # Enrollment, GDS-15 collection, data export
│   └── analysis.ipynb              # ROC, feature importance, intervention effect
├── .env.example
└── .gitignore
```

---

## Tech stack

| Layer | Choice | Why |
|---|---|---|
| Android | Kotlin + Jetpack Compose | Single APK, two role UIs |
| Background jobs | WorkManager | Persists across reboots, battery-safe |
| Passive sensing | UsageStatsManager + CallLog API | Core Android APIs, no third-party SDK |
| Local storage | Room | Signal buffering before upload |
| Auth | Firebase Auth | Email/password (family), anonymous (elder) |
| Database | Firestore | Real-time listeners for family dashboard |
| Push notifications | FCM | Tiered alert delivery |
| WhatsApp | WATI API | GDS-3 delivery without app interaction |
| Backend | FastAPI | Python, familiar from CIDAS |
| ML model | Isolation Forest (scikit-learn) | Personalised anomaly detection on small datasets |
| Calibration | Conformal prediction | Alert fires only at ≥90% confidence |
| Deployment | Docker + GCP Cloud Run | Free tier, auto-scales |

---

## ML model

Each elder gets their own Isolation Forest, trained on their personal 21-day baseline. This means "anomaly" is defined relative to *that person's normal*, not a population average.

**Signal vector (per day, per user):**

| Signal | Source | Notes |
|---|---|---|
| `mood_score` | Daily emoji check-in (1–5) | -1 if not recorded |
| `gds3_score` | Weekly WhatsApp GDS-3 (0–3) | Interpolated between weeks |
| `entertainment_min` | UsageStats — YouTube, Hotstar, etc. | Minutes in foreground |
| `social_min` | UsageStats — WhatsApp, calls app | Minutes in foreground |
| `total_screen_min` | UsageStats — all apps | Minutes |
| `call_count` | CallLog | Incoming + outgoing |
| `call_duration_min` | CallLog | Total minutes |
| `first_unlock_hour` | UsageStats events | Hours since midnight (sleep proxy) |

**Alert tiers:**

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
- A Firebase project (free Spark plan is enough for pilot scale)
- A WATI sandbox account for WhatsApp

### 1. Firebase

1. Create a Firebase project at [console.firebase.google.com](https://console.firebase.google.com)
2. Add an Android app with package name `com.saathisense.app`
3. Download `google-services.json` → place in `android/app/`
4. Enable **Authentication** (Email/Password + Anonymous)
5. Enable **Firestore** in test mode
6. Enable **Cloud Messaging**
7. Generate a service account key → download as `firebase-service-account.json` → place in `backend/`

### 2. Android

```bash
cd android

# Generate Gradle wrapper (first time only)
gradle wrapper

# Open in Android Studio, or build from CLI:
./gradlew assembleDebug
```

Add your backend URL to `android/local.properties`:

```
BACKEND_BASE_URL=https://your-cloudrun-url.run.app
```

### 3. Backend

```bash
cd backend
python -m venv venv && source venv/bin/activate   # Windows: venv\Scripts\activate
pip install -r requirements.txt

# Copy and fill in .env
cp ../.env.example .env
# Edit .env: set FIREBASE_SERVICE_ACCOUNT_PATH, WATI_API_TOKEN, etc.

uvicorn app.main:app --reload --port 8000
```

Health check: `curl http://localhost:8000/health`

### 4. Run tests

```bash
cd backend
pytest tests/ -v
```

### 5. Deploy to Cloud Run (optional)

```bash
cd backend
gcloud run deploy saathisense \
  --source . \
  --region asia-south1 \
  --allow-unauthenticated \
  --set-env-vars FIREBASE_SERVICE_ACCOUNT_PATH=/secrets/sa.json
```

---

## Permissions (Android)

| Permission | Purpose | Required? |
|---|---|---|
| `PACKAGE_USAGE_STATS` | Screen time by app | Recommended (manual grant in Settings) |
| `READ_CALL_LOG` | Call frequency + duration | Recommended |
| `POST_NOTIFICATIONS` | Daily check-in reminder | Required on Android 13+ |
| `RECEIVE_BOOT_COMPLETED` | Reschedule jobs after reboot | Yes |
| `INTERNET` | Backend sync | Yes |

The `PermissionSetupScreen` walks family members through each permission with plain-language explanations and explicit privacy reassurances.

---

## Pilot study protocol

The research pilot runs for 8 weeks with 10–15 elderly participants in Bengaluru.

| Week | Milestone |
|---|---|
| 0 | Enroll, baseline GDS-15 + PHQ-4 via WhatsApp |
| 2 | Mid-point 3-question mood check |
| 4 | GDS-15 repeat |
| 6 | PHQ-4 repeat |
| 8 | Final GDS-15 + exit interview |

Ground truth collection uses `research/pilot_setup.py`. Analysis is in `research/analysis.ipynb` (ROC curve, feature importance, caregiver load, intervention effect).

**Primary outcome:** sensitivity and specificity of the passive model vs monthly GDS-15 clinical screen.

---

## Environment variables

```bash
# backend/.env
FIREBASE_SERVICE_ACCOUNT_PATH=./firebase-service-account.json
WATI_API_TOKEN=
WATI_PHONE_NUMBER_ID=
ALERT_CONFIDENCE_THRESHOLD=0.9
ANOMALY_CONTAMINATION=0.1
BASELINE_WINDOW_DAYS=21
TIER1_CONSECUTIVE_DAYS=3
TIER2_CONSECUTIVE_DAYS=7
TIER3_CONSECUTIVE_DAYS=14
ALERT_COOLDOWN_DAYS=3
```

```
# android/local.properties
BACKEND_BASE_URL=https://your-cloudrun-url.run.app
WATI_WEBHOOK_SECRET=
```

---

## Design

Dark forest green `#1B4332` · Soft mint `#D8F3DC` · White cards · 16dp radius · Bold headlines · 18sp minimum text

The elder screen is intentionally minimal — a single check-in card, no navigation, no menus. The family dashboard uses a bottom navigation bar with four tabs: Overview, Alerts, History, Settings.

---

## What's not yet built

- [ ] `google-services.json` and `firebase-service-account.json` (you supply these)
- [ ] WATI template approval for `saathisense_gds_weekly`
- [ ] `research/analysis.ipynb` content (scaffold exists)
- [ ] Caregiver load Gini chart in Settings tab
- [ ] PDF export from History tab
- [ ] Full GDS-15 in-app fallback (currently WhatsApp only)
- [ ] LSTM upgrade path (planned post-pilot, needs 3+ months of data)

---

## Firestore schema

```
users/{uid}
  role: "FAMILY" | "ELDER"
  familyUid / elderUid: string
  name: string
  profile: { age, languages, interests, mobilityLevel, phone }

family_links/{code}
  familyUid, elderName, elderProfile, createdAt, used

elders/{elderUid}/signals/{date}
  mood_score, gds3_score, entertainment_min, ...

elders/{elderUid}/wellness_scores/{date}
  prediction, confidence, delta_vector, top_signal

elders/{elderUid}/gds_responses/{date}
  q1_answer, q2_answer, q3_answer, total_score

alerts/{alertId}
  elder_uid, tier, consecutive_anomalous_days,
  top_signal, suggested_actions,
  status, claimed_by, outcome

research/{participantId}
  gds15/{week}: full GDS-15 responses + total_score
```

---

*SaathiSense — built by Gayathri Sunil Nambiar, RVCE Bengaluru, 2025–26*
