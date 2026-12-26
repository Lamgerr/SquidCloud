// Run: node --experimental-strip-types --test supabase/functions/_shared/squidcap.test.ts
// (also passes under `deno test` — the module is WebCrypto only)
import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  attenuate,
  b64url,
  keyId,
  mint,
  parse,
  randomKey,
  verify,
} from './squidcap.ts'

// Published vector: any change to the claim encoding or the chain order breaks
// these bytes, which is exactly what the CI vector check is for.
const VECTOR_KEY = b64url(new TextEncoder().encode('squidcap-test-root-key-32-bytes!'))
const VECTOR_NOW = 1_800_000_000

async function vectorToken(): Promise<string> {
  return mint({
    key: VECTOR_KEY,
    sub: '11111111-1111-4111-8111-111111111111',
    sid: '22222222-2222-4222-8222-222222222222',
    aud: 'file-key',
    ops: ['read'],
    ttlSeconds: 300,
    now: VECTOR_NOW,
  })
}

test('minted token verifies and carries the granting operation', async () => {
  const token = await vectorToken()
  const result = await verify(token, VECTOR_KEY, { functionId: 'file-key', op: 'read', now: VECTOR_NOW + 10 })
  assert.equal(result.ok, true)
  if (result.ok) {
    assert.equal(result.claims.sub, '11111111-1111-4111-8111-111111111111')
    assert.equal(result.claims.dp, 0)
  }
})

test('token is byte-stable for a fixed claim set', async () => {
  const a = await vectorToken()
  const b = await vectorToken()
  assert.equal(a, b)
  assert.ok(a.startsWith('sc1.'))
})

test('an operation outside the grant is refused', async () => {
  const token = await vectorToken()
  const result = await verify(token, VECTOR_KEY, { functionId: 'file-key', op: 'write', now: VECTOR_NOW })
  assert.deepEqual(result, { ok: false, reason: 'operation_not_granted' })
})

test('a token for one function cannot be redeemed at another', async () => {
  const token = await vectorToken()
  const result = await verify(token, VECTOR_KEY, { functionId: 'store-file-key', now: VECTOR_NOW })
  assert.deepEqual(result, { ok: false, reason: 'wrong_audience' })
})

test('a different root key fails the tag check', async () => {
  const token = await vectorToken()
  const result = await verify(token, randomKey(), { functionId: 'file-key', now: VECTOR_NOW })
  assert.deepEqual(result, { ok: false, reason: 'bad_tag' })
})

test('editing the claim body without re-keying fails the tag check', async () => {
  const token = await vectorToken()
  const parsed = parse(token)!
  const claims = { ...parsed.claims, ops: ['read', 'write'], sub: 'attacker' }
  const forged = `sc1.${b64url(new TextEncoder().encode(JSON.stringify(claims)))}.${b64url(parsed.tag)}`
  const result = await verify(forged, VECTOR_KEY, { functionId: 'file-key', now: VECTOR_NOW })
  assert.deepEqual(result, { ok: false, reason: 'bad_tag' })
})

test('expiry and not-before are enforced', async () => {
  const token = await vectorToken()
  assert.deepEqual(
    await verify(token, VECTOR_KEY, { functionId: 'file-key', now: VECTOR_NOW + 301 }),
    { ok: false, reason: 'expired' },
  )
  assert.deepEqual(
    await verify(token, VECTOR_KEY, { functionId: 'file-key', now: VECTOR_NOW - 1 }),
    { ok: false, reason: 'not_yet_valid' },
  )
})

