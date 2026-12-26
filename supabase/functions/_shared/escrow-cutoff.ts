/**
 * Escrow cutoff — legacy support on a clock, not on trust.
 *
 * Files created before the cutoff keep the historical contract: their keys may
 * be wrapped into file_key_vault so existing clients can still read them. Files
 * created after it never escrow, and a caller that tries gets a 410 instead of a
 * silent success.
 *
 * Fail-closed: a malformed or missing cutoff means "closed for new files", never
 * "open". A wrong timestamp must not reopen the escrow.
 *
 * Set ESCROW_CUTOFF_AT (ISO 8601) per environment. The default matches the
 * blueprint's P2.2 date; changing it forward is a deliberate act that should
 * appear in a migration, not in a dashboard.
 */

export const DEFAULT_ESCROW_CUTOFF = '2026-12-27T00:00:00Z'

const readEnv = (key: string): string | undefined => {
  try {
    return (globalThis as { Deno?: { env: { get(k: string): string | undefined } } }).Deno?.env.get(key)
  } catch {
    return undefined
  }
}

export function escrowCutoff(env: (key: string) => string | undefined = readEnv): Date {
  const raw = env('ESCROW_CUTOFF_AT')
  const parsed = raw ? new Date(raw) : new Date(DEFAULT_ESCROW_CUTOFF)
  if (Number.isNaN(parsed.getTime())) return new Date(DEFAULT_ESCROW_CUTOFF)
  return parsed
}

/** Legacy = created strictly before the cutoff. Unknown dates are not legacy. */
export function isLegacyFile(createdAt: string | null | undefined, cutoff: Date = escrowCutoff()): boolean {
  if (!createdAt) return false
  const created = new Date(createdAt)
  if (Number.isNaN(created.getTime())) return false
  return created.getTime() < cutoff.getTime()
}

export const ESCROW_CLOSED_CODE = 'escrow_closed'

export const ESCROW_CLOSED_MESSAGE =
  'New files cannot escrow a key. Keys stay on the device (E2E v4 or BYOK). ' +
  'Legacy files created before ' + DEFAULT_ESCROW_CUTOFF + ' keep server-side recovery.'

export function escrowClosedBody(extra: Record<string, unknown> = {}): Record<string, unknown> {
  return { success: false, code: ESCROW_CLOSED_CODE, error: ESCROW_CLOSED_MESSAGE, ...extra }
}
