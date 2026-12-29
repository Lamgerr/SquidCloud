package live.squidcloud.app.data

import kotlinx.serialization.json.JsonObject

/**
 * Domain models mirroring the web client's contracts (src/lib/api.ts,
 * src/pages/SupportPage.tsx, src/components/ApiKeyManagement.tsx). Only the
 * fields the native screens render are decoded; the backend tables carry
 * more, and PostgREST `select=*` rows decode leniently into these shapes.
 */
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    /** Unix seconds, when the server sent `expires_at`/`expires_in` resolved by the client. */
    val expiresAtEpochSec: Long? = null,
    /**
     * True when this aal1 session still has to pass a verified TOTP factor
     * (web: AuthContext mfaRequired). The Auth flow must complete
     * [SquidApi.verifyMfa] before the session enters the app shell.
     */
    val aal2Required: Boolean = false,
    /** Display name from signup metadata (web: user_metadata.full_name). */
    val fullName: String = ""
)

/** Master-key metadata, exactly as the BFF vault-master-meta op returns it. */
data class VaultMeta(
    val encryptedMasterKey: String,
    val kdfSalt: String,
    val kdfIterations: Int,
    val keyVersion: Int
)

/** Output of the TS-core rewrap (mirrors rewrapMasterKey's `next` fields). */
data class RewrappedKey(
    val wrapped: String,
    val iv: String,
    val salt: String,
    val iterations: Int,
    val version: Int
)

data class Profile(
    val id: String,
    val email: String = "",
    val username: String = "",
    val avatarUrl: String? = null,
    /** Server flag set by complete_onboarding (web onboarding gate column). */
    val onboardingComplete: Boolean = false,
    val fullName: String = "",
    val displayName: String = "",
    val isPremium: Boolean = false,
    val tier: String = "",
    val subscriptionExpiresAt: String? = null
) {
    /** Web subscription label (AccountSettings userTier). */
    val planLabel: String get() = when {
        !isPremium -> "Free"
        tier == "supporter-plus" -> "Supporter+"
        else -> "Supporter"
    }
    /** Web gate is the onboarding_complete flag; username keeps legacy rows in. */
    val isOnboardingComplete: Boolean get() = onboardingComplete || username.isNotBlank()
}

data class Workspace(
    val id: String,
    val name: String,
    val isDefault: Boolean = false
)

data class FileItem(
    val id: String,
    val name: String,
    val type: String = "",
    val sizeBytes: Long = 0,
    val createdAt: String = "",
    val parentFolder: String? = null,
    val encrypted: Boolean = false,
    val shared: Boolean = false,
    val isFolder: Boolean = false,
    val deletedAt: String? = null,
    val originalParentFolder: String? = null,
    val storagePath: String = "",
    val encryptionKey: String = "",
    val tags: List<String> = emptyList(),
    val userId: String = "",
    val isPublic: Boolean = false,
    val workspaceId: String? = null,
    val processor: String = "",
    val storageProviderId: String? = null,
    val externalObjectKey: String? = null
)

/** One row from `public.signals` — the notification feed shown by the bell. */
data class SignalItem(
    val id: String,
    val serviceId: String = "cloudbliss",
    val type: String = "",
    val severity: String = "info",
    val title: String = "",
    val body: String? = null,
    val link: String? = null,
    val readAt: String? = null,
    val createdAt: String = ""
)

/** Stable, user-visible facts about the phone that owns this install. */
data class DeviceInfo(
    val deviceId: String,
    val name: String,
    val model: String,
    val brand: String,
    val osVersion: String,
    val appVersion: String,
    val platform: String
)

/** The server row that lets the web app see and revoke this install. */
data class RegisteredDevice(
    val id: String,
    val status: String,
    val banned: Boolean,
    val lastUsedAt: String?
)

data class DeviceCommand(
    val id: String,
    val kind: String,
    val payload: JsonObject,
    val createdAt: String
)

data class BridgeSession(
    val id: String,
    val deviceId: String,
    val codeHash: String,
    val codeSalt: String,
    val status: String,
    val expiresAt: String
)

data class StorageRoot(val id: String, val label: String, val count: Int? = null)

data class StorageEntry(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val mime: String,
    val modifiedAt: String?,
    val folder: String? = null
)

data class FolderItem(
    val id: String,
    val name: String,
    val parentFolder: String? = null,
    val createdAt: String = "",
    val path: String = ""
)

/** Options collected by the native share sheet (web: EnhancedShareDialog). */
data class ShareOptions(
    val shareType: String = "public",
    val allowedUsers: List<String> = emptyList(),
    val expiresAt: String? = null,
    val accessCode: String? = null,
    val downloadLimit: Int? = null,
    val viewOnly: Boolean = false,
    val requireEmail: Boolean = false,
    val maxViews: Int? = null,
    val burnAfterReading: Boolean = false,
    val allowedCountries: List<String> = emptyList(),
    val blockedCountries: List<String> = emptyList(),
    val deviceFingerprint: String? = null,
    val watermarkEmail: Boolean = false,
    val sharedEncryptionKey: String? = null,
    val shareSecretHash: String? = null
)

