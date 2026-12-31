-- Agora Live Camera credentials and health are isolated from LiveKit tables.
CREATE TABLE IF NOT EXISTS agora_live_camera_configs (
  owner_uid TEXT NOT NULL,
  slot INTEGER NOT NULL CHECK (slot BETWEEN 1 AND 15),
  encrypted_config TEXT NOT NULL,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (owner_uid, slot)
);

CREATE TABLE IF NOT EXISTS agora_live_camera_health (
  owner_uid TEXT NOT NULL,
  slot INTEGER NOT NULL CHECK (slot BETWEEN 1 AND 15),
  status TEXT NOT NULL DEFAULT 'unknown'
    CHECK (status IN ('unknown', 'ready', 'active', 'invalid_credentials', 'quota_exhausted')),
  last_join_at TEXT,
  last_error TEXT,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (owner_uid, slot)
);
