import test from "node:test";
import assert from "node:assert/strict";
import { createHmac, timingSafeEqual } from "node:crypto";
import { execFileSync } from "node:child_process";
import { inflateSync } from "node:zlib";
import ts from "typescript";

const source = await (await import("node:fs/promises")).readFile(
  new URL("../src/agora.ts", import.meta.url),
  "utf8"
);
const compiled = ts.transpileModule(source, {
  compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext }
}).outputText;
const { buildAgoraCameraToken } = await import(
  `data:text/javascript;base64,${Buffer.from(compiled).toString("base64")}`
);

function readU16(buffer, state) {
  const value = buffer.readUInt16LE(state.offset);
  state.offset += 2;
  return value;
}
function readU32(buffer, state) {
  const value = buffer.readUInt32LE(state.offset);
  state.offset += 4;
  return value;
}
function readBytes(buffer, state) {
  const length = readU16(buffer, state);
  const value = buffer.subarray(state.offset, state.offset + length);
  assert.equal(value.length, length, "truncated length-prefixed field");
  state.offset += length;
  return value;
}
function readString(buffer, state) {
  return readBytes(buffer, state).toString("utf8");
}
function hmac(key, message) {
  return createHmac("sha256", key).update(message).digest();
}
function u32le(value) {
  const result = Buffer.alloc(4);
  result.writeUInt32LE(value >>> 0);
  return result;
}

test("Worker emits an Agora AccessToken2 token compatible with Agora's official layout", async () => {
  const appId = "0123456789abcdef0123456789abcdef";
  const appCertificate = "abcdef0123456789abcdef0123456789";
  const channel = "promagh-agora-12345678";
  const uid = 1002;

  const token = await buildAgoraCameraToken(
    { slot: 1, appId, appCertificate },
    channel,
    uid
  );

  assert.ok(token.startsWith("007"), "AccessToken2 version prefix");
  const decoded = inflateSync(Buffer.from(token.slice(3), "base64"));
  const state = { offset: 0 };
  const signature = readBytes(decoded, state);
  const signingInfoStart = state.offset;

  assert.equal(readString(decoded, state), appId);
  const issueTs = readU32(decoded, state);
  const tokenExpire = readU32(decoded, state);
  const salt = readU32(decoded, state);
  assert.equal(tokenExpire, 3600);

  assert.equal(readU16(decoded, state), 1, "one RTC service");
  assert.equal(readU16(decoded, state), 1, "RTC service type");

  assert.equal(readU16(decoded, state), 4, "four RTC privileges");
  const privileges = new Map();
  for (let i = 0; i < 4; i++) {
    privileges.set(readU16(decoded, state), readU32(decoded, state));
  }
  assert.deepEqual([...privileges.keys()], [1, 2, 3, 4]);
  for (const expiry of privileges.values()) assert.equal(expiry, 3600);

  assert.equal(readString(decoded, state), channel);
  assert.equal(readString(decoded, state), String(uid));
  assert.equal(state.offset, decoded.length, "no unexpected trailing token bytes");

  const signingInfo = decoded.subarray(signingInfoStart);
  // Match Agora's official AccessToken2.getSign(): timestamp then salt are HMAC keys.
  const signing = hmac(
    u32le(salt),
    hmac(u32le(issueTs), Buffer.from(appCertificate, "utf8"))
  );
  const expectedSignature = hmac(signing, signingInfo);
  assert.equal(signature.length, expectedSignature.length);
  assert.ok(timingSafeEqual(signature, expectedSignature), "HMAC signature must verify");

  const officialClasspath = process.env.AGORA_OFFICIAL_CLASSPATH;
  assert.ok(officialClasspath, "official Agora Java verifier must be compiled before this test");
  const officialResult = execFileSync("java", [
    "-cp", officialClasspath,
    "io.agora.media.OfficialTokenVerifier",
    token,
    appCertificate,
    channel,
    String(uid)
  ], { encoding: "utf8" });
  assert.match(officialResult, /Official Agora AccessToken2 parser and signature verification: PASS/);
});
