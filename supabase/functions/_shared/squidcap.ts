// SquidCap v1 — stateless, attenuable capability tokens.
//
// A macaroon-shaped HMAC chain: the root tag is keyed, every further caveat is
// chained with HMAC over the previous tag alone. A holder can therefore append
// caveats (narrowing) but can never widen or re-root the token, which is the
// property the PREL successor needs: an automation or a share link can hand a
// token onward without asking us for a new one.
//
// Only WebCrypto is used so the module runs unchanged in Deno Edge Functions,
// Node (tests), and the CLI.

const enc = new TextEncoder()

export const SC_PREFIX = 'sc1.'
export const MAX_DEPTH = 4
export const MAX_CAVEATS = 16

export type CaveatKind =
  | 'op'      // op=<name>              operation may be performed
  | 'aud'     // aud=<function>          token only redeemable at this function
  | 'exp'     // exp<=<unix-seconds>     absolute expiry ceiling
  | 'path'    // path<=<prefix>          object prefix the token may touch
  | 'size'    // size<=<bytes>           maximum payload the token may authorize
  | 'idx'     // idx<<n>                chunk index ceiling
  | 'dev'     // dev=<thumbprint>        bound to one enrolled device key
  | 'depth'   // depth<=<n>              chain depth ceiling
  | 'nonce'   // nonce=<id>              single-use, redeemed server-side

export interface CapClaims {
  v: 1
  iss: string          // issuer key id, lets us rotate the root key
  sub: string          // user id the token speaks for
  sid: string          // session id, so revocation-by-session works
  aud: string          // function id the token was minted for
  ops: string[]        // coarse operation scope
  nb: number           // not before, unix seconds
  exp: number          // expiry, unix seconds
  dp: number           // chain depth, 0 = freshly minted
  cvt: string[]        // caveats, in order
}

export interface VerifyContext {
  functionId: string
  op?: string
  now?: number
  path?: string
  size?: number
  index?: number
  device?: string
  revokedSession?: (sid: string) => boolean | Promise<boolean>
  redeemNonce?: (nonce: string) => boolean | Promise<boolean>
}

export type VerifyResult =
  | { ok: true; claims: CapClaims }
  | { ok: false; reason: VerifyFailure }

export type VerifyFailure =
  | 'malformed'
  | 'bad_version'
  | 'bad_tag'
  | 'not_yet_valid'
  | 'expired'
  | 'wrong_audience'
  | 'operation_not_granted'
  | 'path_outside_scope'
  | 'size_exceeded'
  | 'index_exceeded'
  | 'device_mismatch'
  | 'depth_exceeded'
  | 'session_revoked'
  | 'nonce_replayed'
  | 'too_many_caveats'

export function b64url(bytes: Uint8Array): string {
  let s = ''
  for (const b of bytes) s += String.fromCharCode(b)
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

export function unb64url(text: string): Uint8Array {
  const norm = text.replace(/-/g, '+').replace(/_/g, '/')
  const pad = norm.length % 4 ? 4 - (norm.length % 4) : 0
  const raw = atob(norm + '='.repeat(pad))
  const out = new Uint8Array(raw.length)
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i)
  return out
}

export function randomKey(): string {
  return b64url(crypto.getRandomValues(new Uint8Array(32)))
}

async function hmac(keyBytes: Uint8Array, message: Uint8Array): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey(
    'raw',
    keyBytes,
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  )
  return new Uint8Array(await crypto.subtle.sign('HMAC', key, message))
}

function equalConstantTime(a: Uint8Array, b: Uint8Array): boolean {
  if (a.length !== b.length) return false
  let diff = 0
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i]
  return diff === 0
}

function encodeClaims(claims: CapClaims): Uint8Array {
  // Fixed key order keeps tokens byte-identical for a given claim set, which
  // is what makes the published test vectors stable.
  const ordered = {
    v: claims.v,
    iss: claims.iss,
    sub: claims.sub,
    sid: claims.sid,
    aud: claims.aud,
    ops: claims.ops,
    nb: claims.nb,
    exp: claims.exp,
    dp: claims.dp,
    cvt: claims.cvt,
  }
  return enc.encode(JSON.stringify(ordered))
}

async function rootTag(keyBytes: Uint8Array, claims: CapClaims): Promise<Uint8Array> {
  return hmac(keyBytes, encodeClaims(claims))
}

async function chain(keyBytes: Uint8Array, claims: CapClaims): Promise<Uint8Array> {
  let tag = await rootTag(keyBytes, claims)
  for (const caveat of claims.cvt) tag = await hmac(keyBytes, concat(tag, enc.encode(caveat)))
  return tag
}

function concat(a: Uint8Array, b: Uint8Array): Uint8Array {
  const out = new Uint8Array(a.length + b.length)
  out.set(a, 0)
  out.set(b, a.length)
  return out
}

export interface MintOptions {
  key: string            // root key, base64url
  keyId?: string         // defaults to a stable tag derived from the key
  sub: string
  sid: string
  aud: string
  ops: string[]
  ttlSeconds?: number
  notBefore?: number
  now?: number
}

export async function keyId(key: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', unb64url(key))
  return b64url(new Uint8Array(digest)).slice(0, 12)
}

export async function mint(options: MintOptions): Promise<string> {
  const now = options.now ?? Math.floor(Date.now() / 1000)
  const claims: CapClaims = {
    v: 1,
    iss: options.keyId ?? (await keyId(options.key)),
    sub: options.sub,
    sid: options.sid,
    aud: options.aud,
    ops: options.ops,
    nb: options.notBefore ?? now,
    exp: now + (options.ttlSeconds ?? 300),
    dp: 0,
    cvt: options.ops.map((op) => `op=${op}`).concat(`aud=${options.aud}`),
  }
  const tag = await chain(unb64url(options.key), claims)
  return serialize(claims, tag)
}

