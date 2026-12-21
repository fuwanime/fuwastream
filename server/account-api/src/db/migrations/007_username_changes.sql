-- Last username change; the auth routes use it to enforce a 7-day cooldown between renames.
ALTER TABLE users ADD COLUMN IF NOT EXISTS username_changed_at TIMESTAMPTZ;
