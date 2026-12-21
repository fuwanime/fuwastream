-- Comments are now hard-deleted; purge any placeholders left from the old soft-delete behavior.
DELETE FROM comments WHERE deleted_at IS NOT NULL;
