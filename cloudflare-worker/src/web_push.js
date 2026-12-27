// Pure Web Crypto Web Push sender (RFC 8291 aes128gcm + RFC 8292 VAPID ES256)
// Zero external dependencies — compatible with Cloudflare Workers runtime and Node 20+.

const textEncoder = new TextEncoder();

export function toBase64Url(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let bin = "";
  for (let i = 0; i < arr.length; i++) bin += String.fromCharCode(arr[i]);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function fromBase64Url(str) {
  const clean = String(str || "").trim();
  const padded = clean.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((clean.length + 3) % 4);
  const bin = atob(padded);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function concatBytes(...chunks) {
  let total = 0;
  for (const c of chunks) total += c.length;
  const out = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) {
    out.set(c, offset);
    offset += c.length;
  }
  return out;
}

async function hmacSha256(keyBytes, dataBytes) {
  const key = await crypto.subtle.importKey(
    "raw",
    keyBytes,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, dataBytes);
  return new Uint8Array(sig);
}

async function hkdfExtract(salt, ikm) {
  const effSalt = salt && salt.length ? salt : new Uint8Array(32);
  return hmacSha256(effSalt, ikm);
}

async function hkdfExpand(prk, info, length) {
  if (length > 32) throw new Error("HKDF expand length > 32 not needed here");
  const t1 = await hmacSha256(prk, concatBytes(info, new Uint8Array([1])));
  return t1.slice(0, length);
}

export function isValidPushEndpoint(rawUrl) {
  const s = String(rawUrl || "").trim();
  if (s.length < 20 || s.length > 2048) return false;
  let u;
  try {
    u = new URL(s);
  } catch {
    return false;
  }
  if (u.protocol !== "https:") return false;
  if (u.username || u.password) return false;
  if (u.port && u.port !== "443") return false;
  const host = u.hostname.toLowerCase();
  if (!host || host === "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return false;
  if (host.includes(":") || host.startsWith("[")) return false; // reject IPv6 literals
  if (/^\d{1,3}(\.\d{1,3}){3}$/.test(host)) return false; // reject IPv4 literals
  return host.includes(".");
}

export function isValidSubscriptionKeys(p256dh, auth) {
  try {
    const pub = fromBase64Url(p256dh);
    const authBytes = fromBase64Url(auth);
    return pub.length === 65 && pub[0] === 0x04 && authBytes.length >= 16 && authBytes.length <= 32;
  } catch {
    return false;
  }
}

export async function generateVapidKeyPair() {
  const kp = await crypto.subtle.generateKey(
    { name: "ECDSA", namedCurve: "P-256" },
    true,
    ["sign", "verify"]
  );
  const rawPub = new Uint8Array(await crypto.subtle.exportKey("raw", kp.publicKey));
  const privateJwk = await crypto.subtle.exportKey("jwk", kp.privateKey);
  return {
    publicKey: toBase64Url(rawPub),
    privateJwk: JSON.stringify(privateJwk)
  };
}

export async function buildVapidAuthHeader(endpoint, publicKeyB64u, privateJwkStr, subject = "mailto:admin@zager.app") {
  const origin = new URL(endpoint).origin;
  const headerB64 = toBase64Url(textEncoder.encode(JSON.stringify({ typ: "JWT", alg: "ES256" })));
  const payloadB64 = toBase64Url(textEncoder.encode(JSON.stringify({
    aud: origin,
    exp: Math.floor(Date.now() / 1000) + 12 * 3600,
    sub: subject
  })));
  const signingInput = textEncoder.encode(`${headerB64}.${payloadB64}`);
  const jwk = typeof privateJwkStr === "string" ? JSON.parse(privateJwkStr) : privateJwkStr;
  const key = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "ECDSA", namedCurve: "P-256" },
    false,
    ["sign"]
  );
  const sig = new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, signingInput));
  const jwt = `${headerB64}.${payloadB64}.${toBase64Url(sig)}`;
  return `vapid t=${jwt}, k=${publicKeyB64u}`;
}

