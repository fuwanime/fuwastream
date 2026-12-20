-- Public Trakteer leaderboard: the creator row (unit price, goal) and every tip seen in the public support history.
-- Filled by the background sync in src/lib/trakteerSync.ts; the app only reads through GET /api/v1/donate/leaderboard.
CREATE TABLE IF NOT EXISTS trakteer_creator (
  id INTEGER PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  creator_id TEXT NOT NULL,
  username TEXT NOT NULL,
  name TEXT NOT NULL,
  avatar TEXT,
  unit_name TEXT NOT NULL,
  unit_price INTEGER NOT NULL,
  unit_icon TEXT,
  goal_title TEXT,
  goal_target INTEGER,
  goal_collected INTEGER,
  history_complete BOOLEAN NOT NULL DEFAULT FALSE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS trakteer_supports (
  id TEXT PRIMARY KEY,
  supporter_name TEXT NOT NULL,
  is_anonym BOOLEAN NOT NULL DEFAULT FALSE,
  quantity INTEGER NOT NULL,
  unit_name TEXT NOT NULL,
  unit_price INTEGER NOT NULL,
  message TEXT,
  created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS trakteer_supports_created_at_idx ON trakteer_supports (created_at DESC);
