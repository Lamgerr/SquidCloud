/**
 * v5 pipeline facade. Nothing else in the app should import the internals:
 * one seam means one place to audit for leaks, and one place to swap a codec,
 * a chunk size, or a storage provider.
 */
export { upload, download } from './pipeline.ts'
export type { Transport, PutTarget, UploadOptions, UploadResult, UploadCost, DownloadOptions, ProgressEvent } from './pipeline.ts'
export { openManifest, sealManifest, emptyManifest, MANIFEST_VERSION } from './manifest.ts'
export type { FileManifest, ManifestChunk } from './manifest.ts'
export { DEFAULT_CDC, chunkBoundaries } from './cdc.ts'
export type { CdcOptions } from './cdc.ts'
export { SIZE_CLASSES, sizeClassFor, paddingOverhead } from './size-classes.ts'
export { looksCompressible } from './codec.ts'
export type { CodecId } from './codec.ts'
