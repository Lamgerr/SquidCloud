/** Pure WebAuthn assertion verifier, shared by the edge function and tests. */

type Credential = {
  id?: string;
  response?: {
    clientDataJSON?: string;
    authenticatorData?: string;
    signature?: string;
  };
};

export type VerifyAssertionInput = {
  credential: Credential;
  challenge: string;
  origin: string;
  /** Extra accepted origins (Android: android:apk-key-hash:<cert>). */
  allowedOrigins?: string[];
  publicKeyJwk: JsonWebKey;
  rpIdHash?: Uint8Array;
};

function originAllowed(clientOrigin: string | undefined, input: { origin: string; allowedOrigins?: string[] }): boolean {
  if (!clientOrigin) return false;
  if (clientOrigin === input.origin) return true;
  return input.allowedOrigins?.includes(clientOrigin) ?? false;
}

function containsBytes(haystack: Uint8Array, needle: number[]): boolean {
  outer: for (let i = 0; i + needle.length <= haystack.length; i++) {
    for (let j = 0; j < needle.length; j++) if (haystack[i + j] !== needle[j]) continue outer;
    return true;
  }
  return false;
}

/** Minimal CBOR reader for the COSE_Key inside attested credential data. */
function readCborValue(buf: Uint8Array, pos: { i: number }): unknown {
  if (pos.i >= buf.length) return null;
  const initial = buf[pos.i++];
  const major = initial >> 5;
  const info = initial & 0x1f;
  const arg = (): number => {
    if (info < 24) return info;
    if (info === 24) return buf[pos.i++];
    if (info === 25) { const v = (buf[pos.i] << 8) | buf[pos.i + 1]; pos.i += 2; return v; }
    if (info === 26) { const v = ((buf[pos.i] << 24) | (buf[pos.i + 1] << 16) | (buf[pos.i + 2] << 8) | buf[pos.i + 3]) >>> 0; pos.i += 4; return v; }
    if (info === 27) { let v = 0; for (let k = 0; k < 4; k++) v = v * 256 + buf[pos.i++]; return v; }
    return -1;
  };
  switch (major) {
    case 0: return arg();
    case 1: return -1 - arg();
    case 2: case 3: {
      const len = arg();
      if (len < 0) return null;
      const slice = buf.slice(pos.i, pos.i + len);
      pos.i += len;
      return major === 2 ? slice : new TextDecoder().decode(slice);
    }
    case 4: {
      const len = arg();
      const arr: unknown[] = [];
      for (let k = 0; k < len; k++) arr.push(readCborValue(buf, pos));
      return arr;
    }
    case 5: {
      const len = arg();
      const map = new Map<unknown, unknown>();
      for (let k = 0; k < len; k++) {
        const key = readCborValue(buf, pos);
        map.set(key, readCborValue(buf, pos));
      }
      return map;
    }
    default: return null;
  }
}

/** EC COSE key (x/y/crv) from attested credential data, or null. */
function extractCoseEcKey(authData: Uint8Array): { x: Uint8Array; y: Uint8Array; crv: number } | null {
  if ((authData[32] & 0x40) === 0) return null;
  let pos = 37 + 16;
  if (pos + 2 > authData.length) return null;
  const credLen = (authData[pos] << 8) | authData[pos + 1];
  pos += 2 + credLen;
  if (pos >= authData.length) return null;
  const cursor = { i: pos };
  const cose = readCborValue(authData, cursor);
  if (!(cose instanceof Map)) return null;
  const x = cose.get(-2);
  const y = cose.get(-3);
  const crv = cose.get(-1);
  if (!(x instanceof Uint8Array) || !(y instanceof Uint8Array) || typeof crv !== "number") return null;
  return { x, y, crv };
}

function bytesEqual(a: Uint8Array, b: Uint8Array): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}

