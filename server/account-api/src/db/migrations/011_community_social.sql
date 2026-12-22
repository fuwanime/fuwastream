-- Fuwa Social (M4) + moderation/share analytics support. Contract: docs/community/api-contract.md.

-- Privacy-friendly daily share-page visit counters (no PII, no per-visitor rows).
CREATE TABLE IF NOT EXISTS community_share_visits (
  list_id UUID NOT NULL REFERENCES community_lists(id) ON DELETE CASCADE,
  day DATE NOT NULL,
  visits INTEGER NOT NULL DEFAULT 0 CHECK (visits >= 0),
  PRIMARY KEY (list_id, day)
);
CREATE INDEX IF NOT EXISTS idx_community_share_visits_day ON community_share_visits (day);

-- Explicit public profile settings (every field defaults to safe, opt-out-able values).
CREATE TABLE IF NOT EXISTS community_profiles (
  user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  bio VARCHAR(200) NOT NULL DEFAULT '',
  is_public BOOLEAN NOT NULL DEFAULT true,
  show_followers BOOLEAN NOT NULL DEFAULT true,
  show_activity BOOLEAN NOT NULL DEFAULT true,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Follow relationships (no self-follow).
CREATE TABLE IF NOT EXISTS user_follows (
  follower_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  following_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (follower_id, following_id),
  CHECK (follower_id <> following_id)
);
CREATE INDEX IF NOT EXISTS idx_user_follows_following ON user_follows (following_id, created_at DESC);

-- Explicit community activity events; only opt-in/explicit actions are recorded here.
CREATE TABLE IF NOT EXISTS community_activities (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  actor_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  type TEXT NOT NULL CHECK (type IN ('published_collection', 'liked_collection', 'followed_user')),
  target_list_id UUID REFERENCES community_lists(id) ON DELETE CASCADE,
  target_user_id UUID REFERENCES users(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_community_activities_actor ON community_activities (actor_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_community_activities_time ON community_activities (created_at DESC, id DESC);
