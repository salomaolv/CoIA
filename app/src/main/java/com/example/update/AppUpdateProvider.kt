package com.example.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.BuildConfig

private const val PLAY_STORE_PACKAGE = "com.android.vending"

interface AppUpdateProvider {
    val channel: DistributionChannel
    suspend fun checkForUpdate(): UpdateCheckResult
    fun startUpdateFlow(
        info: AppUpdateInfoModel,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        context: Context
    ): Boolean

    suspend fun completeFlexibleUpdate(): Result<Unit>
    fun registerInstallListener(onStateChanged: (ProviderInstallProgress) -> Unit)
    fun unregisterInstallListener()
}

object DistributionDetector {

    fun getInstallerPackage(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
        }.getOrNull()
    }

    fun isPlayStoreInstalled(context: Context): Boolean {
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(PLAY_STORE_PACKAGE, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(PLAY_STORE_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Detecta o canal de distribuição de forma modular:
     * - Instalado pela Play Store -> GOOGLE_PLAY
     * - Manifesto HTTPS customizado configurado fora da Play -> DIRECT_APK
     * - Play Store presente no aparelho (caso padrão de builds AAB/Play) -> GOOGLE_PLAY
     * - Caso contrário -> DIRECT_APK
     */
    fun detectDistributionChannel(
        context: Context,
        customManifestUrl: String = BuildConfig.COIA_UPDATE_MANIFEST_URL
    ): DistributionChannel {
        val installer = getInstallerPackage(context)
        if (installer == PLAY_STORE_PACKAGE) {
            return DistributionChannel.GOOGLE_PLAY
        }
        if (customManifestUrl.isNotBlank()) {
            return DistributionChannel.DIRECT_APK
        }
        return if (isPlayStoreInstalled(context)) {
            DistributionChannel.GOOGLE_PLAY
        } else {
            DistributionChannel.DIRECT_APK
        }
    }
}
