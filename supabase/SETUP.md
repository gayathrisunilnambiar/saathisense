# Supabase Setup

This replaces Firestore as the primary database. Firebase Auth and FCM remain in place.

---

## 1. Create a Supabase project

1. Go to [supabase.com](https://supabase.com) → **New project**
2. Choose a name (e.g. `saathisense`), pick a strong database password, and select region **Asia South (Mumbai)** or the closest available
3. Wait ~2 minutes for provisioning

---

## 2. Run the schema

1. In the Supabase dashboard: **Database → SQL Editor → New query**
2. Paste the entire contents of `supabase/schema.sql`
3. Click **Run**

All tables, indexes, RLS policies, the Realtime publication, and the `export_research_data()` function are created in one pass.

---

## 3. Enable Anonymous Auth

Elders join via a 6-digit code and are signed in anonymously (no email, no password).

1. **Authentication → Providers → Anonymous Sign-Ins**
2. Toggle **Enable anonymous sign-ins** → **Save**

---

## 4. Collect your credentials

Go to **Project Settings → API**:

| Variable | Where to find it |
|---|---|
| `SUPABASE_URL` | "Project URL" |
| `SUPABASE_ANON_KEY` | "anon public" key |
| `SUPABASE_SERVICE_ROLE_KEY` | "service_role secret" key — never expose this client-side |

Add these to `backend/.env`:

```bash
SUPABASE_URL=https://xxxxxxxxxxxx.supabase.co
SUPABASE_ANON_KEY=eyJ...
SUPABASE_SERVICE_ROLE_KEY=eyJ...
```

Add the URL and anon key to `android/local.properties`:

```
SUPABASE_URL=https://xxxxxxxxxxxx.supabase.co
SUPABASE_ANON_KEY=eyJ...
```

---

## 5. Verify Realtime is active

The family dashboard subscribes to the `alerts` table for live pushes. The schema already runs `ALTER PUBLICATION supabase_realtime ADD TABLE alerts`, but confirm:

1. **Database → Replication**
2. Under "supabase_realtime", confirm `alerts` is listed and toggled on

---

## 6. Python client (backend)

```bash
pip install supabase
```

```python
from supabase import create_client
import os

supabase = create_client(
    os.environ["SUPABASE_URL"],
    os.environ["SUPABASE_SERVICE_ROLE_KEY"],  # service role bypasses RLS
)
```

The service-role key is used by the FastAPI backend and `research/pilot_setup.py`.  
The anon key is used by the Android app.

---

## 7. Android client

Add to `android/app/build.gradle.kts`:

```kotlin
implementation("io.github.jan-tennert.supabase:postgrest-kt:2.5.4")
implementation("io.github.jan-tennert.supabase:realtime-kt:2.5.4")
implementation("io.github.jan-tennert.supabase:auth-kt:2.5.4")
implementation("io.ktor:ktor-client-android:2.3.12")
```

Initialise once (e.g. in a Hilt module):

```kotlin
val supabase = createSupabaseClient(
    supabaseUrl  = BuildConfig.SUPABASE_URL,
    supabaseKey  = BuildConfig.SUPABASE_ANON_KEY,
) {
    install(Postgrest)
    install(Realtime)
    install(Auth)
}
```

---

## 8. Research data export

From `research/pilot_setup.py`, call the server-side function with the service-role client:

```python
result = supabase.rpc("export_research_data").execute()
df = pd.DataFrame(result.data)
df.to_csv("pilot_export.csv", index=False)
```

Participant IDs in the export are MD5-hashed UUIDs — no PII leaves the database.

---

## Schema reference

| Table | Replaces Firestore path |
|---|---|
| `users` | `users/{uid}` |
| `elder_profiles` | `users/{uid}` (profile sub-fields) |
| `family_links` | `family_links/{code}` |
| `daily_signals` | `elders/{uid}/signals/{date}` |
| `gds_responses` | `elders/{uid}/gds_responses/{date}` |
| `gds15_ground_truth` | `research/{participantId}/gds15/{week}` |
| `wellness_scores` | `elders/{uid}/wellness_scores/{date}` |
| `alerts` | `alerts/{alertId}` |
| `alert_reads` | _(new — was implicit in Firestore)_ |
