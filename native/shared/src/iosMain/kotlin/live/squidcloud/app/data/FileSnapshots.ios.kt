package live.squidcloud.app.data

actual suspend fun captureFileSnapshot(name: String, mime: String, bytes: ByteArray): ByteArray? = null

actual suspend fun captureFileSnapshotFromUri(name: String, mime: String, uri: String): ByteArray? = null