function fromBase64Url(value: string): Uint8Array {
  const padded = value.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((value.length + 3) % 4);
  const raw = atob(padded);
  return Uint8Array.from(raw, ch => ch.charCodeAt(0));
}

function concat(a: Uint8Array, b: Uint8Array): Uint8Array {
  const out = new Uint8Array(a.length + b.length);
  for (let i = 0; i < a.length; i++) out[i] = a[i];
  for (let i = 0; i < b.length; i++) out[a.length + i] = b[i];
  return out;
}

/** WebAuthn authenticators emit ASN.1 DER ECDSA signatures; WebCrypto wants
 *  P1363 (fixed-width r||s). Convert DER when present, returning null for
 *  anything malformed so the caller can fall back to P1363. */
export function derToP1363(der: Uint8Array, coordinateBytes: number): Uint8Array | null {
  try {
    if (der.length < 8 || der[0] !== 0x30) return null;
    const seqLen = readDerLength(der, 1);
    if (!seqLen || seqLen.next + seqLen.length !== der.length) return null;

    const r = readDerInteger(der, seqLen.next);
    if (!r) return null;
    const s = readDerInteger(der, r.next);
    if (!s || s.next !== der.length) return null;

    const out = new Uint8Array(coordinateBytes * 2);
    for (const [value, offset] of [[r.value, 0], [s.value, coordinateBytes]] as const) {
      if (value.length > coordinateBytes) return null;
      out.set(value, offset + coordinateBytes - value.length);
    }
    return out;
  } catch {
    return null;
  }
}

function readDerLength(bytes: Uint8Array, pos: number): { length: number; next: number } | null {
  const first = bytes[pos];
  if (first === undefined) return null;
  if (first < 0x80) return { length: first, next: pos + 1 };
  const count = first & 0x7f;
  if (count === 0 || count > 4 || pos + 1 + count > bytes.length) return null;
  let length = 0;
  for (let i = 0; i < count; i++) length = length * 256 + bytes[pos + 1 + i];
  return { length, next: pos + 1 + count };
}

function readDerInteger(bytes: Uint8Array, pos: number): { value: Uint8Array; next: number } | null {
  if (bytes[pos] !== 0x02) return null;
  const len = readDerLength(bytes, pos + 1);
  if (!len || len.next + len.length > bytes.length) return null;
  let value = bytes.slice(len.next, len.next + len.length);
  while (value.length > 1 && value[0] === 0) value = value.slice(1);
  return { value, next: len.next + len.length };
}

export async function verifyAssertion(input: VerifyAssertionInput): Promise<boolean> {
  try {
    const response = input.credential?.response;
    if (!response?.clientDataJSON || !response.authenticatorData || !response.signature) return false;
    // Exported JWKs carry `key_ops: []` / `ext`, which importKey rejects.
    // Strip metadata fields before importing a public key for verification.
    const jwk: JsonWebKey = { ...(input.publicKeyJwk || {}) };
    delete (jwk as Record<string, unknown>).key_ops;
    delete (jwk as Record<string, unknown>).ext;
    if (!jwk.kty) return false;
    if (jwk.kty === "EC" && !jwk.crv) return false;
    if (jwk.kty === "RSA" && (!jwk.n || !jwk.e)) return false;

    const clientJSON = fromBase64Url(response.clientDataJSON);
    let client: { type?: string; challenge?: string; origin?: string; crossOrigin?: boolean };
    try { client = JSON.parse(new TextDecoder().decode(clientJSON)); } catch { return false; }
    if (client.type !== "webauthn.get") return false;
    if (client.challenge !== input.challenge) return false;
    if (!originAllowed(client.origin, input)) return false;
    if (client.crossOrigin === true) return false;

    const authData = fromBase64Url(response.authenticatorData);
    if (authData.length < 37) return false;
    const expectedRpHash = input.rpIdHash || new Uint8Array(32);
    for (let i = 0; i < 32; i++) if (authData[i] !== expectedRpHash[i]) return false;
    if ((authData[32] & 0x01) !== 0x01) return false; // user presence
    if ((authData[32] & 0x04) !== 0x04) return false; // user verification (options require it)

    const clientHash = new Uint8Array(await crypto.subtle.digest("SHA-256", clientJSON));
    const signedData = concat(authData, clientHash);
    const signature = fromBase64Url(response.signature);
    const isRsa = jwk.kty === "RSA";
    const algorithm: AlgorithmIdentifier = isRsa
      ? { name: "RSASSA-PKCS1-v1_5" }
      : { name: "ECDSA", namedCurve: (jwk.crv || "P-256") as P256Param };
    const key = await crypto.subtle.importKey("jwk", jwk, algorithm, false, ["verify"]);
    const verifyAlgorithm: AlgorithmIdentifier = isRsa
      ? { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }
      : { name: "ECDSA", hash: "SHA-256" };

    const candidates: Uint8Array[] = [signature];
    if (!isRsa) {
      const size = jwk.crv === "P-384" ? 48 : jwk.crv === "P-521" ? 66 : 32;
      const converted = derToP1363(signature, size);
      if (converted) candidates.push(converted);
    }
    for (const candidate of candidates) {
      if (await crypto.subtle.verify(verifyAlgorithm, key, candidate, signedData)) return true;
    }
    return false;
  } catch {
    return false;
  }
}

