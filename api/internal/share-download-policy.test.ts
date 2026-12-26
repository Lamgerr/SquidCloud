import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  downloadIndexPayload,
  resolveDownloadIndexAccess,
  type FileRowLike,
  type ShareRowLike,
} from './share-download-policy.ts'

const share: ShareRowLike = { file_id: 'f1', is_active: true, expires_at: null }
const file: FileRowLike = { id: 'f1', user_id: 'u1', parent_folder: 'u1/docs', is_deleted: false }

test('a permitted downloader gets the index for the shared file', () => {
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true }, share, file }),
    { allowed: true },
  )
})

test('view-only shares never get chunk locations', () => {
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true, view_only: true }, share, file }),
    { allowed: false, reason: 'view_only' },
  )
})

test('denied, inactive and expired shares are refused before anything else', () => {
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: false, reason: 'wrong_password' }, share, file }),
    { allowed: false, reason: 'wrong_password' },
  )
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true }, share: { ...share, is_active: false }, file }),
    { allowed: false, reason: 'inactive' },
  )
  assert.deepEqual(
    resolveDownloadIndexAccess({
      access: { allowed: true },
      share: { ...share, expires_at: '2020-01-01T00:00:00Z' },
      file,
    }),
    { allowed: false, reason: 'expired' },
  )
})

test('a file outside the share is refused', () => {
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true }, share, file: { ...file, id: 'other' } }),
    { allowed: false, reason: 'not_in_share' },
  )
})

test('folder shares cover files in that folder, and only the owner’s', () => {
  const folderShare: ShareRowLike = { file_id: null, folder_id: 'd1', is_active: true }
  const folder = { id: 'd1', path: 'u1/docs', user_id: 'u1' }
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true }, share: folderShare, file, folder }),
    { allowed: true },
  )
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true }, share: folderShare, file, folder: { ...folder, path: 'u2/docs' } }),
    { allowed: false, reason: 'not_in_share' },
  )
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true }, share: folderShare, file: { ...file, parent_folder: 'u1/elsewhere' }, folder }),
    { allowed: false, reason: 'not_in_share' },
  )
})

test('deleted files are never indexed', () => {
  assert.deepEqual(
    resolveDownloadIndexAccess({ access: { allowed: true }, share, file: { ...file, is_deleted: true } }),
    { allowed: false, reason: 'file_not_found' },
  )
})

test('the payload carries locations and a label, never a key', () => {
  const payload = downloadIndexPayload({
    id: 'f1', name: 'taxes.pdf', type: 'application/pdf', size: 4096,
    storage_path: 'res54_distributed', tags: ['{"chunks":[]}'], encryption_key: 'e2e_v4',
  })
  assert.equal(payload.storage_path, 'res54_distributed')
  assert.deepEqual(payload.tags, ['{"chunks":[]}'])
  assert.equal(payload.encryption_key, 'e2e_v4')
  assert.equal(downloadIndexPayload({ id: 'f2' }).tags.length, 0)
})
