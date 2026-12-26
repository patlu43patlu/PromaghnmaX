import { AccessToken } from "livekit-server-sdk";
import { createRemoteJWKSet, jwtVerify } from "jose";
import { agoraUid, buildAgoraRtcToken } from "./agora-token";

interface Env {
  FIREBASE_PROJECT_ID: string;
  LIVEKIT_CONFIG_DB: D1Database;
  LIVEKIT_CONFIG_ENCRYPTION_KEY: string;
  AGORA_APP_ID?: string;
  AGORA_APP_CERTIFICATE?: string;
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

async function isLiveKitServerActive(server: LiveKitServer): Promise<boolean> {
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
      signal: AbortSignal.timeout(2_500)
    });
    return response.ok;
  } catch {
    return false;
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

    let body: { action?: string; url?: string; apiKey?: string; apiSecret?: string; slot?: number; pairingCode?: string; role?: string; sessionId?: string; feature?: string; excludedServerSlots?: unknown; preferredServerSlot?: unknown };
    try {
      body = await request.json() as typeof body;
    } catch {
      return json({ error: "invalid_json" }, 400);
    }

    if (body.action === "save_server_config" || body.action === "get_server_status") {
      if (claims.firebase?.sign_in_provider !== "google.com") return json({ error: "owner_google_account_required" }, 403);
      const memberUrl = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/familyUsers/${claims.sub}`;
      const memberResponse = await fetch(memberUrl, { headers: { authorization: `Bearer ${match[1]}` } });
      if (memberResponse.ok) return json({ error: "family_owner_only" }, 403);
      if (memberResponse.status !== 404 && !memberResponse.ok) return json({ error: "owner_verification_failed" }, 403);

      if (body.action === "get_server_status") {
        const statuses: Array<{ slot: number; status: string; url?: string }> = [];
        for (let slot = 1; slot <= 5; slot++) {
          const stored = await env.LIVEKIT_CONFIG_DB.prepare(
            "SELECT encrypted_config FROM livekit_server_configs WHERE owner_uid = ? AND slot = ?"
          ).bind(claims.sub, slot).first<{ encrypted_config: string }>();
          let server: LiveKitServer | null = null;
          if (stored?.encrypted_config) {
            try { server = await decryptConfig(env, stored.encrypted_config); }
            catch {
              statuses.push({ slot, status: "inactive" });
              continue;
            }
          } else {
            server = getEnvironmentServer(env, slot);
          }
          if (!server) {
            statuses.push({ slot, status: "not_configured" });
            continue;
          }
          const active = await isLiveKitServerActive(server);
          statuses.push({ slot, status: active ? "active" : "inactive", url: server.url });
        }
        return json({ statuses });
      }

      const slot = body.slot ?? 1;
      const url = body.url?.trim() ?? "";
      const apiKey = body.apiKey?.trim() ?? "";
      const apiSecret = body.apiSecret?.trim() ?? "";
      if (!Number.isInteger(slot) || slot < 1 || slot > 5 || !/^wss:\/\/[a-z0-9.-]+(?::\d+)?$/i.test(url) ||
          !apiKey || apiKey.length > 256 || !apiSecret || apiSecret.length > 512) {
        return json({ error: "invalid_server_config" }, 400);
      }
      try {
        const encrypted = await encryptConfig(env, { slot, url, apiKey, apiSecret });
        await env.LIVEKIT_CONFIG_DB.prepare(
          "INSERT INTO livekit_server_configs (owner_uid, slot, encrypted_config, updated_at) VALUES (?, ?, ?, CURRENT_TIMESTAMP) ON CONFLICT(owner_uid, slot) DO UPDATE SET encrypted_config = excluded.encrypted_config, updated_at = CURRENT_TIMESTAMP"
        ).bind(claims.sub, slot, encrypted).run();
        return json({ saved: true, slot });
      } catch {
        return json({ error: "server_config_save_failed" }, 500);
      }
    }

    const code = body.pairingCode ?? "";
    const role = body.role ?? "";
    const feature = body.feature ?? "";
    const isAgoraTokenRequest = body.action === "agora_token";
    if (!/^\d{8}$/.test(code) || !["parent", "child"].includes(role) ||
        (!isAgoraTokenRequest && !["camera", "audio", "screen", "media"].includes(feature))) {
      return json({ error: "invalid_request" }, 400);
    }

    const provider = claims.firebase?.sign_in_provider ?? "";
    if ((role === "parent" && provider !== "google.com") ||
        (role === "child" && provider !== "anonymous")) {
      return json({ error: "role_not_allowed" }, 403);
    }

    const documentUrl = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/pairingCodes/${code}`;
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

    if (isAgoraTokenRequest) {
      const sessionId = body.sessionId ?? "";
      const activeSessionId = stringField(fields, "agoraCameraSessionId");
      const initiatorUid = stringField(fields, "agoraCameraInitiatorUid");
      const command = stringField(fields, "agoraCameraCommand");
      const heartbeatValue = fields.agoraCameraHeartbeatAt?.timestampValue ?? fields.agoraCameraCommandAt?.timestampValue;
      const heartbeatAt = typeof heartbeatValue === "string" ? Date.parse(heartbeatValue) : 0;
      const heartbeatAge = Date.now() - heartbeatAt;
      if (!/^[0-9a-fA-F-]{36}$/.test(sessionId) || command !== "start" ||
          !activeSessionId || activeSessionId !== sessionId || !initiatorUid ||
          !Number.isFinite(heartbeatAt) || heartbeatAge < 0 || heartbeatAge > 45_000) {
        return json({ error: "agora_session_not_active" }, 409);
      }
      if (role === "parent" && initiatorUid !== claims.sub) {
        return json({ error: "agora_session_owner_mismatch" }, 403);
      }
      const appId = String(env.AGORA_APP_ID ?? "").trim();
      const appCertificate = String(env.AGORA_APP_CERTIFICATE ?? "").trim();
      if (!appId || !appCertificate) return json({ error: "agora_token_service_not_configured" }, 503);
      const channel = "promagh-agora-" + code + "-" + sessionId;
      try {
        const uid = await agoraUid(claims.sub, role as "parent" | "child");
        const token = await buildAgoraRtcToken(appId, appCertificate, channel, uid, role === "child", 3600);
        if (!token) return json({ error: "agora_token_generation_failed" }, 500);
        return json({ appId, token, channel, uid, expiresIn: 3600, role });
      } catch (error) {
        const reason = error instanceof Error ? error.message : "agora_token_generation_failed";
        return json({ error: reason }, 500);
      }
    }

    const excluded = new Set<number>();
    if (Array.isArray(body.excludedServerSlots)) {
      for (const slot of body.excludedServerSlots) {
        if (typeof slot === "number" && Number.isInteger(slot) && slot >= 1 && slot <= 5) {
          excluded.add(slot);
        }
      }
    }

    // Parent may nominate the exact server it has already joined. Child token
    // requests honor that slot first so both devices enter the same LiveKit room
    // on the same LiveKit cluster before the Child publishes camera media.
    const preferredSlot =
      typeof body.preferredServerSlot === "number" &&
      Number.isInteger(body.preferredServerSlot) &&
      body.preferredServerSlot >= 1 &&
      body.preferredServerSlot <= 5
        ? body.preferredServerSlot
        : 0;

    let selectedServer: LiveKitServer | null = null;
    if (preferredSlot > 0 && !excluded.has(preferredSlot)) {
      const candidate = await getLiveKitServer(env, preferredSlot, parentUid);
      if (candidate && await isLiveKitServerActive(candidate)) selectedServer = candidate;
    }
    for (let slot = 1; !selectedServer && slot <= 5; slot++) {
      if (excluded.has(slot)) continue;
      const candidate = await getLiveKitServer(env, slot, parentUid);
      if (candidate && await isLiveKitServerActive(candidate)) {
        selectedServer = candidate;
        break;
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

    return json({
      serverUrl: selectedServer.url,
      serverSlot: selectedServer.slot,
      participantToken: await token.toJwt(),
      room,
      feature
    });
  }
};