type P256Param = "P-256";

/** Normalize every verifier format that has ever been written to
 *  user_passkeys.public_key into a JWK the verifier can consume.
 *
 *  - new registrations: JSON JWK ({ kty, crv, x, y })
 *  - legacy registrations: base64 DER SubjectPublicKeyInfo
 *  - very old registrations: NULL — reported as absent, never thrown */

function extractCborByteString(buf: Uint8Array, key: string): Uint8Array | null {
  const needle = new TextEncoder().encode(key);
  outer: for (let i = 0; i + needle.length < buf.length; i++) {
    for (let j = 0; j < needle.length; j++) if (buf[i + j] !== needle[j]) continue outer;
    let p = i + needle.length;
    const marker = buf[p++];
    let len = 0;
    if (marker === 0x58) { len = buf[p++]; }
    else if (marker === 0x59) { len = (buf[p] << 8) | buf[p + 1]; p += 2; }
    else if (marker === 0x5a) { len = ((buf[p] << 24) | (buf[p + 1] << 16) | (buf[p + 2] << 8) | buf[p + 3]) >>> 0; p += 4; }
    else if (marker >= 0x40 && marker <= 0x57) { len = marker - 0x40; }
    else continue;
    if (p + len > buf.length) continue;
    return buf.slice(p, p + len);
  }
  return null;
}

/** Registration proof-of-possession for attestation="none": verify the
 *  authenticator's signature over authData+clientDataHash with the claimed
 *  public key, bound to our challenge/origin/rpId. Without this, register
 *  stored any client-supplied key with no evidence the caller holds it. */
