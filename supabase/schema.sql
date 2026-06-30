-- SaathiSense — Supabase PostgreSQL schema
-- Replaces all Firestore collections.
-- Run in the Supabase SQL Editor (Database → SQL Editor → New query).

-- ============================================================
-- EXTENSIONS
-- ============================================================
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ============================================================
-- ENUMS
-- ============================================================
CREATE TYPE user_role         AS ENUM ('ELDER', 'FAMILY');
CREATE TYPE alert_status      AS ENUM ('unread', 'read', 'claimed', 'resolved');
CREATE TYPE wellness_label    AS ENUM ('good', 'watch', 'alert');
CREATE TYPE mobility_level    AS ENUM ('Mobile', 'Needs support', 'Limited mobility');

-- ============================================================
-- USERS
-- Mirrors auth.users 1-to-1.  id = auth.uid().
-- family_id (on ELDER rows)  → the FAMILY user who enrolled them
-- elder_id  (on FAMILY rows) → the ELDER they monitor
-- Both are nullable until the pairing is complete.
-- ============================================================
CREATE TABLE users (
  id          uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  role        user_role  NOT NULL,
  name        text       NOT NULL,
  family_id   uuid       REFERENCES users(id),
  elder_id    uuid       REFERENCES users(id),
  fcm_tokens  text[]     NOT NULL DEFAULT '{}',
  created_at  timestamptz NOT NULL DEFAULT now(),
  updated_at  timestamptz NOT NULL DEFAULT now()
);

-- Prevent role from ever being changed after creation.
CREATE OR REPLACE FUNCTION prevent_role_change()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF OLD.role IS DISTINCT FROM NEW.role THEN
    RAISE EXCEPTION 'Role cannot be changed after creation';
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER enforce_immutable_role
  BEFORE UPDATE ON users
  FOR EACH ROW EXECUTE FUNCTION prevent_role_change();

-- Auto-bump updated_at on any table that has it.
CREATE OR REPLACE FUNCTION touch_updated_at()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  NEW.updated_at = now();
  RETURN NEW;
END;
$$;

CREATE TRIGGER users_touch_updated_at
  BEFORE UPDATE ON users
  FOR EACH ROW EXECUTE FUNCTION touch_updated_at();

