CREATE TABLE IF NOT EXISTS livekit_server_configs (
  owner_uid TEXT NOT NULL,
  slot INTEGER NOT NULL CHECK (slot BETWEEN 1 AND 15),
  encrypted_config TEXT NOT NULL,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (owner_uid, slot)
);
