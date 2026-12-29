package live.squidcloud.app.data

/**
 * Random-access view of a decrypted remote file. The reader only fetches and
 * decrypts the chunks a player actually asks for, so opening a multi-GB video
 * does not download it first.
 */
class MediaStream internal constructor(
    val length: Long,
    private val reader: suspend (offset: Long, size: Int) -> ByteArray?,
    private val closer: () -> Unit
) {
    private var closed = false

    suspend fun read(offset: Long, size: Int): ByteArray? {
        if (closed || offset < 0 || offset >= length || size <= 0) return null
        return reader(offset, minOf(size.toLong(), length - offset).toInt())
    }

    fun close() {
        closed = true
        closer()
    }
}