-- ============================================================
-- ELDER PROFILES
-- Detailed profile data stored separately from auth identity.
-- ============================================================
CREATE TABLE elder_profiles (
  id                    uuid PRIMARY KEY DEFAULT uuid_generate_v4(),
  elder_id              uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
  age                   integer CHECK (age > 0 AND age < 130),
  languages             text[]      NOT NULL DEFAULT '{}',
  interests             text[]      NOT NULL DEFAULT '{}',
  neighbourhood         text,
  mobility_level        mobility_level,
  preferred_wake_hour   integer CHECK (preferred_wake_hour   >= 0 AND preferred_wake_hour   < 24),
  preferred_wake_minute integer CHECK (preferred_wake_minute >= 0 AND preferred_wake_minute < 60),
  whatsapp_phone        text,
  created_at            timestamptz NOT NULL DEFAULT now(),
  updated_at            timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER elder_profiles_touch_updated_at
  BEFORE UPDATE ON elder_profiles
  FOR EACH ROW EXECUTE FUNCTION touch_updated_at();

-- ============================================================
-- FAMILY LINKS  (6-digit join codes)
-- Family member creates the code; elder redeems it on first launch.
-- ============================================================
CREATE TABLE family_links (
  code          char(6)    PRIMARY KEY,
  family_id     uuid       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  elder_name    text       NOT NULL,
  elder_profile jsonb      NOT NULL DEFAULT '{}',
  created_at    timestamptz NOT NULL DEFAULT now(),
  expires_at    timestamptz NOT NULL DEFAULT (now() + INTERVAL '48 hours'),
  used          boolean    NOT NULL DEFAULT false,
  used_at       timestamptz,
  elder_id      uuid       REFERENCES users(id)
);

-- ============================================================
-- DAILY SIGNALS
-- One row per elder per calendar day.
-- -1 sentinel for mood_score / gds3_score / first_unlock_hour
-- means "not recorded today".
-- ============================================================
CREATE TABLE daily_signals (
  id                  uuid  PRIMARY KEY DEFAULT uuid_generate_v4(),
  elder_id            uuid  NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  date                date  NOT NULL,
  mood_score          real  CHECK (mood_score        = -1 OR mood_score        BETWEEN 1 AND 5),
  gds3_score          real  CHECK (gds3_score        = -1 OR gds3_score        BETWEEN 0 AND 3),
  entertainment_min   real  NOT NULL DEFAULT 0,
  social_min          real  NOT NULL DEFAULT 0,
  total_screen_min    real  NOT NULL DEFAULT 0,
  call_count          integer NOT NULL DEFAULT 0,
  call_duration_min   real  NOT NULL DEFAULT 0,
  first_unlock_hour   real  CHECK (first_unlock_hour = -1 OR first_unlock_hour BETWEEN 0 AND 24),
  synced_at           timestamptz,
  created_at          timestamptz NOT NULL DEFAULT now(),
  UNIQUE (elder_id, date)
);

-- ============================================================
-- GDS-3 RESPONSES
-- Raw weekly WhatsApp answers with server-side computed score.
-- Scoring: Q1 No = 1 pt, Q2 Yes = 1 pt, Q3 No = 1 pt.
-- ============================================================
CREATE TABLE gds_responses (
  id        uuid  PRIMARY KEY DEFAULT uuid_generate_v4(),
  elder_id  uuid  NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  date      date  NOT NULL,
  q1_yes    boolean,
  q2_yes    boolean,
  q3_yes    boolean,
  score     integer GENERATED ALWAYS AS (
              CASE WHEN q1_yes IS FALSE THEN 1 ELSE 0 END +
              CASE WHEN q2_yes IS TRUE  THEN 1 ELSE 0 END +
              CASE WHEN q3_yes IS FALSE THEN 1 ELSE 0 END
            ) STORED,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (elder_id, date)
);

-- ============================================================
-- GDS-15 GROUND TRUTH  (research pilot only)
-- Collected at weeks 0, 4, 8.  Anonymised for export.
-- ============================================================
CREATE TABLE gds15_ground_truth (
  id             uuid    PRIMARY KEY DEFAULT uuid_generate_v4(),
  elder_id       uuid    NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  participant_id text    NOT NULL,
  week_number    integer NOT NULL CHECK (week_number IN (0, 4, 8)),
  answers        jsonb   NOT NULL DEFAULT '{}',
  total_score    integer CHECK (total_score BETWEEN 0 AND 15),
  collected_at   timestamptz NOT NULL DEFAULT now(),
  UNIQUE (elder_id, week_number)
);

-- ============================================================
-- WELLNESS SCORES  (ML pipeline output)
-- prediction: 1 = normal, -1 = anomalous.
-- delta_vector: {signal_name: z_score, ...}
-- ============================================================
CREATE TABLE wellness_scores (
  id                        uuid  PRIMARY KEY DEFAULT uuid_generate_v4(),
  elder_id                  uuid  NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  date                      date  NOT NULL,
  prediction                integer NOT NULL CHECK (prediction IN (-1, 1)),
  confidence                real    NOT NULL CHECK (confidence BETWEEN 0 AND 1),
  label                     wellness_label NOT NULL,
  delta_vector              jsonb   NOT NULL DEFAULT '{}',
  top_signal                text,
  consecutive_anomalous_days integer NOT NULL DEFAULT 0,
  created_at                timestamptz NOT NULL DEFAULT now(),
  UNIQUE (elder_id, date)
);

-- ============================================================
-- ALERTS
-- ============================================================
CREATE TABLE alerts (
  id                        uuid         PRIMARY KEY DEFAULT uuid_generate_v4(),
  elder_id                  uuid         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  family_id                 uuid         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  tier                      integer      NOT NULL CHECK (tier IN (1, 2, 3)),
  consecutive_anomalous_days integer     NOT NULL,
  top_signal                text         NOT NULL,
  suggested_actions         text[]       NOT NULL DEFAULT '{}',
  status                    alert_status NOT NULL DEFAULT 'unread',
  claimed_by                uuid         REFERENCES users(id),
  claimed_at                timestamptz,
  claimed_action            text,
  outcome                   text,
  resolved_at               timestamptz,
  created_at                timestamptz  NOT NULL DEFAULT now()
);

-- ============================================================
-- ALERT READS  (per-user read receipts)
-- ============================================================
CREATE TABLE alert_reads (
  alert_id  uuid NOT NULL REFERENCES alerts(id) ON DELETE CASCADE,
  user_id   uuid NOT NULL REFERENCES users(id)  ON DELETE CASCADE,
  read_at   timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (alert_id, user_id)
);

-- ============================================================
-- INDEXES
-- ============================================================
CREATE INDEX idx_daily_signals_elder_date    ON daily_signals   (elder_id, date DESC);
CREATE INDEX idx_wellness_scores_elder_date  ON wellness_scores (elder_id, date DESC);
CREATE INDEX idx_gds_responses_elder_date    ON gds_responses   (elder_id, date DESC);
CREATE INDEX idx_alerts_family_created       ON alerts          (family_id, created_at DESC);
CREATE INDEX idx_alerts_elder                ON alerts          (elder_id);
CREATE INDEX idx_alerts_status               ON alerts          (status);

-- ============================================================
-- ROW LEVEL SECURITY
-- The service-role key bypasses RLS automatically (backend use).
-- All policies here cover direct client SDK access from the app.
-- ============================================================
ALTER TABLE users              ENABLE ROW LEVEL SECURITY;
ALTER TABLE elder_profiles     ENABLE ROW LEVEL SECURITY;
ALTER TABLE family_links       ENABLE ROW LEVEL SECURITY;
ALTER TABLE daily_signals      ENABLE ROW LEVEL SECURITY;
ALTER TABLE gds_responses      ENABLE ROW LEVEL SECURITY;
ALTER TABLE gds15_ground_truth ENABLE ROW LEVEL SECURITY;
ALTER TABLE wellness_scores    ENABLE ROW LEVEL SECURITY;
ALTER TABLE alerts             ENABLE ROW LEVEL SECURITY;
ALTER TABLE alert_reads        ENABLE ROW LEVEL SECURITY;

-- users: each user sees and updates only their own row.
CREATE POLICY "users_select_own" ON users FOR SELECT USING (id = auth.uid());
CREATE POLICY "users_insert_own" ON users FOR INSERT WITH CHECK (id = auth.uid());
CREATE POLICY "users_update_own" ON users FOR UPDATE USING (id = auth.uid());

-- elder_profiles: elder manages their own profile; family reads their linked elder's.
CREATE POLICY "elder_profiles_elder_all"    ON elder_profiles FOR ALL
  USING (elder_id = auth.uid());
CREATE POLICY "elder_profiles_family_read"  ON elder_profiles FOR SELECT
  USING (elder_id = (SELECT elder_id FROM users WHERE id = auth.uid()));

-- family_links: only the creating family member can see / insert their codes.
CREATE POLICY "family_links_family_read"   ON family_links FOR SELECT
  USING (family_id = auth.uid());
CREATE POLICY "family_links_family_insert" ON family_links FOR INSERT
  WITH CHECK (family_id = auth.uid());

-- daily_signals: elder writes their own; family reads their linked elder's.
CREATE POLICY "daily_signals_elder_all"    ON daily_signals FOR ALL
  USING (elder_id = auth.uid());
CREATE POLICY "daily_signals_family_read"  ON daily_signals FOR SELECT
  USING (elder_id = (SELECT elder_id FROM users WHERE id = auth.uid()));

-- gds_responses: same pattern as daily_signals.
CREATE POLICY "gds_responses_elder_all"   ON gds_responses FOR ALL
  USING (elder_id = auth.uid());
CREATE POLICY "gds_responses_family_read" ON gds_responses FOR SELECT
  USING (elder_id = (SELECT elder_id FROM users WHERE id = auth.uid()));

-- gds15_ground_truth: family member manages for their linked elder.
CREATE POLICY "gds15_family_all" ON gds15_ground_truth FOR ALL
  USING (elder_id = (SELECT elder_id FROM users WHERE id = auth.uid()));

-- wellness_scores: elder reads their own; family reads their linked elder's.
CREATE POLICY "wellness_scores_elder_read"  ON wellness_scores FOR SELECT
  USING (elder_id = auth.uid());
CREATE POLICY "wellness_scores_family_read" ON wellness_scores FOR SELECT
  USING (elder_id = (SELECT elder_id FROM users WHERE id = auth.uid()));

-- alerts: family member owns all operations on their alerts.
CREATE POLICY "alerts_family_all" ON alerts FOR ALL
  USING (family_id = auth.uid());

-- alert_reads: each user manages only their own read receipts.
CREATE POLICY "alert_reads_own" ON alert_reads FOR ALL
  USING (user_id = auth.uid());

-- ============================================================
-- REALTIME
-- Enable Postgres logical replication on the alerts table so
-- the family dashboard receives live pushes without polling.
-- ============================================================
ALTER PUBLICATION supabase_realtime ADD TABLE alerts;

-- ============================================================
-- RESEARCH EXPORT FUNCTION
-- Called by research/pilot_setup.py with the service-role key.
-- Participant IDs are MD5-hashed UUIDs — no PII in the output.
-- ============================================================
CREATE OR REPLACE FUNCTION export_research_data()
RETURNS TABLE (
  participant_id             text,
  date                       date,
  mood_score                 real,
  gds3_score                 real,
  entertainment_min          real,
  social_min                 real,
  total_screen_min           real,
  call_count                 integer,
  call_duration_min          real,
  first_unlock_hour          real,
  wellness_prediction        integer,
  wellness_confidence        real,
  wellness_label             text,
  anomaly_flag               integer,
  consecutive_anomalous_days integer,
  gds15_score_week0          integer,
  gds15_score_week4          integer,
  gds15_score_week8          integer
)
LANGUAGE sql
SECURITY DEFINER
AS $$
  SELECT
    md5(ds.elder_id::text)                        AS participant_id,
    ds.date,
    ds.mood_score,
    ds.gds3_score,
    ds.entertainment_min,
    ds.social_min,
    ds.total_screen_min,
    ds.call_count,
    ds.call_duration_min,
    ds.first_unlock_hour,
    ws.prediction                                 AS wellness_prediction,
    ws.confidence                                 AS wellness_confidence,
    ws.label::text                                AS wellness_label,
    CASE WHEN ws.prediction = -1 THEN 1 ELSE 0 END AS anomaly_flag,
    COALESCE(ws.consecutive_anomalous_days, 0)    AS consecutive_anomalous_days,
    g0.total_score                                AS gds15_score_week0,
    g4.total_score                                AS gds15_score_week4,
    g8.total_score                                AS gds15_score_week8
  FROM daily_signals ds
  LEFT JOIN wellness_scores ws
    ON  ws.elder_id = ds.elder_id AND ws.date = ds.date
  LEFT JOIN gds15_ground_truth g0
    ON  g0.elder_id = ds.elder_id AND g0.week_number = 0
  LEFT JOIN gds15_ground_truth g4
    ON  g4.elder_id = ds.elder_id AND g4.week_number = 4
  LEFT JOIN gds15_ground_truth g8
    ON  g8.elder_id = ds.elder_id AND g8.week_number = 8
  ORDER BY ds.elder_id, ds.date;
$$;
