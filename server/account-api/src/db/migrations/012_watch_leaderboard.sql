CREATE TABLE IF NOT EXISTS user_watch_totals (
  user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  -- Milliseconds watched across every recorded day. Written by the leaderboard endpoint from
  -- sync_records, so it stays consistent with what the device shows.
  total_watch_ms BIGINT NOT NULL DEFAULT 0,
  -- Longest run of consecutive local days with at least 10 minutes watched, at any point in time.
  best_streak INT NOT NULL DEFAULT 0,
  -- Streak still alive right now (ending today or yesterday).
  current_streak INT NOT NULL DEFAULT 0,
  -- Last local day (epoch day) that counted towards a streak; used to keep current_streak honest.
  streak_last_day INT,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Both leaderboards read one column each, so both get an index.
CREATE INDEX IF NOT EXISTS idx_user_watch_totals_time ON user_watch_totals(total_watch_ms DESC);
CREATE INDEX IF NOT EXISTS idx_user_watch_totals_streak ON user_watch_totals(best_streak DESC);

-- Opt-out: a user can appear in the community leaderboards without exposing their watch time
-- anywhere else. Default on, because the leaderboard is the point.
ALTER TABLE users ADD COLUMN IF NOT EXISTS leaderboard_opt_out BOOLEAN NOT NULL DEFAULT false;