function serialize(claims: CapClaims, tag: Uint8Array): string {
  return `${SC_PREFIX}${b64url(encodeClaims(claims))}.${b64url(tag)}`
}

export function parse(token: string): { claims: CapClaims; tag: Uint8Array } | null {
  if (!token.startsWith(SC_PREFIX)) return null
  const rest = token.slice(SC_PREFIX.length)
  const dot = rest.lastIndexOf('.')
  if (dot <= 0) return null
  try {
    const claims = JSON.parse(new TextDecoder().decode(unb64url(rest.slice(0, dot))))
    if (typeof claims !== 'object' || claims === null) return null
    const tag = unb64url(rest.slice(dot + 1))
    return { claims, tag }
  } catch {
    return null
  }
}

// Attenuation is deliberately key-free: the holder hashes the previous tag with
// the caveat they want to add. This is the whole reason a token can be handed to
// an automation sub-process without minting a new one.
export async function attenuate(
  token: string,
  keyBytesForRoot: string,
  caveats: string[],
): Promise<string> {
  const parsed = parse(token)
  if (!parsed) throw new Error('malformed token')
  const { claims } = parsed
  const next: CapClaims = { ...claims, cvt: [...claims.cvt, ...caveats], dp: claims.dp + 1 }
  if (next.cvt.length > MAX_CAVEATS) throw new Error('too_many_caveats')
  if (next.dp > MAX_DEPTH) throw new Error('depth_exceeded')
  const tag = await chain(unb64url(keyBytesForRoot), next)
  return serialize(next, tag)
}

export async function verify(
  token: string,
  key: string,
  ctx: VerifyContext,
): Promise<VerifyResult> {
  const parsed = parse(token)
  if (!parsed) return { ok: false, reason: 'malformed' }
  const { claims, tag } = parsed
  if (claims.v !== 1) return { ok: false, reason: 'bad_version' }
  if (!Array.isArray(claims.cvt) || claims.cvt.length > MAX_CAVEATS) {
    return { ok: false, reason: 'too_many_caveats' }
  }

  const expected = await chain(unb64url(key), claims)
  if (!equalConstantTime(expected, tag)) return { ok: false, reason: 'bad_tag' }

  const now = ctx.now ?? Math.floor(Date.now() / 1000)
  if (now < claims.nb) return { ok: false, reason: 'not_yet_valid' }
  if (now >= claims.exp) return { ok: false, reason: 'expired' }
  if (claims.aud !== ctx.functionId) return { ok: false, reason: 'wrong_audience' }
  if (claims.dp > MAX_DEPTH) return { ok: false, reason: 'depth_exceeded' }

  let ops = claims.ops.slice()
  let maxExp = claims.exp
  let pathPrefix: string | null = null
  let maxSize = Infinity
  let maxIndex = Infinity
  let device: string | null = null
  let depthCap = MAX_DEPTH
  const nonces: string[] = []

  // Caveats only ever narrow: arrays intersect, ceilings take the minimum.
  for (const caveat of claims.cvt) {
    const eq = caveat.indexOf('=')
    const le = caveat.indexOf('<=')
    const lt = caveat.indexOf('<')
    if (caveat.startsWith('path<=')) {
      pathPrefix = caveat.slice(6)
    } else if (eq > 0 && le !== eq + 1) {
      const k = caveat.slice(0, eq)
      const v = caveat.slice(eq + 1)
      if (k === 'op') ops = ops.filter((o) => o === v)
      else if (k === 'aud' && v !== ctx.functionId) return { ok: false, reason: 'wrong_audience' }
      else if (k === 'dev') device = device === null ? v : (device === v ? v : '')
      else if (k === 'nonce') nonces.push(v)
    } else if (le > 0) {
      const k = caveat.slice(0, le)
      const n = Number(caveat.slice(le + 2))
      if (!Number.isFinite(n)) continue
      if (k === 'exp') maxExp = Math.min(maxExp, n)
      else if (k === 'size') maxSize = Math.min(maxSize, n)
      else if (k === 'depth') depthCap = Math.min(depthCap, n)
    } else if (lt > 0) {
      const k = caveat.slice(0, lt)
      const n = Number(caveat.slice(lt + 1))
      if (!Number.isFinite(n)) continue
      if (k === 'idx') maxIndex = Math.min(maxIndex, n)
    }
  }

  if (now >= maxExp) return { ok: false, reason: 'expired' }
  if (claims.dp > depthCap) return { ok: false, reason: 'depth_exceeded' }
  if (ctx.op !== undefined && !ops.includes(ctx.op)) {
    return { ok: false, reason: 'operation_not_granted' }
  }
  if (pathPrefix !== null) {
    if (ctx.path === undefined) return { ok: false, reason: 'path_outside_scope' }
    if (!ctx.path.startsWith(pathPrefix)) return { ok: false, reason: 'path_outside_scope' }
  }
  if (ctx.size !== undefined && ctx.size > maxSize) return { ok: false, reason: 'size_exceeded' }
  if (ctx.index !== undefined && ctx.index > maxIndex) {
    return { ok: false, reason: 'index_exceeded' }
  }
  if (device !== null) {
    if (device === '' || ctx.device !== device) return { ok: false, reason: 'device_mismatch' }
  }
  if (ctx.revokedSession && (await ctx.revokedSession(claims.sid))) {
    return { ok: false, reason: 'session_revoked' }
  }
  for (const nonce of nonces) {
    if (!ctx.redeemNonce || !(await ctx.redeemNonce(nonce))) {
      return { ok: false, reason: 'nonce_replayed' }
    }
  }

  return { ok: true, claims: { ...claims, ops, exp: maxExp } }
}
