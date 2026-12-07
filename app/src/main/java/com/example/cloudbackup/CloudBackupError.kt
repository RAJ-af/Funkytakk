package com.example.cloudbackup

sealed class CloudBackupError(
    val code: String,
    val httpCode: Int? = null,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    class BackupDisabled(
        httpCode: Int = 403,
        message: String = "Cloud Backup is currently unavailable."
    ) : CloudBackupError(CODE_BACKUP_DISABLED, httpCode, message)

    class QuotaExceeded(
        httpCode: Int = 413,
        message: String = "Your cloud storage is full."
    ) : CloudBackupError(CODE_QUOTA_EXCEEDED, httpCode, message)

    class FileTooLarge(
        httpCode: Int = 413,
        message: String = "File exceeds the maximum allowed backup file size."
    ) : CloudBackupError(CODE_FILE_TOO_LARGE, httpCode, message)

    class StorageFull(
        httpCode: Int = 507,
        message: String = "Cloud backup storage capacity reached."
    ) : CloudBackupError(CODE_STORAGE_FULL, httpCode, message)

    class RateLimited(
        httpCode: Int = 429,
        message: String = "Too many backup requests. Will retry shortly."
    ) : CloudBackupError(CODE_RATE_LIMITED, httpCode, message)

    class Unauthenticated(
        httpCode: Int = 401,
        message: String = "Session expired. Please sign in again."
    ) : CloudBackupError(CODE_UNAUTHENTICATED, httpCode, message)

    class InvalidRequest(
        code: String,
        httpCode: Int = 400,
        message: String = "Invalid backup request ($code)."
    ) : CloudBackupError(code, httpCode, message)

    class ServiceUnavailable(
        code: String,
        httpCode: Int,
        message: String = "Backup service temporarily unavailable."
    ) : CloudBackupError(code, httpCode, message)

    class DownloadFailed(
        httpCode: Int,
        val b2Code: String? = null,
        message: String = "Download failed ($httpCode)"
    ) : CloudBackupError(b2Code ?: CODE_DOWNLOAD_FAILED, httpCode, message)

    class UnsupportedFormat(
        message: String = "Backup format not supported"
    ) : CloudBackupError(CODE_UNSUPPORTED_FORMAT, null, message)

    class LegacyBackupUnsupported(
        message: String = "This old test backup can't be restored"
    ) : CloudBackupError(CODE_LEGACY_BACKUP_UNSUPPORTED, null, message)

    class DecryptionFailed(
        cause: Throwable? = null,
        message: String = "Could not decrypt backup. Your backup key does not match or the backup is corrupted."
    ) : CloudBackupError(CODE_DECRYPTION_FAILED, null, message, cause)

    class NetworkError(
        cause: Throwable? = null,
        message: String = "Network error while communicating with backup storage."
    ) : CloudBackupError(CODE_NETWORK_ERROR, null, message, cause)

    class Unknown(
        httpCode: Int?,
        code: String = CODE_UNKNOWN,
        message: String = "Unexpected backup error."
    ) : CloudBackupError(code, httpCode, message)

    companion object {
        const val CODE_BACKUP_DISABLED = "backup_disabled"
        const val CODE_QUOTA_EXCEEDED = "quota_exceeded"
        const val CODE_FILE_TOO_LARGE = "file_too_large"
        const val CODE_STORAGE_FULL = "storage_full"
        const val CODE_RATE_LIMITED = "rate_limited"
        const val CODE_UNAUTHENTICATED = "unauthenticated"
        const val CODE_B2_NOT_CONFIGURED = "b2_not_configured"
        const val CODE_BACKUP_SERVICE_ERROR = "backup_service_error"
        const val CODE_DOWNLOAD_FAILED = "download_failed"
        const val CODE_UNSUPPORTED_FORMAT = "unsupported_format"
        const val CODE_LEGACY_BACKUP_UNSUPPORTED = "legacy_backup_unsupported"
        const val CODE_DECRYPTION_FAILED = "decryption_failed"
        const val CODE_NETWORK_ERROR = "network_error"
        const val CODE_UNKNOWN = "unknown"
    }
}
