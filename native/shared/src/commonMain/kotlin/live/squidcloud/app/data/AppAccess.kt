package live.squidcloud.app.data

/** Result of the native session-time network gate (`app-access` edge function). */
data class AppAccess(
    val blocked: Boolean = false,
    val type: String = "",
    val reason: String = "",
    val detected: String = "",
    val country: String? = null,
    val reference: String = ""
)
