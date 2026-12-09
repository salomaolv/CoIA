package com.example.update

enum class DistributionChannel(val labelPt: String) {
    GOOGLE_PLAY("Google Play Store"),
    DIRECT_APK("APK Direto / Independente")
}

enum class UpdatePriority(val labelPt: String, val isUrgent: Boolean) {
    LOW("Opcional", false),
    MEDIUM("Recomendada", false),
    HIGH("Alta", false),
    CRITICAL("Obrigatória", true)
}

enum class UpdateMode {
    FLEXIBLE,
    MANDATORY
}

data class AppUpdateInfoModel(
    val currentVersionCode: Int,
    val currentVersionName: String,
    val availableVersionCode: Int,
    val availableVersionName: String,
    val releaseNotes: String,
    val priority: UpdatePriority,
    val updateMode: UpdateMode,
    val distributionChannel: DistributionChannel,
    val stalenessDays: Int? = null,
    val downloadUrl: String? = null,
    val sha256Checksum: String? = null,
    val supportsInAppFlow: Boolean = false
)

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(
        val channel: DistributionChannel,
        val checkedAtMs: Long
    ) : AppUpdateUiState

    data class ChannelNotConfigured(
        val channel: DistributionChannel,
        val detail: String
    ) : AppUpdateUiState

    data class UpdateAvailable(val info: AppUpdateInfoModel) : AppUpdateUiState

    data class Downloading(
        val info: AppUpdateInfoModel,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateUiState {
        val progressFraction: Float?
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }

    data class ReadyToInstall(val info: AppUpdateInfoModel) : AppUpdateUiState

    data class Error(
        val message: String,
        val canRetry: Boolean = true,
        val lastKnownInfo: AppUpdateInfoModel? = null,
        val isMandatoryBlocked: Boolean = false
    ) : AppUpdateUiState
}

sealed interface UpdateCheckResult {
    data class UpToDate(val channel: DistributionChannel) : UpdateCheckResult
    data class Available(
        val info: AppUpdateInfoModel,
        val inProgressImmediate: Boolean = false,
        val downloadedReadyToInstall: Boolean = false
    ) : UpdateCheckResult

    data class ChannelNotConfigured(
        val channel: DistributionChannel,
        val message: String
    ) : UpdateCheckResult

    data class Failure(
        val message: String,
        val isNetworkError: Boolean
    ) : UpdateCheckResult
}

sealed interface ProviderInstallProgress {
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : ProviderInstallProgress
    data object Downloaded : ProviderInstallProgress
    data object Installing : ProviderInstallProgress
    data object Installed : ProviderInstallProgress
    data class Failed(val errorCode: Int, val message: String) : ProviderInstallProgress
    data object Canceled : ProviderInstallProgress
}

/**
 * Política de governança de frequência para evitar consultas excessivas aos servidores
 * e preservar conforto do motorista em atualizações flexíveis adiadas.
 */
object UpdateCheckPolicy {
    const val AUTO_CHECK_COOLDOWN_MS = 12L * 60L * 60L * 1000L // 12 horas
    const val DISMISSED_FLEXIBLE_SNOOZE_MS = 24L * 60L * 60L * 1000L // 24 horas

    fun shouldRunAutoCheck(
        lastCheckMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (lastCheckMs <= 0L) return true
        val elapsed = nowMs - lastCheckMs
        return elapsed < 0L || elapsed >= AUTO_CHECK_COOLDOWN_MS
    }

    fun shouldSuppressFlexiblePrompt(
        info: AppUpdateInfoModel,
        dismissedVersionCode: Int,
        dismissedAtMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (info.updateMode == UpdateMode.MANDATORY) return false
        if (dismissedVersionCode <= 0 || info.availableVersionCode != dismissedVersionCode) return false
        if (dismissedAtMs <= 0L) return false
        val elapsed = nowMs - dismissedAtMs
        return elapsed in 0L until DISMISSED_FLEXIBLE_SNOOZE_MS
    }
}
