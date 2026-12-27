import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  compareVersions,
  isNewer,
  latestRelease,
  markSeen,
  parseChangelog,
  readSeenVersion,
  relativeDay,
  releasesSince,
  SEEN_VERSION_KEY,
} from './changelog.ts'

const RAW = `# Changelog

Intro text that is not a release.

## [13.0.127] - 2026-12-27

### Fixed

- Dashboard no longer opens blank.

## [13.0.125] - 2026-12-27

### Security

- Service role alone no longer opens file keys.

[13.0.127]: https://example.com/compare
[13.0.125]: https://example.com/compare
`

test('parses versions, dates and bodies', () => {
  const entries = parseChangelog(RAW)
  assert.deepEqual(
    entries.map((e) => [e.version, e.date]),
    [
      ['13.0.127', '2026-12-27'],
      ['13.0.125', '2026-12-27'],
    ],
  )
  assert.match(entries[0].body, /no longer opens blank/)
  assert.doesNotMatch(entries[0].body, /example\.com/)
})

test('latest release ignores Unreleased and picks the highest version', () => {
  const entries = parseChangelog(`## [Unreleased]\n\n- pending\n\n## [13.0.9] - 2026-01-02\n\n- shipped\n\n## [13.0.10] - 2026-01-01\n\n- shipped\n`)
  assert.equal(latestRelease(entries)?.version, '13.0.10')
})

test('compares versions numerically, not lexically', () => {
  assert.equal(compareVersions('13.0.10', '13.0.9'), 1)
  assert.equal(compareVersions('13.0.9', '13.0.9'), 0)
  assert.equal(compareVersions('12.9.9', '13.0.0'), -1)
  assert.equal(compareVersions('v13.0.127', '13.0.127'), 0)
})

test('isNewer treats a missing baseline as everything being new', () => {
  assert.equal(isNewer('13.0.127', null), true)
  assert.equal(isNewer('13.0.127', '13.0.127'), false)
  assert.equal(isNewer('13.0.125', '13.0.127'), false)
  assert.equal(isNewer('13.1.0', '13.0.127'), true)
})

test('releasesSince returns only unseen releases, newest first', () => {
  const entries = parseChangelog(RAW)
  assert.deepEqual(releasesSince(entries, null).map((e) => e.version), ['13.0.127'])
  assert.deepEqual(releasesSince(entries, '13.0.124').map((e) => e.version), ['13.0.127', '13.0.125'])
  assert.deepEqual(releasesSince(entries, '13.0.127'), [])
})

test('seen version round-trips through storage', () => {
  const store = new Map<string, string>()
  const storage = {
    getItem: (k: string) => store.get(k) ?? null,
    setItem: (k: string, v: string) => void store.set(k, v),
  }
  assert.equal(readSeenVersion(storage), null)
  markSeen('13.0.127', storage)
  assert.equal(store.get(SEEN_VERSION_KEY), '13.0.127')
  assert.equal(readSeenVersion(storage), '13.0.127')
})

test('readSeenVersion survives storage that throws', () => {
  const hostile = {
    getItem: () => {
      throw new Error('blocked')
    },
    setItem: () => {
      throw new Error('blocked')
    },
  }
  assert.equal(readSeenVersion(hostile), null)
  assert.doesNotThrow(() => markSeen('13.0.127', hostile))
})

test('relativeDay degrades to a date', () => {
  const now = new Date('2026-12-27T12:00:00Z')
  assert.equal(relativeDay('2026-12-27', now), 'today')
  assert.equal(relativeDay('2026-12-26', now), 'yesterday')
  assert.equal(relativeDay('2026-12-24', now), '3 days ago')
  assert.equal(relativeDay('2026-11-02', now), 'Nov 2')
  assert.equal(relativeDay(null, now), null)
})
