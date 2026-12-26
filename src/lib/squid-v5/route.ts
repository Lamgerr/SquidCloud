/**
 * Which pipeline owns a row.
 *
 * One function, so the answer cannot differ between the upload path, the download
 * path and the index. v5 rows are identified by `storage_path`, which is written
 * once at creation and never rewritten by the legacy paths.
 */

export interface RoutableRow {
  storage_path?: string | null
  tags?: string[] | null
  encryption_key?: string | null
}

export const V5_STORAGE_PATH = 'v5'
export const V5_KEY_LABEL = 'v5_client_held'

export function isV5Row(row: RoutableRow | null | undefined): boolean {
  return row?.storage_path === V5_STORAGE_PATH
}

export function isV5KeyLabel(value: string | null | undefined): boolean {
  return value === V5_KEY_LABEL
}

/**
 * Rows this build cannot read: v5 metadata with a legacy label, or the reverse.
 * Surfaced so a mixed-up row fails with an explanation instead of a GCM error.
 */
export function describeRoutingMismatch(row: RoutableRow | null | undefined): string | null {
  const v5Path = isV5Row(row)
  const v5Label = isV5KeyLabel(row?.encryption_key)
  if (v5Path && !v5Label) {
    return 'row is marked v5 but carries a legacy key label; refusing to guess'
  }
  if (!v5Path && v5Label) {
    return 'row carries the v5 key label but a legacy storage path; refusing to guess'
  }
  return null
}
