# Promagh & nmaX Remote Camera

## Production Worker

Worker name: `promagh-nmax-token`

Production endpoint:

`https://promagh-nmax-token.4anwaribrahim.workers.dev/`

Editing this repository does not change the deployed Worker or Cloudflare settings. Production deployment is a separate, manually confirmed action. Do not deploy until the Worker typecheck and production configuration review have passed.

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
  "excludedServerSlots": []
}
```

The role is `parent` or `child`; the feature is `camera`, `audio`, `screen`, or `media`. The response contains `serverUrl`, `serverSlot`, `participantToken`, `room`, and `feature`. Android clients can request another configured slot after a LiveKit connection fails.

The Worker verifies Firebase identity and pairing before issuing a token. Parent participants are subscribe-only for camera/audio/screen sessions; Child participants publish media. Media sessions use their dedicated room and grants.

## LiveKit server configuration

The current app and Worker support **five server slots (1–5)**. The Parent app provides configuration rows for those five slots. Empty slots are skipped during server selection and failover.

Server configurations entered and saved through the app are stored per owner in the D1 table `livekit_server_configs`. The Worker encrypts each configuration with AES-256-GCM before writing it to D1. The Cloudflare Worker secret `LIVEKIT_CONFIG_ENCRYPTION_KEY` must be Base64-encoded data that decodes to exactly 32 bytes. Keep this secret stable: changing it without re-encrypting existing D1 records makes those saved records unreadable.

### Cloudflare runtime settings

The production Worker uses these runtime names:

| Type | Name | Purpose |
|---|---|---|
| Variable | `FIREBASE_PROJECT_ID` | Firebase project ID (`promagh`) |
| Variable | `LIVEKIT_1_URL` | General Server 1 URL / fallback |
| Secret | `LIVEKIT_1_KEY` | Server 1 API key / fallback |
| Secret | `LIVEKIT_1_SECRET` | Server 1 API secret / fallback |
| Secret | `LIVEKIT_CONFIG_ENCRYPTION_KEY` | AES-GCM encryption key for D1 records |
| D1 binding | `LIVEKIT_CONFIG_DB` | `promagh-livekit-config` database |

The `LIVEKIT_1_*` runtime values are a fallback for Server 1 when that owner has not saved a Server 1 record in the app. A saved D1 configuration takes precedence. Do not put API keys, API secrets, or the encryption key in Git or an APK.

The D1 migration currently permits slot values 1–15 as a schema superset, but the current Android UI and Worker selection/status endpoints intentionally support slots 1–5. Do not configure slots 6–15 until both app and Worker support are expanded together.

## D1 migration

The migration creates `livekit_server_configs` with `CREATE TABLE IF NOT EXISTS`, a per-owner/per-slot primary key, and encrypted configuration storage. It does not drop or clear existing records. Apply migrations only through the reviewed production workflow.

## Deployment safety

Workflow: `.github/workflows/deploy-cloudflare-worker.yml`

- Default source: `feature/promagh-home-soft-hyperos`.
- The workflow requires the exact input `confirm_production=DEPLOY`.
- It runs Worker typecheck before applying remote D1 migrations and deploying.
- It removes any repository-defined `LIVEKIT_1_URL` from the deployment copy and keeps Dashboard-managed variables, so a stale repository URL cannot overwrite the production URL.
- The workflow uses the GitHub secrets `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`.

A successful typecheck/deployment does not prove end-to-end streaming. Validate Parent and Child on physical devices after an explicitly approved production deployment.

## Agora Camera configuration

Agora Camera uses the same Worker endpoint but a separate `agora_token` action and an independent Agora RTC token path. Agora credentials are configured only in the Cloudflare Dashboard; neither Android APK contains an App ID or App Certificate.

| Type | Name | Purpose |
|---|---|---|
| Variable | `AGORA_APP_ID` | Agora project App ID returned to an authorized Parent or Child with its token |
| Secret | `AGORA_APP_CERTIFICATE` | Matching Agora App Certificate used only by the Worker to sign AccessToken2 |

Set both values from the same Agora project. To switch projects, update the App ID variable and App Certificate secret together. Parent and Child obtain the App ID from the authenticated Worker response, validate it, and pass it to the Agora SDK. No APK rebuild is needed for an Agora project change.

Never put the App Certificate in Git, Gradle, Android resources, or an APK. Configuring these values in Cloudflare and deploying the Worker are separate steps; editing this repository does not change production settings.
