# Promagh & nmaX LiveKit Worker

## Production Worker

- Worker: `promagh-nmax-token`
- Endpoint: `https://promagh-nmax-token.4anwaribrahim.workers.dev/`
- Production source branch: `main` in `motu57/promaghnmaxV2`

This repository branch is the Worker source of truth. Android APK sources and builds are maintained separately. Editing this repository does not build or update either APK.

Do not deploy from the Android/home branch. Production deployment is available only from `main`, requires the workflow input `confirm_production=DEPLOY`, runs TypeScript checks, verifies the Cloudflare/D1 configuration, checks and applies pending D1 migrations, and then deploys the Worker.

## Android request contract

Both Android apps send a POST request to `/` with a Firebase ID token:

```http
POST /
Authorization: Bearer FIREBASE_ID_TOKEN
Content-Type: application/json

{
  "pairingCode": "12345678",
  "role": "parent",
  "feature": "camera",
  "excludedServerSlots": [],
  "preferredServerSlot": 0
}
```

The role is `parent` or `child`; the feature is `camera`, `audio`, `screen`, or `media`. The response contains `serverUrl`, `serverSlot`, `participantToken`, `room`, and `feature`.

## Live Camera server and room authority

- Promagh (Parent) selects the LiveKit server. The Worker checks the preferred slot first and then checks the configured slots within the requested 1–15 range, skipping excluded and quota-exhausted slots.
- The Worker derives the camera room from the paired device code. Promagh receives that room and selected server slot first.
- nmaX (Child) must present the exact `preferredServerSlot` selected by Promagh. The Worker issues a token only for that slot; it never scans or silently selects another server for Child camera sessions.
- If the selected slot is unavailable, nmaX must wait for Promagh to select and communicate another slot. Both devices therefore follow the same server and room.
- Parent participants are subscribe-only; Child participants are publish-only for camera/screen sessions.

Other features (Screen, Audio, and Media) retain their existing Worker-managed preferred-slot and failover behavior.

## Fifteen LiveKit slots

The Worker supports slots 1 through 15. Each slot uses:

| Slot | URL | API key | API secret |
|---|---|---|---|
| 1–15 | `LIVEKIT_N_URL` | `LIVEKIT_N_KEY` | `LIVEKIT_N_SECRET` |

Replace `N` with the slot number. A slot is available only when its URL, API key, and API secret are configured for the same LiveKit project. Keep API keys and API secrets in Cloudflare Worker secrets; never commit them to GitHub or include them in an APK.

The URL variables and credentials are managed in the Cloudflare Dashboard. `wrangler.toml` uses `keep_vars = true` and deliberately does not define `LIVEKIT_1_URL`, so deployment does not replace the Dashboard-managed URL. Do not put LiveKit credentials in this repository.

## D1 configuration and migrations

The Worker uses the existing D1 database `promagh-livekit-config` through binding `LIVEKIT_CONFIG_DB`.

- `0001_livekit_server_configs.sql`: encrypted per-owner configuration for slots 1–15.
- `0002_livekit_server_health.sql`: server health, probe failure, and quota-exhaustion state for slots 1–15.

The production workflow checks the configured binding/database identity, lists the remote migration state, applies only pending migrations, lists the state again, and deploys only if all preceding steps succeed. Both migrations are idempotent and use `CREATE TABLE IF NOT EXISTS`.

The Worker stores server credentials encrypted in D1. Do not delete or recreate the production D1 database as part of routine deployment.
