import { AccessToken } from "livekit-server-sdk";
import { createRemoteJWKSet, jwtVerify } from "jose";

interface Env {
  FIREBASE_PROJECT_ID: string;
  LIVEKIT_CONFIG_DB: D1Database;
  LIVEKIT_CONFIG_ENCRYPTION_KEY: string;
  [key: string]: any;
}

interface LiveKitServer {
  slot: number;
  url: string;
  apiKey: string;
  apiSecret: string;
}

function getEnvironmentServer(env: Env, slot: number): LiveKitServer | null {
  const prefix = `LIVEKIT_${slot}`;
  const url = env[`${prefix}_URL`]?.trim() ?? "";
  const apiKey = env[`${prefix}_KEY`]?.trim() ?? "";
  const apiSecret = env[`${prefix}_SECRET`]?.trim() ?? "";
  if (!url || !apiKey || !apiSecret) return null;
  return { slot, url, apiKey, apiSecret };
}

function decodeBase64(value: string): Uint8Array {
  const binary = atob(value);
  return Uint8Array.from(binary, char => char.charCodeAt(0));
}
function toArrayBuffer(value: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(value.byteLength);
  copy.set(value);
  return copy.buffer;
}
function encodeBase64(value: Uint8Array): string {
  let binary = "";
  for (const byte of value) binary += String.fromCharCode(byte);
  return btoa(binary);
}
async function encryptionKey(env: Env): Promise<CryptoKey> {
  if (!env.LIVEKIT_CONFIG_ENCRYPTION_KEY) throw new Error("config_encryption_not_configured");
  const raw = decodeBase64(env.LIVEKIT_CONFIG_ENCRYPTION_KEY);
  if (raw.length !== 32) throw new Error("invalid_config_encryption_key");
  return crypto.subtle.importKey("raw", toArrayBuffer(raw), "AES-GCM", false, ["encrypt", "decrypt"]);
}
async function encryptConfig(env: Env, config: LiveKitServer): Promise<string> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await encryptionKey(env);
  const data = new TextEncoder().encode(JSON.stringify(config));
  const cipher = await crypto.subtle.encrypt({ name: "AES-GCM", iv: toArrayBuffer(iv) }, key, toArrayBuffer(data));
  return JSON.stringify({ iv: encodeBase64(iv), data: encodeBase64(new Uint8Array(cipher)) });
}
async function decryptConfig(env: Env, encrypted: string): Promise<LiveKitServer> {
  const envelope = JSON.parse(encrypted) as { iv: string; data: string };
  const plain = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: toArrayBuffer(decodeBase64(envelope.iv)) },
    await encryptionKey(env),
    toArrayBuffer(decodeBase64(envelope.data))
  );
  return JSON.parse(new TextDecoder().decode(plain)) as LiveKitServer;
}
async function isQuotaExhausted(env: Env, ownerUid: string, slot: number): Promise<boolean> {
  const row = await env.LIVEKIT_CONFIG_DB.prepare(
    "SELECT status FROM livekit_server_health WHERE owner_uid = ? AND slot = ?"
  ).bind(ownerUid, slot).first<{ status: string }>();
  return row?.status === "quota_exhausted";
}

async function getLiveKitServer(env: Env, slot: number, ownerUid: string): Promise<LiveKitServer | null> {
  const row = await env.LIVEKIT_CONFIG_DB.prepare(
    "SELECT encrypted_config FROM livekit_server_configs WHERE owner_uid = ? AND slot = ?"
  ).bind(ownerUid, slot).first<{ encrypted_config: string }>();
  if (row?.encrypted_config) {
    try { return await decryptConfig(env, row.encrypted_config); }
    catch { return null; }
  }
  // Existing Cloudflare variables remain a temporary fallback until the owner saves
  // the configuration in the app; they are never returned to the client.
  return getEnvironmentServer(env, slot);
}

type LiveKitProbeStatus = "active" | "dead" | "unknown";

