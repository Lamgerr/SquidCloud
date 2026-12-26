// Run: node --experimental-strip-types --test src/lib/e2e-upload-policy.test.ts
import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  assertUploadKeyIsClientHeld,
  canStartUpload,
  EscrowRefusedError,
  isKeyLabel,
  isLegacyManagedUpload,
  looksLikeKeyMaterial,
  shouldEscrowKey,
} from './e2e-upload-policy.ts'

// The same labels the DB trigger allows. If one side changes, this fails.
const ALLOWED = [
  'e2e_v4',
  'managed_key',
  'byok_encrypted',
  `sha256:${'a'.repeat(64)}`,
  'v3_byok_9f1c',
  'v3_unique_9f1c',
  'v3_custom_9f1c',
  'v4:dGVzdA',
]
const REFUSED = [
  // raw material a client could decrypt with
  'Q2xvdWRCbGlzc0ZpbGVLZXlGb3JUZXN0aW5nMDEyMzQ1Njc4OQ==',
  'a'.repeat(64),
  `sha256:${'a'.repeat(63)}`,   // malformed fingerprint must not pass as a label
  'v2_managed',
  'unknown_label',
]

test('every known label is accepted', () => {
  for (const label of ALLOWED) assert.equal(isKeyLabel(label), true, label)
})

test('raw key material and near-miss labels are refused', () => {
  for (const value of REFUSED) assert.equal(isKeyLabel(value), false, value)
})

test('a 44-char base64 key is recognised as material, not a label', () => {
  const key = 'Q2xvdWRCbGlzc0ZpbGVLZXlGb3JUZXN0aW5nMDEyMzQ1Njc4OQ=='
  assert.equal(looksLikeKeyMaterial(key), true)
  assert.throws(() => assertUploadKeyIsClientHeld({ encryptionKey: key }), EscrowRefusedError)
})

test('64 hex characters are treated as material too', () => {
  assert.equal(looksLikeKeyMaterial('f'.repeat(64)), true)
})

test('the label alone never looks like material', () => {
  for (const label of ALLOWED) assert.equal(looksLikeKeyMaterial(label), false, label)
})

test('legacy managed metadata is refused before upload', () => {
  assert.equal(isLegacyManagedUpload({ encryptionKey: 'managed_key' }), true)
  assert.equal(shouldEscrowKey({ encryptionKey: 'managed_key' }), true)
  assert.throws(() => assertUploadKeyIsClientHeld({ encryptionKey: 'managed_key' }), EscrowRefusedError)
})

test('v4 and BYOK uploads pass the guard', () => {
  for (const label of ['e2e_v4', 'byok_encrypted', 'v3_byok_x', 'v3_unique_y']) {
    assert.doesNotThrow(() => assertUploadKeyIsClientHeld({ encryptionKey: label }), label)
  }
  assert.doesNotThrow(() => assertUploadKeyIsClientHeld({}))
})

test('uploads start only with a client-held key', () => {
  assert.equal(canStartUpload({ v4Prepared: true, byokActive: false }), true)
  assert.equal(canStartUpload({ v4Prepared: false, byokActive: true }), true)
  assert.equal(canStartUpload({ v4Prepared: false, byokActive: false }), false)
})

test('the refusal message tells the user what to do, not what leaked', () => {
  const error = new EscrowRefusedError()
  assert.match(error.message, /unlock your vault/i)
  assert.equal(/[A-Za-z0-9+/]{32,}/.test(error.message), false)
})
