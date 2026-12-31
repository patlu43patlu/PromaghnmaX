-- Parent-selected Screen Mirror server routing is stored here, not in Firestore.
-- Sessions expire after ten minutes and are scoped to the owner + pairing code.
CREATE TABLE IF NOT EXISTS agora_screen_mirror_sessions (
  owner_uid TEXT NOT NULL,
  pairing_code TEXT NOT NULL,
  child_uid TEXT NOT NULL,
  slot INTEGER NOT NULL CHECK (slot BETWEEN 1 AND 15),
  session_id TEXT NOT NULL,
  expires_at INTEGER NOT NULL,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (owner_uid, pairing_code)
);

CREATE INDEX IF NOT EXISTS idx_agora_screen_mirror_sessions_expiry
  ON agora_screen_mirror_sessions (expires_at);