export async function encryptWebPushPayload(plaintextBytes, p256dhB64u, authB64u) {
  const uaPublic = fromBase64Url(p256dhB64u);
  const authSecret = fromBase64Url(authB64u);
  if (uaPublic.length !== 65 || uaPublic[0] !== 0x04) {
    throw new Error("Invalid subscriber p256dh key");
  }

  const uaKey = await crypto.subtle.importKey(
    "raw",
    uaPublic,
    { name: "ECDH", namedCurve: "P-256" },
    false,
    []
  );
  const asKeyPair = await crypto.subtle.generateKey(
    { name: "ECDH", namedCurve: "P-256" },
    true,
    ["deriveBits"]
  );
  const asPublic = new Uint8Array(await crypto.subtle.exportKey("raw", asKeyPair.publicKey));
  const sharedSecret = new Uint8Array(
    await crypto.subtle.deriveBits({ name: "ECDH", public: uaKey }, asKeyPair.privateKey, 256)
  );

  // RFC 8291 §3.4 key derivation
  const prkKey = await hkdfExtract(authSecret, sharedSecret);
  const keyInfo = concatBytes(textEncoder.encode("WebPush: info\0"), uaPublic, asPublic);
  const ikm = await hkdfExpand(prkKey, keyInfo, 32);

  // RFC 8188 content encryption key & nonce
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const prk = await hkdfExtract(salt, ikm);
  const cek = await hkdfExpand(prk, textEncoder.encode("Content-Encoding: aes128gcm\0"), 16);
  const nonce = await hkdfExpand(prk, textEncoder.encode("Content-Encoding: nonce\0"), 12);

  // RFC 8188 single-record padding: payload || 0x02 (last record delimiter)
  const padded = concatBytes(plaintextBytes, new Uint8Array([0x02]));
  const aesKey = await crypto.subtle.importKey("raw", cek, { name: "AES-GCM" }, false, ["encrypt"]);
  const ciphertext = new Uint8Array(
    await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, tagLength: 128 }, aesKey, padded)
  );

  // Header: salt (16) || rs (4 BE = 4096) || idlen (1 = 65) || asPublic (65)
  const header = new Uint8Array(16 + 4 + 1 + asPublic.length);
  header.set(salt, 0);
  const rs = 4096;
  header[16] = (rs >>> 24) & 0xff;
  header[17] = (rs >>> 16) & 0xff;
  header[18] = (rs >>> 8) & 0xff;
  header[19] = rs & 0xff;
  header[20] = asPublic.length;
  header.set(asPublic, 21);

  return { body: concatBytes(header, ciphertext), salt, asPublic };
}

export async function sendWebPushMessage(sub, payloadObj, vapidConfig, ttlSeconds = 86400) {
  if (!sub?.endpoint || !isValidPushEndpoint(sub.endpoint)) {
    return { ok: false, status: 400, gone: true };
  }
  const rawPayload = textEncoder.encode(JSON.stringify(payloadObj || {}));
  // Web Push max payload is ~4096 bytes (leave margin for header + padding + tag)
  const safePayload = rawPayload.length > 3500
    ? textEncoder.encode(JSON.stringify({ ...payloadObj, body: String(payloadObj?.body || "").slice(0, 220) }))
    : rawPayload;

  const { body } = await encryptWebPushPayload(safePayload, sub.p256dh, sub.auth);
  const authHeader = await buildVapidAuthHeader(
    sub.endpoint,
    vapidConfig.publicKey,
    vapidConfig.privateJwk,
    vapidConfig.subject || "mailto:admin@zager.app"
  );

  const response = await fetch(sub.endpoint, {
    method: "POST",
    headers: {
      "Authorization": authHeader,
      "Content-Type": "application/octet-stream",
      "Content-Encoding": "aes128gcm",
      "TTL": String(Math.max(0, Math.min(2419200, Math.floor(ttlSeconds)))),
      "Urgency": ttlSeconds <= 120 ? "high" : "normal"
    },
    body
  });
  return {
    ok: response.ok,
    status: response.status,
    gone: response.status === 404 || response.status === 410
  };
}
