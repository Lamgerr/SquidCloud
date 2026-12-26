/**
 * Authorization for releasing a file's chunk index to a share recipient.
 *
 * Browsing a share must stay path-free: `get_shared_file_info` deliberately returns
 * neither storage_path nor file_tags. Downloading is different — the recipient needs
 * the chunk locations to fetch the bytes. This policy is the only place that decides
 * whether a given file may be indexed through a given share, so the rule cannot drift
 * between the endpoint and its tests.
 */

export interface ShareAccessLike {
  allowed: boolean
  reason?: string
  view_only?: boolean
}

export interface ShareRowLike {
  file_id?: string | null
  folder_id?: string | null
  is_active?: boolean | null
  expires_at?: string | null
}

export interface FileRowLike {
  id?: string | null
  user_id?: string | null
  parent_folder?: string | null
  is_deleted?: boolean | null
}

export interface FolderRowLike {
  id?: string | null
  path?: string | null
  user_id?: string | null
}

export type IndexDecision = { allowed: true } | { allowed: false; reason: string }

export function resolveDownloadIndexAccess(input: {
  access: ShareAccessLike | null | undefined
  share: ShareRowLike | null | undefined
  file: FileRowLike | null | undefined
  folder?: FolderRowLike | null
  now?: number
}): IndexDecision {
  const { access, share, file, folder, now = Date.now() } = input

  if (!access?.allowed) return { allowed: false, reason: access?.reason || 'access_denied' }
  if (access.view_only) return { allowed: false, reason: 'view_only' }
  if (!share || share.is_active === false) return { allowed: false, reason: 'inactive' }
  if (share.expires_at && new Date(share.expires_at).getTime() <= now) {
    return { allowed: false, reason: 'expired' }
  }
  if (!file?.id || file.is_deleted) return { allowed: false, reason: 'file_not_found' }

  if (share.file_id && share.file_id === file.id) return { allowed: true }

  if (share.folder_id && folder) {
    const sameOwner = !!folder.user_id && folder.user_id === file.user_id
    const sameFolder = !!folder.path && folder.path === file.parent_folder
    if (sameOwner && sameFolder) return { allowed: true }
  }

  return { allowed: false, reason: 'not_in_share' }
}

/** The minimum a downloader needs. No key material: encryption_key is a label. */
export function downloadIndexPayload(file: Record<string, unknown>) {
  return {
    id: file.id,
    name: file.name,
    type: file.type,
    size: file.size,
    storage_path: file.storage_path ?? null,
    tags: file.tags ?? [],
    encryption_key: file.encryption_key ?? null,
  }
}
