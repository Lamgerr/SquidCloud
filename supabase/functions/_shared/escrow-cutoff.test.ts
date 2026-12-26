// Run: node --experimental-strip-types --test supabase/functions/_shared/escrow-cutoff.test.ts
import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  DEFAULT_ESCROW_CUTOFF,
  ESCROW_CLOSED_CODE,
  escrowClosedBody,
  escrowCutoff,
  isLegacyFile,
} from './escrow-cutoff.ts'

const env = (value?: string) => (key: string) => (key === 'ESCROW_CUTOFF_AT' ? value : undefined)

test('the default cutoff is a real date', () => {
  assert.equal(DEFAULT_ESCROW_CUTOFF, '2026-12-27T00:00:00Z')
  assert.equal(escrowCutoff(env(undefined)).toISOString(), '2026-12-27T00:00:00.000Z')
})

test('a configured cutoff is honoured', () => {
  assert.equal(escrowCutoff(env('2027-01-01T00:00:00Z')).toISOString(), '2027-01-01T00:00:00.000Z')
})

test('a malformed cutoff fails closed to the default, not to open', () => {
  assert.equal(escrowCutoff(env('not-a-date')).toISOString(), '2026-12-27T00:00:00.000Z')
  assert.equal(escrowCutoff(env('')).toISOString(), '2026-12-27T00:00:00.000Z')
})

test('files before the cutoff are legacy', () => {
  const cutoff = new Date('2026-12-27T00:00:00Z')
  assert.equal(isLegacyFile('2026-08-04T07:30:23Z', cutoff), true)
  assert.equal(isLegacyFile('2026-12-26T23:59:59Z', cutoff), true)
})

test('files at or after the cutoff are not legacy', () => {
  const cutoff = new Date('2026-12-27T00:00:00Z')
  assert.equal(isLegacyFile('2026-12-27T00:00:00Z', cutoff), false)
  assert.equal(isLegacyFile('2026-12-27T00:00:01Z', cutoff), false)
})

test('unknown or malformed timestamps are not legacy', () => {
  const cutoff = new Date('2026-12-27T00:00:00Z')
  assert.equal(isLegacyFile(null, cutoff), false)
  assert.equal(isLegacyFile(undefined, cutoff), false)
  assert.equal(isLegacyFile('', cutoff), false)
  assert.equal(isLegacyFile('yesterday', cutoff), false)
})

test('the refusal is machine readable and does not echo the key', () => {
  const body = escrowClosedBody({ fileId: 'f-1' })
  assert.equal(body.success, false)
  assert.equal(body.code, ESCROW_CLOSED_CODE)
  assert.equal(body.fileId, 'f-1')
  assert.equal(/[A-Za-z0-9+/]{32,}/.test(String(body.error)), false)
})

test('extending the cutoff is explicit and monotonic in config', () => {
  const later = escrowCutoff(env('2027-06-01T00:00:00Z'))
  assert.equal(isLegacyFile('2027-01-01T00:00:00Z', later), true)
  assert.equal(isLegacyFile('2027-07-01T00:00:00Z', later), false)
})
