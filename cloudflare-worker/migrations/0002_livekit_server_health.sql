CREATE TABLE IF NOT EXISTS livekit_server_health (
  owner_uid TEXT NOT NULL,
  slot INTEGER NOT NULL CHECK (slot BETWEEN 1 AND 15),
  status TEXT CHECK (status IS NULL OR status IN ('quota_exhausted', 'pending_test')),
  probe_failures INTEGER NOT NULL DEFAULT 0,
  last_probe_status TEXT NOT NULL DEFAULT 'unknown',
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (owner_uid, slot)
);