data class ShareResult(
    val shareId: String,
    val shareSecret: String? = null
)

/** Access decision from the public `share-access` edge function. */
data class PublicShareAccess(
    val allowed: Boolean,
    val reason: String? = null,
    val burnAfterReading: Boolean = false,
    val watermarkEmail: Boolean = false,
    val viewOnly: Boolean = false,
    val sharedEncryptionKey: String? = null
)

/** Metadata released to a public share page after the guard passes. */
data class PublicShareFile(
    val fileId: String = "",
    val fileName: String = "",
    val fileType: String = "",
    val fileSize: Long = 0,
    val fileCreatedAt: String = "",
    val fileUpdatedAt: String = "",
    val isEncrypted: Boolean = false,
    val storagePath: String = "",
    val ownerId: String = "",
    val shareCreatedAt: String? = null,
    val shareExpiresAt: String? = null,
    val shareDownloadLimit: Int? = null,
    val shareDownloadCount: Int = 0,
    val shareViewOnly: Boolean = false,
    val shareRequireEmail: Boolean = false,
    val sharedEncryptionKey: String? = null,
    val isFolderShare: Boolean = false,
    val folderId: String? = null,
    val folderName: String? = null,
    val isByok: Boolean = false,
    val fileTags: List<String> = emptyList(),
    val fileEncryptionKey: String? = null
)

/** Chunk locations for one authorised share download (web: share-download-index). */
data class PublicShareDownload(
    val fileId: String,
    val fileName: String,
    val fileType: String = "",
    val fileSize: Long = 0,
    val storagePath: String = "",
    val tags: List<String> = emptyList(),
    val encryptionKey: String = ""
)

data class PublicShareFolderFile(
    val fileId: String,
    val fileName: String,
    val fileType: String = "",
    val fileSize: Long = 0,
    val fileCreatedAt: String = "",
    val fileUpdatedAt: String = "",
    val isEncrypted: Boolean = false,
    val storagePath: String = "",
    val sharedEncryptionKey: String? = null
)

/** One public share link (web: SharedView rows from the `shares` table). */
data class ShareLink(
    val id: String,
    val shareId: String?,
    val fileId: String?,
    val folderId: String?,
    val name: String,
    val kind: String = "file",
    val createdAt: String? = null,
    val expiresAt: String? = null,
    val active: Boolean = true,
    val views: Int = 0,
    val downloads: Int = 0,
    val sizeBytes: Long = 0
)

/** One published site (web: SitePublication from sites-api). */
data class SitePublication(
    val id: String = "",
    val resourceId: String = "",
    val siteSlug: String = "",
    val siteUrl: String = "",
    val visibility: String = "public",
    val status: String = "live",
    val publishedAt: String? = null
)

/** One public file-request link (web: ManageFileRequests). */
data class FileRequest(
    val id: String,
    val title: String,
    val description: String = "",
    val slug: String = "",
    val folderPath: String = "",
    val maxFiles: Int = 0,
    val maxSizePerFile: Long = 0,
    val expiresAt: String? = null,
    val isActive: Boolean = true,
    val createdAt: String = ""
)

/** Developer API account usage (web: api_request_logs / api_credits). */
data class ApiUsageStats(
    val requestsMonth: Int = 0,
    val requestsToday: Int = 0,
    val last7Days: List<Int> = List(7) { 0 },
    val creditsRemaining: Int? = null,
    val dailyLimit: Int? = null
)

/** Result of a live HEAD/GET probe against cloudbliss-api (web: checkEndpointStatus). */
data class EndpointHealth(
    val label: String,
    val path: String,
    val method: String = "GET",
    val online: Boolean = false,
    val latencyMs: Int? = null
)

data class ApiKey(
    val id: String,
    val name: String,
    val keyPrefix: String = "",
    val lastUsedAt: String? = null,
    val createdAt: String = "",
    val isActive: Boolean = true
)

data class SupportTicket(
    val id: String,
    val title: String,
    val category: String = "general",
    val priority: String? = null,
    val status: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

data class SupportMessage(
    val id: String,
    val message: String,
    val senderType: String = "",
    val createdAt: String? = null
)

data class MfaFactor(
    val id: String,
    val name: String = ""
)

data class NotifPrefs(
    val emailEnabled: Boolean = true,
    val popupEnabled: Boolean = true,
    val warningLeadDays: Int = 7,
    val doNotContact: Boolean = false
)

data class BioSettings(
    val enabled: Boolean = false,
    val requireOnStartup: Boolean = false,
    val timeoutMinutes: Int = 5,
    /** ISO-8601 last_pin_auth, or null. */
    val lastAuthIso: String? = null
)

data class TotpEnrollResult(
    val factorId: String,
    val secret: String
)

class SquidApiException(message: String, val statusCode: Int? = null) : Exception(message)