async function probeLiveKitServer(server: LiveKitServer): Promise<LiveKitProbeStatus> {
  try {
    const probe = new AccessToken(server.apiKey, server.apiSecret, {
      identity: `promagh-health-${server.slot}`,
      ttl: "30s"
    });
    probe.addGrant({ roomList: true });
    const probeToken = await probe.toJwt();
    const apiUrl = server.url.replace(/^wss:/i, "https:").replace(/\/$/, "");
    const response = await fetch(`${apiUrl}/twirp/livekit.RoomService/ListRooms`, {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${probeToken}`,
        "Content-Type": "application/json"
      },
      body: "{}",
      signal: AbortSignal.timeout(2_000)
    });
    if (response.ok) return "active";
    // Authentication/configuration errors do not prove that the server is dead.
    if (response.status === 401 || response.status === 403 || response.status === 429 ||
        (response.status >= 400 && response.status < 500)) return "unknown";
    return response.status >= 500 ? "dead" : "unknown";
  } catch (error) {
    // A probe timeout can be caused by temporary congestion, so do not call it dead.
    if (error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError")) {
      return "unknown";
    }
    // Fetch-level network failures (DNS/refused connection/TLS failure) mean the
    // endpoint could not be reached from Cloudflare.
    return error instanceof TypeError ? "dead" : "unknown";
  }
}

interface FirebaseClaims {
  sub: string;
  firebase?: { sign_in_provider?: string };
}

const firebaseKeys = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com")
);

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
  });
}

function stringField(fields: Record<string, any>, key: string): string {
  return typeof fields[key]?.stringValue === "string" ? fields[key].stringValue : "";
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method !== "POST") return json({ error: "method_not_allowed" }, 405);

    const authorization = request.headers.get("authorization") ?? "";
    const match = authorization.match(/^Bearer\s+(.+)$/i);
    if (!match) return json({ error: "missing_firebase_token" }, 401);

    let claims: FirebaseClaims;
    try {
      const verified = await jwtVerify(match[1], firebaseKeys, {
        issuer: `https://securetoken.google.com/${env.FIREBASE_PROJECT_ID}`,
        audience: env.FIREBASE_PROJECT_ID
      });
      claims = verified.payload as FirebaseClaims;
      if (!claims.sub) return json({ error: "invalid_firebase_identity" }, 401);
    } catch {
      return json({ error: "invalid_firebase_token" }, 401);
    }

    let body: { action?: string; url?: string; apiKey?: string; apiSecret?: string; slot?: number; status?: string; pairingCode?: string; role?: string; feature?: string; excludedServerSlots?: unknown; preferredServerSlot?: unknown; serverSlotStart?: unknown; serverSlotEnd?: unknown };
    try {
      body = await request.json() as typeof body;
    } catch {
      return json({ error: "invalid_json" }, 400);
    }

    if (body.action === "save_server_config" || body.action === "get_server_status" || body.action === "reset_server_status" ||
        body.action === "probe_server" || body.action === "report_probe_status") {
      if (claims.firebase?.sign_in_provider !== "google.com") return json({ error: "owner_google_account_required" }, 403);
      const memberUrl = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/familyUsers/${claims.sub}`;
      const memberResponse = await fetch(memberUrl, { headers: { authorization: `Bearer ${match[1]}` } });
      if (memberResponse.ok) return json({ error: "family_owner_only" }, 403);
      if (memberResponse.status !== 404 && !memberResponse.ok) return json({ error: "owner_verification_failed" }, 403);

      if (body.action === "reset_server_status") {
        const slot = body.slot;
        if (!Number.isInteger(slot) || Number(slot) < 1 || Number(slot) > 15) {
          return json({ error: "invalid_server_slot" }, 400);
        }
        await env.LIVEKIT_CONFIG_DB.prepare(
          "INSERT INTO livekit_server_health (owner_uid, slot, status, probe_failures, last_probe_status, updated_at) VALUES (?, ?, 'pending_test', 0, 'unknown', CURRENT_TIMESTAMP) ON CONFLICT(owner_uid, slot) DO UPDATE SET status = 'pending_test', probe_failures = 0, last_probe_status = 'unknown', updated_at = CURRENT_TIMESTAMP"
        ).bind(claims.sub, Number(slot)).run();
        return json({ reset: true, slot: Number(slot), status: "pending_test" });
      }

      // Uji koneksi: token untuk satu room uji sementara. Aplikasi terhubung beberapa
      // detik lalu memutus, sehingga kuota menit yang habis terlihat tanpa sesi live.
      // Room ini tidak dipakai sesi nyata dan tidak mengirim perintah ke Child.
      if (body.action === "probe_server") {
        const slot = body.slot;
        if (!Number.isInteger(slot) || Number(slot) < 1 || Number(slot) > 15) {
          return json({ error: "invalid_server_slot" }, 400);
        }
        const server = await getLiveKitServer(env, Number(slot), claims.sub);
        if (!server) return json({ error: "server_not_configured", serverSlot: Number(slot) }, 404);
        const probeRoom = `promagh-probe-${claims.sub}-${Number(slot)}`;
        const probeToken = new AccessToken(server.apiKey, server.apiSecret, {
          identity: `probe-${claims.sub}-${crypto.randomUUID()}`,
          ttl: "2m"
        });
        probeToken.addGrant({
          roomJoin: true,
          room: probeRoom,
          canPublish: false,
          canPublishData: false,
          canSubscribe: false
        });
        return json({
          serverUrl: server.url,
          serverSlot: server.slot,
          participantToken: await probeToken.toJwt(),
          room: probeRoom,
          feature: "probe"
        });
      }

      // Hasil uji dari aplikasi: active menghapus penanda kuota, quota_exhausted memasangnya.
      if (body.action === "report_probe_status") {
        const slot = body.slot;
        const reportedStatus = body.status;
        if (!Number.isInteger(slot) || Number(slot) < 1 || Number(slot) > 15 ||
            (reportedStatus !== "active" && reportedStatus !== "quota_exhausted")) {
          return json({ error: "invalid_probe_status" }, 400);
        }
        if (reportedStatus === "quota_exhausted") {
          await env.LIVEKIT_CONFIG_DB.prepare(
            "INSERT INTO livekit_server_health (owner_uid, slot, status, updated_at) VALUES (?, ?, 'quota_exhausted', CURRENT_TIMESTAMP) ON CONFLICT(owner_uid, slot) DO UPDATE SET status = 'quota_exhausted', updated_at = CURRENT_TIMESTAMP"
          ).bind(claims.sub, Number(slot)).run();
        } else {
          await env.LIVEKIT_CONFIG_DB.prepare(
            "DELETE FROM livekit_server_health WHERE owner_uid = ? AND slot = ?"
          ).bind(claims.sub, Number(slot)).run();
        }
        return json({ saved: true, slot: Number(slot), status: reportedStatus });
      }

      if (body.action === "get_server_status") {
        // Probe all 15 slots concurrently. Each probe already has a 2-second
        // deadline, so a slow endpoint no longer serializes the entire status scan.
        // Promise.all preserves slot order in the response.
        const statuses = await Promise.all(
          Array.from({ length: 15 }, async (_, index): Promise<{ slot: number; status: string; url?: string }> => {
            const slot = index + 1;
            const stored = await env.LIVEKIT_CONFIG_DB.prepare(
              "SELECT encrypted_config FROM livekit_server_configs WHERE owner_uid = ? AND slot = ?"
            ).bind(claims.sub, slot).first<{ encrypted_config: string }>();
            let server: LiveKitServer | null = null;
            if (stored?.encrypted_config) {
              try { server = await decryptConfig(env, stored.encrypted_config); }
              catch { return { slot, status: "unknown" }; }
            } else {
              server = getEnvironmentServer(env, slot);
            }
            if (!server) return { slot, status: "not_configured" };

            const previous = await env.LIVEKIT_CONFIG_DB.prepare(
              "SELECT status, probe_failures FROM livekit_server_health WHERE owner_uid = ? AND slot = ?"
            ).bind(claims.sub, slot).first<{ status: string | null; probe_failures: number }>();

            // A confirmed quota exhaustion is an admission failure, not a health-probe
            // failure. Keep it unavailable until an explicit reset or a successful
            // fresh connection report clears the marker. ListRooms can still succeed
            // after the WebRTC participant-minute allowance has been exhausted.
            if (previous?.status === "quota_exhausted") {
              return { slot, status: "quota_exhausted", url: server.url };
            }

            const probeStatus = await probeLiveKitServer(server);
            const probeFailures = probeStatus === "dead"
              ? (previous?.probe_failures ?? 0) + 1
              : 0;
            await env.LIVEKIT_CONFIG_DB.prepare(
              "INSERT INTO livekit_server_health (owner_uid, slot, status, probe_failures, last_probe_status, updated_at) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP) ON CONFLICT(owner_uid, slot) DO UPDATE SET status = excluded.status, probe_failures = excluded.probe_failures, last_probe_status = excluded.last_probe_status, updated_at = CURRENT_TIMESTAMP"
            ).bind(
              claims.sub,
              slot,
              previous?.status === "quota_exhausted"
                ? "quota_exhausted"
                : previous?.status === "pending_test"
                  ? "pending_test"
                  : null,
              probeFailures,
              probeStatus
            ).run();
            const resolvedStatus = probeStatus === "dead"
              ? (probeFailures >= 2 ? "dead" : "unknown")
              : probeStatus === "unknown"
                ? "unknown"
                : previous?.status === "quota_exhausted"
                  ? "quota_exhausted"
                  : previous?.status === "pending_test"
                    ? "unknown"
                    : "active";
            return { slot, status: resolvedStatus, url: server.url };
          })
        );
        return json({ statuses });
      }

      const slot = body.slot ?? 1;
      const url = body.url?.trim() ?? "";
      const apiKey = body.apiKey?.trim() ?? "";
      const apiSecret = body.apiSecret?.trim() ?? "";
      if (!Number.isInteger(slot) || slot < 1 || slot > 15 || !/^wss:\/\/[a-z0-9.-]+(?::\d+)?$/i.test(url) ||
          !apiKey || apiKey.length > 256 || !apiSecret || apiSecret.length > 512) {
        return json({ error: "invalid_server_config" }, 400);
      }
      try {
        const encrypted = await encryptConfig(env, { slot, url, apiKey, apiSecret });
        await env.LIVEKIT_CONFIG_DB.prepare(
          "INSERT INTO livekit_server_configs (owner_uid, slot, encrypted_config, updated_at) VALUES (?, ?, ?, CURRENT_TIMESTAMP) ON CONFLICT(owner_uid, slot) DO UPDATE SET encrypted_config = excluded.encrypted_config, updated_at = CURRENT_TIMESTAMP"
        ).bind(claims.sub, slot, encrypted).run();
        // A newly saved endpoint/credential set must be tested from a clean state.
        // Do not carry a quota marker or dead-probe streak from the previous config.
        await env.LIVEKIT_CONFIG_DB.prepare(
          "DELETE FROM livekit_server_health WHERE owner_uid = ? AND slot = ?"
        ).bind(claims.sub, slot).run();
        return json({ saved: true, slot });
      } catch {
        return json({ error: "server_config_save_failed" }, 500);
      }
    }

    const code = body.pairingCode ?? "";
    const role = body.role ?? "";
    const feature = body.feature ?? "";
    if (!/^\d{8}$/.test(code) || !["parent", "child"].includes(role) ||
        !["camera", "audio", "screen", "media"].includes(feature)) {
      return json({ error: "invalid_request" }, 400);
    }

    const provider = claims.firebase?.sign_in_provider ?? "";
    if ((role === "parent" && provider !== "google.com") ||
        (role === "child" && provider !== "anonymous")) {
      return json({ error: "role_not_allowed" }, 403);
    }

    const documentUrl = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/pairingCodes/${code}?mask.fieldPaths=parentUid&mask.fieldPaths=childUid&mask.fieldPaths=status&mask.fieldPaths=isLocked`;
    const documentResponse = await fetch(documentUrl, {
      headers: { authorization: `Bearer ${match[1]}` }
    });
    if (!documentResponse.ok) return json({ error: "pairing_not_found_or_forbidden" }, 403);

    const document = await documentResponse.json() as { fields?: Record<string, any> };
    const fields = document.fields ?? {};
    const parentUid = stringField(fields, "parentUid");
    const childUid = stringField(fields, "childUid");
    const status = stringField(fields, "status");
    if (status !== "connected" || !parentUid || !childUid) {
      return json({ error: "device_not_connected" }, 409);
    }

    if (role === "child" && childUid !== claims.sub) {
      return json({ error: "child_identity_mismatch" }, 403);
    }
    if (role === "parent") {
      let authorized = parentUid === claims.sub;
      if (!authorized) {
        const memberUrl = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/familyUsers/${claims.sub}`;
        const memberResponse = await fetch(memberUrl, {
          headers: { authorization: `Bearer ${match[1]}` }
        });
        if (memberResponse.ok) {
          const member = await memberResponse.json() as { fields?: Record<string, any> };
          authorized = stringField(member.fields ?? {}, "ownerUid") === parentUid;
        }
      }
      if (fields.isLocked?.booleanValue === true && parentUid !== claims.sub) {
        return json({ error: "parent_device_locked" }, 403);
      }
      if (!authorized) {
        return json({ error: "parent_uid_mismatch" }, 403);
      }
    }

    if (body.action === "report_server_status") {
      const slot = body.slot;
      const reportedStatus = body.status;
      if (!Number.isInteger(slot) || Number(slot) < 1 || Number(slot) > 15 ||
          (reportedStatus !== "active" && reportedStatus !== "quota_exhausted")) {
        return json({ error: "invalid_server_status_report" }, 400);
      }
      if (reportedStatus === "quota_exhausted") {
        await env.LIVEKIT_CONFIG_DB.prepare(
          "INSERT INTO livekit_server_health (owner_uid, slot, status, updated_at) VALUES (?, ?, 'quota_exhausted', CURRENT_TIMESTAMP) ON CONFLICT(owner_uid, slot) DO UPDATE SET status = 'quota_exhausted', updated_at = CURRENT_TIMESTAMP"
        ).bind(parentUid, Number(slot)).run();
      } else {
        await env.LIVEKIT_CONFIG_DB.prepare(
          "DELETE FROM livekit_server_health WHERE owner_uid = ? AND slot = ?"
        ).bind(parentUid, Number(slot)).run();
      }
      return json({ saved: true, slot: Number(slot), status: reportedStatus });
    }

    const excluded = new Set<number>();
    if (Array.isArray(body.excludedServerSlots)) {
      for (const slot of body.excludedServerSlots) {
        if (typeof slot === "number" && Number.isInteger(slot) && slot >= 1 && slot <= 15) {
          excluded.add(slot);
        }
      }
    }

    const preferredSlot =
      typeof body.preferredServerSlot === "number" &&
      Number.isInteger(body.preferredServerSlot) &&
      body.preferredServerSlot >= 1 &&
      body.preferredServerSlot <= 15
        ? body.preferredServerSlot
        : 0;
    const serverSlotStart =
      typeof body.serverSlotStart === "number" &&
      Number.isInteger(body.serverSlotStart) &&
      body.serverSlotStart >= 1 &&
      body.serverSlotStart <= 15
        ? body.serverSlotStart
        : 1;
    const serverSlotEnd =
      typeof body.serverSlotEnd === "number" &&
      Number.isInteger(body.serverSlotEnd) &&
      body.serverSlotEnd >= serverSlotStart &&
      body.serverSlotEnd <= 15
        ? body.serverSlotEnd
        : 15;

    const isSlotInRange = (slot: number) =>
      slot >= serverSlotStart && slot <= serverSlotEnd;
    const probeConfiguredServer = async (slot: number): Promise<LiveKitServer | null> => {
      if (!isSlotInRange(slot) || excluded.has(slot) ||
          await isQuotaExhausted(env, parentUid, slot)) {
        return null;
      }
      const candidate = await getLiveKitServer(env, slot, parentUid);
      if (!candidate || await probeLiveKitServer(candidate) !== "active") return null;
      return candidate;
    };

    let selectedServer: LiveKitServer | null = null;

    if (feature === "camera" && role === "parent") {
      // Promagh is the sole selector for Live Camera. It tests the preferred
      // slot first, then scans the remaining allowed slots for a healthy server.
      const candidates = [
        ...(preferredSlot > 0 ? [preferredSlot] : []),
        ...Array.from(
          { length: serverSlotEnd - serverSlotStart + 1 },
          (_, index) => serverSlotStart + index
        )
      ];
      const visited = new Set<number>();
      for (const slot of candidates) {
        if (visited.has(slot)) continue;
        visited.add(slot);
        selectedServer = await probeConfiguredServer(slot);
        if (selectedServer) break;
      }
    } else if (feature === "camera" && role === "child") {
      // nmaX is a follower. It must request the exact slot selected by Promagh;
      // it may not probe, scan, or silently move to another LiveKit server.
      if (preferredSlot < 1 || !isSlotInRange(preferredSlot)) {
        return json({ error: "parent_selected_server_required" }, 409);
      }
      if (excluded.has(preferredSlot)) {
        return json({
          error: "parent_selected_server_excluded",
          serverSlot: preferredSlot
        }, 409);
      }
      if (await isQuotaExhausted(env, parentUid, preferredSlot)) {
        return json({
          error: "preferred_livekit_server_quota_exhausted",
          serverSlot: preferredSlot
        }, 503);
      }
      selectedServer = await getLiveKitServer(env, preferredSlot, parentUid);
      if (!selectedServer) {
        return json({
          error: "parent_selected_server_not_configured",
          serverSlot: preferredSlot
        }, 503);
      }
    } else {
      // Screen, Audio, and Media keep their existing preferred-slot/failover
      // behavior, while sharing the same 15-slot bounds and quota protection.
      if (preferredSlot > 0) {
        selectedServer = await probeConfiguredServer(preferredSlot);
      }
      for (let slot = serverSlotStart; !selectedServer && slot <= serverSlotEnd; slot++) {
        selectedServer = await probeConfiguredServer(slot);
      }
    }

    if (!selectedServer) {
      return json({ error: "no_livekit_server_available" }, 503);
    }

    // Standalone one-way audio must never share the camera or screen room.
    const room = feature === "audio" ? `promagh-${code}-audio` : feature === "media" ? `promagh-${code}-media` : `promagh-${code}`;
    const identity = feature === "audio"
      ? `${role}-audio-${claims.sub}`
      : feature === "media"
        ? `${role}-media-${claims.sub}`
        : feature === "screen"
          ? `${role}-screen-${claims.sub}`
          : `${role}-${claims.sub}`;
    const token = new AccessToken(selectedServer.apiKey, selectedServer.apiSecret, {
      identity,
      ttl: "5m"
    });
    token.addGrant({
      roomJoin: true,
      room,
      canPublish: feature === "media" ? false : role === "child",
      canPublishData: feature === "media" ? true : role === "child",
      canSubscribe: feature === "media" ? role === "child" : role === "parent"
    });

    const participantToken = await token.toJwt();
    return json({
      // Worker time is authoritative for cross-device START expiry checks.
      // It is generated after token creation and returned with every session token.
      serverTimeMs: Date.now(),
      serverUrl: selectedServer.url,
      serverSlot: selectedServer.slot,
      participantToken,
      room,
      feature
    });
  }
};