export async function verifyRegistration(input: {
  credential: any;
  challenge: string;
  origin: string;
  allowedOrigins?: string[];
  rpIdHash: Uint8Array;
  publicKeyJwk: JsonWebKey;
}): Promise<boolean> {
  try {
    const response = input.credential?.response;
    if (!response?.clientDataJSON || !response.attestationObject) return false;
    const clientJSON = fromBase64Url(response.clientDataJSON);
    let client: { type?: string; challenge?: string; origin?: string; crossOrigin?: boolean };
    try { client = JSON.parse(new TextDecoder().decode(clientJSON)); } catch { return false; }
    if (client.type !== "webauthn.create") return false;
    if (client.challenge !== input.challenge) return false;
    if (!originAllowed(client.origin, input)) return false;
    if (client.crossOrigin === true) return false;
    const att = fromBase64Url(response.attestationObject);
    const authData = extractCborByteString(att, "authData");
    if (!authData || authData.length < 37) return false;
    for (let i = 0; i < 32; i++) if (authData[i] !== input.rpIdHash[i]) return false;
    if ((authData[32] & 0x01) !== 0x01) return false;
    if ((authData[32] & 0x04) !== 0x04) return false;
    const jwk: JsonWebKey = { ...(input.publicKeyJwk || {}) };
    delete (jwk as Record<string, unknown>).key_ops;
    delete (jwk as Record<string, unknown>).ext;
    if (!jwk.kty) return false;
    if (jwk.kty === "EC" && !jwk.crv) return false;
    if (jwk.kty === "RSA" && (!jwk.n || !jwk.e)) return false;
    const signature = extractCborByteString(att, "signature");
    if (!signature) {
      // attestation="none" (Android platform authenticators always return
      // this): no attestation signature exists. Bind the claimed JWK to
      // the COSE key embedded in authData instead — challenge, origin,
      // rpIdHash and flags were already verified above, and registration
      // itself requires an authenticated session.
      const isNoneFmt = containsBytes(att, [0x64, 0x6e, 0x6f, 0x6e, 0x65]); // CBOR text(4) "none"
      if (!isNoneFmt) return false;
      const cose = extractCoseEcKey(authData);
      if (!cose) return false;
      if (jwk.kty !== "EC") return false;
      if (jwk.crv && jwk.crv !== "P-256") return false;
      if (cose.crv !== 1) return false;
      if (!jwk.x || !jwk.y) return false;
      return bytesEqual(cose.x, fromBase64Url(jwk.x)) && bytesEqual(cose.y, fromBase64Url(jwk.y));
    }
    const clientHash = new Uint8Array(await crypto.subtle.digest("SHA-256", clientJSON));
    const signedData = concat(authData, clientHash);
    const isRsa = jwk.kty === "RSA";
    const key = await crypto.subtle.importKey("jwk", jwk, isRsa
      ? { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }
      : { name: "ECDSA", hash: "SHA-256" }, false, ["verify"]);
    const candidates: Uint8Array[] = [signature];
    if (!isRsa) {
      const size = jwk.crv === "P-384" ? 48 : jwk.crv === "P-521" ? 66 : 32;
      const converted = derToP1363(signature, size);
      if (converted) candidates.push(converted);
    }
    for (const candidate of candidates) {
      if (await crypto.subtle.verify(isRsa ? { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" } : { name: "ECDSA", hash: "SHA-256" }, key, candidate, signedData)) return true;
    }
    return false;
  } catch {
    return false;
  }
}

export async function resolvePublicKeyJwk(raw: string | null | undefined): Promise<JsonWebKey | null> {
  if (!raw) return null;
  const value = raw.trim();
  if (!value) return null;
  try {
    if (value.startsWith("{")) {
      const parsed = JSON.parse(value);
      if (parsed && typeof parsed === "object" && typeof parsed.kty === "string") {
        return parsed as JsonWebKey;
      }
      return null;
    }

    const base64 = value.replace(/-/g, "+").replace(/_/g, "/").replace(/=+$/, "");
    const padded = base64 + "=".repeat((4 - (base64.length % 4)) % 4);
    const rawBytes = atob(padded);
    const spki = Uint8Array.from(rawBytes, ch => ch.charCodeAt(0));

    const attempts: AlgorithmIdentifier[] = [
      { name: "ECDSA", namedCurve: "P-256" },
      { name: "ECDSA", namedCurve: "P-384" },
      { name: "ECDSA", namedCurve: "P-521" },
      { name: "RSASSA-PKCS1-v1_5" },
    ];
    for (const algorithm of attempts) {
      try {
        const key = await crypto.subtle.importKey("spki", spki, algorithm, true, []);
        return await crypto.subtle.exportKey("jwk", key);
      } catch { /* try the next key type */ }
    }
    return null;
  } catch {
    return null;
  }
}
