-- Fuwa Picks (community lists) MVP schema. Contract: docs/community/api-contract.md.
CREATE TABLE IF NOT EXISTS community_lists (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  slug TEXT NOT NULL,
  title VARCHAR(80) NOT NULL,
  description VARCHAR(500) NOT NULL DEFAULT '',
  category TEXT NOT NULL,
  visibility TEXT NOT NULL DEFAULT 'public' CHECK (visibility IN ('private', 'unlisted', 'public')),
  status TEXT NOT NULL DEFAULT 'published' CHECK (status IN ('published', 'hidden')),
  version INTEGER NOT NULL DEFAULT 1 CHECK (version >= 1),
  client_ref VARCHAR(80),
  like_count INTEGER NOT NULL DEFAULT 0 CHECK (like_count >= 0),
  save_count INTEGER NOT NULL DEFAULT 0 CHECK (save_count >= 0),
  published_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_community_lists_slug ON community_lists (slug);
CREATE UNIQUE INDEX IF NOT EXISTS uq_community_lists_client_ref
  ON community_lists (owner_id, client_ref) WHERE client_ref IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_community_lists_discovery_new
  ON community_lists (visibility, status, published_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_community_lists_discovery_saved
  ON community_lists (visibility, status, save_count DESC, published_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_community_lists_discovery_category
  ON community_lists (visibility, status, category, published_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_community_lists_owner
  ON community_lists (owner_id, updated_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS community_list_items (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  list_id UUID NOT NULL REFERENCES community_lists(id) ON DELETE CASCADE,
  media_type TEXT NOT NULL CHECK (media_type IN ('anime', 'manga', 'novel')),
  canonical_key TEXT NOT NULL,
  title_snapshot VARCHAR(200) NOT NULL,
  source_key VARCHAR(80),
  source_id VARCHAR(80),
  poster_url TEXT,
  note VARCHAR(240),
  position INTEGER NOT NULL CHECK (position >= 0),
  UNIQUE (list_id, canonical_key),
  UNIQUE (list_id, position)
);

CREATE INDEX IF NOT EXISTS idx_community_list_items_list ON community_list_items (list_id, position);

CREATE TABLE IF NOT EXISTS community_list_likes (
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  list_id UUID NOT NULL REFERENCES community_lists(id) ON DELETE CASCADE,
  liked_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, list_id)
);

CREATE INDEX IF NOT EXISTS idx_community_list_likes_list ON community_list_likes (list_id);

CREATE TABLE IF NOT EXISTS community_list_saves (
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  list_id UUID NOT NULL REFERENCES community_lists(id) ON DELETE CASCADE,
  saved_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, list_id)
);

CREATE INDEX IF NOT EXISTS idx_community_list_saves_list ON community_list_saves (list_id);

CREATE TABLE IF NOT EXISTS community_reports (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  reporter_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  target_type TEXT NOT NULL CHECK (target_type IN ('list', 'profile')),
  target_id UUID NOT NULL,
  reason TEXT NOT NULL CHECK (reason IN ('spam', 'harassment', 'inappropriate', 'misleading', 'copyright', 'other')),
  note VARCHAR(500),
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'reviewed', 'resolved', 'dismissed')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  resolved_at TIMESTAMPTZ,
  resolved_by UUID REFERENCES users(id) ON DELETE SET NULL,
  resolution_note VARCHAR(500),
  UNIQUE (reporter_id, target_type, target_id)
);

CREATE INDEX IF NOT EXISTS idx_community_reports_target ON community_reports (target_type, target_id);
CREATE INDEX IF NOT EXISTS idx_community_reports_status ON community_reports (status, created_at DESC, id DESC);