test('attenuation narrows and never widens', async () => {
  const token = await vectorToken()
  const narrowed = await attenuate(token, VECTOR_KEY, [
    'path<=users/1111/file-a',
    'size<=1048576',
    'idx<4',
  ])
  assert.equal((await verify(narrowed, VECTOR_KEY, {
    functionId: 'file-key',
    op: 'read',
    path: 'users/1111/file-a/chunk-0',
    size: 1024,
    index: 3,
    now: VECTOR_NOW,
  })).ok, true)

  for (const ctx of [
    { path: 'users/2222/file-b' },
    { size: 2 * 1048576 },
    { index: 5 },
  ]) {
    const result = await verify(narrowed, VECTOR_KEY, {
      functionId: 'file-key',
      op: 'read',
      now: VECTOR_NOW,
      ...ctx,
    })
    assert.equal(result.ok, false)
  }

  // A holder cannot drop an earlier caveat: the chain is over the whole list.
  const parsed = parse(narrowed)!
  const widenedClaims = { ...parsed.claims, cvt: parsed.claims.cvt.filter((c) => !c.startsWith('size')) }
  const widened = `sc1.${b64url(new TextEncoder().encode(JSON.stringify(widenedClaims)))}.${b64url(parsed.tag)}`
  assert.deepEqual(
    await verify(widened, VECTOR_KEY, { functionId: 'file-key', now: VECTOR_NOW, size: 1 << 30 }),
    { ok: false, reason: 'bad_tag' },
  )
})

test('a second attenuation step still verifies, depth is bounded', async () => {
  let token = await vectorToken()
  token = await attenuate(token, VECTOR_KEY, ['op=read'])
  token = await attenuate(token, VECTOR_KEY, ['dev=sha256:device-a'])
  const ok = await verify(token, VECTOR_KEY, {
    functionId: 'file-key',
    op: 'read',
    device: 'sha256:device-a',
    now: VECTOR_NOW,
  })
  assert.equal(ok.ok, true)
  if (ok.ok) assert.equal(ok.claims.dp, 2)

  await assert.rejects(async () => {
    let deep = await vectorToken()
    for (let i = 0; i < 5; i++) deep = await attenuate(deep, VECTOR_KEY, ['op=read'])
    return deep
  }, /depth_exceeded/)
})

test('device binding refuses a different device', async () => {
  const token = await attenuate(await vectorToken(), VECTOR_KEY, ['dev=sha256:device-a'])
  assert.deepEqual(
    await verify(token, VECTOR_KEY, { functionId: 'file-key', now: VECTOR_NOW, device: 'sha256:device-b' }),
    { ok: false, reason: 'device_mismatch' },
  )
})

test('revoked sessions and replayed nonces are refused', async () => {
  const token = await vectorToken()
  const revoked = await verify(token, VECTOR_KEY, {
    functionId: 'file-key',
    now: VECTOR_NOW,
    revokedSession: (sid) => sid === '22222222-2222-4222-8222-222222222222',
  })
  assert.deepEqual(revoked, { ok: false, reason: 'session_revoked' })

  const nonced = await attenuate(token, VECTOR_KEY, ['nonce=abc'])
  const seen = new Set<string>()
  const first = await verify(nonced, VECTOR_KEY, {
    functionId: 'file-key',
    now: VECTOR_NOW,
    redeemNonce: (n) => (seen.has(n) ? false : (seen.add(n), true)),
  })
  assert.equal(first.ok, true)
  const second = await verify(nonced, VECTOR_KEY, {
    functionId: 'file-key',
    now: VECTOR_NOW,
    redeemNonce: (n) => (seen.has(n) ? false : (seen.add(n), true)),
  })
  assert.deepEqual(second, { ok: false, reason: 'nonce_replayed' })
})

test('garbage input never throws', async () => {
  for (const input of ['', 'sc1.', 'sc1.abc', 'sc1..', 'sc2.aaaa.bbbb', 'not-a-token']) {
    const result = await verify(input, VECTOR_KEY, { functionId: 'file-key', now: VECTOR_NOW })
    assert.equal(result.ok, false)
  }
})

test('key ids are stable and short', async () => {
  assert.equal(await keyId(VECTOR_KEY), await keyId(VECTOR_KEY))
  assert.equal((await keyId(VECTOR_KEY)).length, 12)
})
