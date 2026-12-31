export interface AgoraCameraConfig {
  slot: number;
  appId: string;
  appCertificate: string;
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

async function getKey(encryptionKey: string): Promise<CryptoKey> {
  if (!encryptionKey) throw new Error("config_encryption_not_configured");
  const raw = decodeBase64(encryptionKey);
  if (raw.length !== 32) throw new Error("invalid_config_encryption_key");
  return crypto.subtle.importKey("raw", toArrayBuffer(raw), "AES-GCM", false, ["encrypt", "decrypt"]);
}

export async function encryptAgoraConfig(encryptionKey: string, config: AgoraCameraConfig): Promise<string> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await getKey(encryptionKey);
  const plain = new TextEncoder().encode(JSON.stringify(config));
  const cipher = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv: toArrayBuffer(iv) },
    key,
    toArrayBuffer(plain)
  );
  return JSON.stringify({ iv: encodeBase64(iv), data: encodeBase64(new Uint8Array(cipher)) });
}

export async function decryptAgoraConfig(encryptionKey: string, encrypted: string): Promise<AgoraCameraConfig> {
  const envelope = JSON.parse(encrypted) as { iv: string; data: string };
  const plain = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: toArrayBuffer(decodeBase64(envelope.iv)) },
    await getKey(encryptionKey),
    toArrayBuffer(decodeBase64(envelope.data))
  );
  const config = JSON.parse(new TextDecoder().decode(plain)) as AgoraCameraConfig;
  if (!config || !/^([0-9a-f]{32})$/i.test(config.appId) ||
      !/^([0-9a-f]{32})$/i.test(config.appCertificate) || config.slot < 1 || config.slot > 15) {
    throw new Error("invalid_agora_credentials");
  }
  return config;
}

function uint16(value: number): Uint8Array {
  const bytes = new Uint8Array(2);
  new DataView(bytes.buffer).setUint16(0, value, true);
  return bytes;
}

function uint32(value: number): Uint8Array {
  const bytes = new Uint8Array(4);
  new DataView(bytes.buffer).setUint32(0, value >>> 0, true);
  return bytes;
}

function concat(...parts: Uint8Array[]): Uint8Array {
  const length = parts.reduce((sum, part) => sum + part.length, 0);
  const result = new Uint8Array(length);
  let offset = 0;
  for (const part of parts) {
    result.set(part, offset);
    offset += part.length;
  }
  return result;
}

function packedString(value: string | Uint8Array): Uint8Array {
  const bytes = typeof value === "string" ? new TextEncoder().encode(value) : value;
  if (bytes.length > 0xffff) throw new Error("agora_token_field_too_long");
  return concat(uint16(bytes.length), bytes);
}

async function hmac(keyBytes: Uint8Array, message: Uint8Array): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey(
    "raw",
    toArrayBuffer(keyBytes),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  return new Uint8Array(await crypto.subtle.sign("HMAC", key, toArrayBuffer(message)));
}

async function deflate(bytes: Uint8Array): Promise<Uint8Array> {
  const stream = new Blob([toArrayBuffer(bytes)]).stream().pipeThrough(new CompressionStream("deflate"));
  return new Uint8Array(await new Response(stream).arrayBuffer());
}

export async function buildAgoraCameraToken(
  config: AgoraCameraConfig,
  channel: string,
  uid: number,
  allowedPrivileges: readonly (1 | 2 | 3 | 4)[] = [1, 2, 3, 4]
): Promise<string> {
  if (!/^[0-9a-f]{32}$/i.test(config.appId) ||
      !/^[0-9a-f]{32}$/i.test(config.appCertificate) ||
      !channel || new TextEncoder().encode(channel).length >= 64 ||
      !Number.isInteger(uid) || uid < 1 || uid > 0xffffffff) {
    throw new Error("invalid_agora_token_parameters");
  }

  // Agora AccessToken2 (Token007), matching Agora's official RtcTokenBuilder2
  // layout. Callers may restrict privileges to the minimum required by each role.
  const tokenLifetime = 3600;
  const privilegeLifetime = 3600;
  const issueTs = Math.floor(Date.now() / 1000);
  const salt = crypto.getRandomValues(new Uint32Array(1))[0] % 99999999 + 1;

  let signing = await hmac(uint32(issueTs), new TextEncoder().encode(config.appCertificate));
  signing = await hmac(uint32(salt), signing);

  const uniquePrivileges = [...new Set(allowedPrivileges)];
  if (uniquePrivileges.length === 0 || !uniquePrivileges.includes(1)) {
    throw new Error("agora_token_join_privilege_required");
  }
  const privileges = concat(
    uint16(uniquePrivileges.length),
    ...uniquePrivileges.map(privilege => concat(uint16(privilege), uint32(privilegeLifetime)))
  );
  const rtcService = concat(
    uint16(1),
    privileges,
    packedString(channel),
    packedString(String(uid))
  );
  const signingInfo = concat(
    packedString(config.appId),
    uint32(issueTs),
    uint32(tokenLifetime),
    uint32(salt),
    uint16(1),
    rtcService
  );

  const signature = await hmac(signing, signingInfo);
  const compressed = await deflate(concat(packedString(signature), signingInfo));
  return "007" + encodeBase64(compressed);
}
