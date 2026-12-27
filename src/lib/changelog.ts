/** Parses the repo CHANGELOG.md so the release dialog and the shipped version
 *  cannot drift apart. Keep-a-Changelog headings: `## [1.2.3] - 2026-01-01`. */

export interface ChangelogEntry {
  version: string
  date: string | null
  body: string
}

const HEADING = /^##\s+\[?([^\]\s]+)\]?(?:\s*[-–—(]\s*(\d{4}-\d{2}-\d{2})|\s*$)/

export function parseChangelog(raw: string): ChangelogEntry[] {
  const lines = raw.split(/\r?\n/)
  const entries: ChangelogEntry[] = []
  let current: ChangelogEntry | null = null

  for (const line of lines) {
    const heading = HEADING.exec(line)
    if (heading) {
      if (current) entries.push(current)
      current = { version: heading[1], date: heading[2] ?? null, body: '' }
      continue
    }
    if (current) current.body += line + '\n'
  }
  if (current) entries.push(current)

  return entries
    .map((entry) => ({ ...entry, body: stripLinkDefinitions(entry.body).trim() }))
    .filter((entry) => entry.body.length > 0 || entry.version !== 'Unreleased')
}

function stripLinkDefinitions(body: string): string {
  return body
    .split('\n')
    .filter((line) => !/^\s*\[[^\]]+\]:\s*\S+/.test(line))
    .join('\n')
}

/** Newest first: Unreleased leads, then the highest semantic version. */
export function sortEntries(entries: ChangelogEntry[]): ChangelogEntry[] {
  return [...entries].sort((a, b) => {
    if (a.version === 'Unreleased') return -1
    if (b.version === 'Unreleased') return 1
    return compareVersions(b.version, a.version)
  })
}

/** The release to announce: newest numbered entry, never Unreleased. */
export function latestRelease(entries: ChangelogEntry[]): ChangelogEntry | null {
  return sortEntries(entries).find((entry) => entry.version !== 'Unreleased') ?? null
}

export function compareVersions(a: string, b: string): number {
  const left = parseVersion(a)
  const right = parseVersion(b)
  for (let i = 0; i < Math.max(left.length, right.length); i++) {
    const diff = (left[i] ?? 0) - (right[i] ?? 0)
    if (diff !== 0) return diff
  }
  return 0
}

function parseVersion(version: string): number[] {
  return version
    .replace(/^v/i, '')
    .split(/[.+-]/)
    .map((part) => Number.parseInt(part, 10))
    .filter((part) => Number.isFinite(part))
}

export function isNewer(candidate: string, seen: string | null): boolean {
  if (!seen) return true
  return compareVersions(candidate, seen) > 0
}

/** Releases the user has not been shown yet, newest first. */
export function releasesSince(entries: ChangelogEntry[], seen: string | null): ChangelogEntry[] {
  const numbered = sortEntries(entries).filter((entry) => entry.version !== 'Unreleased')
  if (!seen) return numbered.slice(0, 1)
  return numbered.filter((entry) => compareVersions(entry.version, seen) > 0)
}

export const SEEN_VERSION_KEY = 'sqc-changelog-seen-version'

type StorageLike = Pick<Storage, 'getItem' | 'setItem'>

export function readSeenVersion(storage: StorageLike | null = safeStorage()): string | null {
  try {
    return storage?.getItem(SEEN_VERSION_KEY) ?? null
  } catch {
    return null
  }
}

export function markSeen(version: string, storage: StorageLike | null = safeStorage()): void {
  try {
    storage?.setItem(SEEN_VERSION_KEY, version)
  } catch {
    /* private mode: announcing again is better than crashing */
  }
}

function safeStorage(): StorageLike | null {
  try {
    return typeof localStorage === 'undefined' ? null : localStorage
  } catch {
    return null
  }
}

/** Better than an absolute date for something read days later. */
export function relativeDay(iso: string | null, now = new Date()): string | null {
  if (!iso) return null
  const then = new Date(`${iso}T00:00:00Z`)
  if (Number.isNaN(then.getTime())) return iso
  const days = Math.floor((now.getTime() - then.getTime()) / 86_400_000)
  if (days <= 0) return 'today'
  if (days === 1) return 'yesterday'
  if (days < 7) return `${days} days ago`
  return new Intl.DateTimeFormat('en', { month: 'short', day: 'numeric' }).format(then)
}
