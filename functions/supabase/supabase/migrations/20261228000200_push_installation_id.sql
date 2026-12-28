-- The phone that Firebase rings for a session. It is stored on the session, so that signing out,
-- suspending the account or an expired session also stops the ringing.
ALTER TABLE agap.hosted_sessions ADD COLUMN push_installation_id TEXT;
