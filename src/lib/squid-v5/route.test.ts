// Run: node --experimental-strip-types --test src/lib/squid-v5/route.test.ts
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { describeRoutingMismatch, isV5KeyLabel, isV5Row, V5_KEY_LABEL, V5_STORAGE_PATH } from './route.ts'

test('v5 rows are identified by storage path alone', () => {
  assert.equal(isV5Row({ storage_path: V5_STORAGE_PATH }), true)
  assert.equal(isV5Row({ storage_path: 'res54_distributed' }), false)
  assert.equal(isV5Row({ storage_path: null }), false)
  assert.equal(isV5Row(null), false)
  assert.equal(isV5Row(undefined), false)
})

test('the v5 key label is exact, not a prefix match', () => {
  assert.equal(isV5KeyLabel(V5_KEY_LABEL), true)
  assert.equal(isV5KeyLabel('v5_client_held_extra'), false)
  assert.equal(isV5KeyLabel('e2e_v4'), false)
  assert.equal(isV5KeyLabel(null), false)
})

test('mismatches are described rather than silently tolerated', () => {
  assert.equal(describeRoutingMismatch({ storage_path: 'v5', encryption_key: 'e2e_v4' }), 'row is marked v5 but carries a legacy key label; refusing to guess')
  assert.equal(describeRoutingMismatch({ storage_path: 'res54_distributed', encryption_key: V5_KEY_LABEL }), 'row carries the v5 key label but a legacy storage path; refusing to guess')
  assert.equal(describeRoutingMismatch({ storage_path: 'v5', encryption_key: V5_KEY_LABEL }), null)
  assert.equal(describeRoutingMismatch({ storage_path: 'res54_distributed', encryption_key: 'e2e_v4' }), null)
  assert.equal(describeRoutingMismatch(null), null)
})
