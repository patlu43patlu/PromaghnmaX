/**
 * Minimal Agora AccessToken2 (Token007) RTC builder for Cloudflare Workers.
 *
 * Binary layout and signing sequence follow AgoraIO/Tools:
 * DynamicKey/AgoraDynamicKey/nodejs/src/AccessToken2.js.
 * Uses Web Crypto and CompressionStream so no Node.js compatibility shim is required.
 */
const encoder = new TextEncoder();

function toArrayBuffer(value: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(value.byteLength);
  copy.set(value);
  return copy.buffer;
}

function concatBytes(...parts: Uint8Array[]): Uint8Array {
  const size = parts.reduce((sum, part) => sum + part.length, 0);
  const out = new Uint8Array(size);
  let offset = 0;
  for (const part of parts) {
    out.set(part, offset);
    offset += part.length;
  }
  return out;
}

function uint16(value: number): Uint8Array {
  const out = new Uint8Array(2);
  new DataView(out.buffer).setUint16(0, value, true);
  return out;
}

function uint32(value: number): Uint8Array {
  const out = new Uint8Array(4);
  new DataView(out.buffer).setUint32(0, value, true);
  return out;
}

function bytes(value: Uint8Array): Uint8Array {
  if (value.length > 0xffff) throw new Error("agora_token_field_too_long");
  return concatBytes(uint16(value.length), value);
}

function string(value: string): Uint8Array {
  return bytes(encoder.encode(value));
}

function base64(value: Uint8Array): string {
  let binary = "";
  for (let offset = 0; offset < value.length; offset += 0x8000) {
    binary += String.fromCharCode(...value.subarray(offset, Math.min(offset + 0x8000, value.length)));
  }
  return btoa(binary);
}

async function hmacSha256(keyBytes: Uint8Array, message: Uint8Array): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey(
    "raw", toArrayBuffer(keyBytes), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]
  );
  return new Uint8Array(await crypto.subtle.sign("HMAC", key, toArrayBuffer(message)));
}

async function deflate(value: Uint8Array): Promise<Uint8Array> {
  const stream = new CompressionStream("deflate");
  const writer = stream.writable.getWriter();
  await writer.write(toArrayBuffer(value));
  await writer.close();
  return new Uint8Array(await new Response(stream.readable).arrayBuffer());
}

function isAgoraUuid(value: string): boolean {
  return /^[0-9a-fA-F]{32}$/.test(value);
}

/**
 * Creates an RTC AccessToken2 for a numeric UID.
 * Parent receives join-only privilege; Child receives video-publish privilege only.
 */
export async function buildAgoraRtcToken(
  appId: string,
  appCertificate: string,
  channel: string,
  uid: number,
  canPublishVideo: boolean,
  ttlSeconds = 3600
): Promise<string> {
  if (!isAgoraUuid(appId) || !isAgoraUuid(appCertificate)) {
    throw new Error("agora_credentials_not_configured");
  }
  if (!channel || encoder.encode(channel).length > 64 || !/^[0-9A-Za-z !#$%&()+\-:;<=.>?@[\]^_`{|}~,]+$/.test(channel)) {
    throw new Error("invalid_agora_channel");
  }
  if (!Number.isInteger(uid) || uid < 1 || uid > 0xffffffff) {
    throw new Error("invalid_agora_uid");
  }
  if (!Number.isInteger(ttlSeconds) || ttlSeconds < 60 || ttlSeconds > 86400) {
    throw new Error("invalid_agora_token_ttl");
  }

  const issueTs = Math.floor(Date.now() / 1000);
  const saltBytes = crypto.getRandomValues(new Uint8Array(4));
  const salt = (new DataView(saltBytes.buffer).getUint32(0, true) % 99999999) + 1;
  const privilegeExpiry = ttlSeconds;

  // Match Agora's official AccessToken2 order: HMAC(key=issueTs, message=certificate),
  // then HMAC(key=salt, message=the first digest).
  const signing1 = await hmacSha256(uint32(issueTs), encoder.encode(appCertificate));
  const signingKey = await hmacSha256(uint32(salt), signing1);

  // RTC privileges: 1=join, 2=publish audio, 3=publish video, 4=publish data.
  // Agora Camera is video-only: never grant microphone or data publishing.
  const privileges = canPublishVideo ? [1, 3] : [1];
  const privilegeMap = concatBytes(
    uint16(privileges.length),
    ...privileges.flatMap(privilege => [uint16(privilege), uint32(privilegeExpiry)])
  );
  const rtcService = concatBytes(
    uint16(1), // RTC service type
    privilegeMap,
    string(channel),
    string(String(uid))
  );

  const signingInfo = concatBytes(
    string(appId),
    uint32(issueTs),
    uint32(ttlSeconds),
    uint32(salt),
    uint16(1), // one service
    rtcService
  );
  const signature = await hmacSha256(signingKey, signingInfo);
  const tokenContent = concatBytes(bytes(signature), signingInfo);
  const compressed = await deflate(tokenContent);
  return "007" + base64(compressed);
}

/** Stable non-zero 32-bit UID derived from a Firebase UID and role. */
export async function agoraUid(firebaseUid: string, role: "parent" | "child"): Promise<number> {
  const digest = new Uint8Array(await crypto.subtle.digest(
    "SHA-256", toArrayBuffer(encoder.encode("promagh-agora:" + role + ":" + firebaseUid))
  ));
  const value = new DataView(digest.buffer, digest.byteOffset, digest.byteLength).getUint32(0, false) & 0x7fffffff;
  return value === 0 ? 1 : value;
}
