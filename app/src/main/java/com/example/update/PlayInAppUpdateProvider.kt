package com.example.update

import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.BuildConfig
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallErrorCode
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "PlayInAppUpdate"

class PlayInAppUpdateProvider(
    context: Context,
    private val releaseNotesCompanion: DirectApkUpdateProvider? = null
) : AppUpdateProvider {

    override val channel: DistributionChannel = DistributionChannel.GOOGLE_PLAY

    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(context.applicationContext)
    private var cachedPlayInfo: AppUpdateInfo? = null
    private var activeListener: InstallStateUpdatedListener? = null

    override suspend fun checkForUpdate(): UpdateCheckResult {
        return try {
            val info = awaitTask(appUpdateManager.appUpdateInfo)
            cachedPlayInfo = info

            val availability = info.updateAvailability()
            val installStatus = info.installStatus()

            if (availability == UpdateAvailability.UPDATE_NOT_AVAILABLE &&
                installStatus != InstallStatus.DOWNLOADED
            ) {
                return UpdateCheckResult.UpToDate(DistributionChannel.GOOGLE_PLAY)
            }

            if (availability == UpdateAvailability.UPDATE_AVAILABLE ||
                availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ||
                installStatus == InstallStatus.DOWNLOADED
            ) {
                val playPriority = info.updatePriority()
                val staleness = info.clientVersionStalenessDays()
                val mappedPriority = mapPlayPriority(playPriority, staleness)

                val wantsMandatory = mappedPriority == UpdatePriority.CRITICAL ||
                    availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                val immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                val flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)

                val updateMode = when {
                    wantsMandatory && immediateAllowed -> UpdateMode.MANDATORY
                    flexibleAllowed -> UpdateMode.FLEXIBLE
                    immediateAllowed -> UpdateMode.MANDATORY
                    else -> UpdateMode.FLEXIBLE
                }

                // Notas complementares opcionais caso exista endpoint JSON HTTPS auxiliar
                val companionNotes = releaseNotesCompanion?.tryFetchReleaseNotesForVersion(info.availableVersionCode())

                val model = AppUpdateInfoModel(
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    availableVersionCode = info.availableVersionCode(),
                    availableVersionName = companionNotes?.first ?: "Versão #${info.availableVersionCode()}",
                    releaseNotes = companionNotes?.second ?: buildPlayFallbackReleaseNotes(mappedPriority, staleness),
                    priority = mappedPriority,
                    updateMode = updateMode,
                    distributionChannel = DistributionChannel.GOOGLE_PLAY,
                    stalenessDays = staleness,
                    supportsInAppFlow = true
                )

                return UpdateCheckResult.Available(
                    info = model,
                    inProgressImmediate = availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS,
                    downloadedReadyToInstall = installStatus == InstallStatus.DOWNLOADED
                )
            }

            UpdateCheckResult.UpToDate(DistributionChannel.GOOGLE_PLAY)
        } catch (e: InstallException) {
            Log.w(TAG, "Play In-App Updates indisponível (code=${e.errorCode})", e)
            when (e.errorCode) {
                InstallErrorCode.ERROR_API_NOT_AVAILABLE,
                InstallErrorCode.ERROR_APP_NOT_OWNED,
                InstallErrorCode.ERROR_PLAY_STORE_NOT_FOUND -> {
                    UpdateCheckResult.ChannelNotConfigured(
                        channel = DistributionChannel.GOOGLE_PLAY,
                        message = "Instalação fora da Google Play ou Play Store indisponível neste dispositivo."
                    )
                }
                else -> {
                    UpdateCheckResult.Failure(
                        message = "Não foi possível verificar atualizações na Google Play (código ${e.errorCode}).",
                        isNetworkError = true
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Erro ao consultar Play In-App Updates", e)
            UpdateCheckResult.Failure(
                message = "Falha de conexão ao verificar atualizações.",
                isNetworkError = e is IOException || e.message?.contains("network", ignoreCase = true) == true
            )
        }
    }

    override fun startUpdateFlow(
        info: AppUpdateInfoModel,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        context: Context
    ): Boolean {
        val playInfo = cachedPlayInfo ?: return false
        val updateType = if (info.updateMode == UpdateMode.MANDATORY &&
            playInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
        ) {
            AppUpdateType.IMMEDIATE
        } else if (playInfo.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
            AppUpdateType.FLEXIBLE
        } else if (playInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
            AppUpdateType.IMMEDIATE
        } else {
            return false
        }

        return runCatching {
            appUpdateManager.startUpdateFlowForResult(
                playInfo,
                launcher,
                AppUpdateOptions.newBuilder(updateType).build()
            )
        }.getOrElse { err ->
            Log.e(TAG, "Falha ao iniciar fluxo Google Play In-App Update", err)
            false
        }
    }

    override suspend fun completeFlexibleUpdate(): Result<Unit> {
        return runCatching {
            awaitTask(appUpdateManager.completeUpdate())
            Unit
        }
    }

    override fun registerInstallListener(onStateChanged: (ProviderInstallProgress) -> Unit) {
        unregisterInstallListener()
        val listener = InstallStateUpdatedListener { state ->
            when (state.installStatus()) {
                InstallStatus.DOWNLOADING -> {
                    onStateChanged(
                        ProviderInstallProgress.Downloading(
                            bytesDownloaded = state.bytesDownloaded(),
                            totalBytesToDownload(state.totalBytesToDownload())
                        )
                    )
                }
                InstallStatus.DOWNLOADED -> onStateChanged(ProviderInstallProgress.Downloaded)
                InstallStatus.INSTALLING -> onStateChanged(ProviderInstallProgress.Installing)
                InstallStatus.INSTALLED -> onStateChanged(ProviderInstallProgress.Installed)
                InstallStatus.FAILED -> onStateChanged(
                    ProviderInstallProgress.Failed(
                        errorCode = state.installErrorCode(),
                        message = "O download ou preparação da atualização falhou (código ${state.installErrorCode()})."
                    )
                )
                InstallStatus.CANCELED -> onStateChanged(ProviderInstallProgress.Canceled)
                else -> Unit
            }
        }
        activeListener = listener
        appUpdateManager.registerListener(listener)
    }

    override fun unregisterInstallListener() {
        activeListener?.let { listener ->
            runCatching { appUpdateManager.unregisterListener(listener) }
        }
        activeListener = null
    }

    private fun totalBytesToDownload(raw: Long): Long = if (raw > 0L) raw else 0L

    private fun mapPlayPriority(playPriority: Int, stalenessDays: Int?): UpdatePriority {
        return when {
            playPriority >= 4 -> UpdatePriority.CRITICAL
            playPriority >= 3 && (stalenessDays ?: 0) >= 14 -> UpdatePriority.CRITICAL
            playPriority == 3 -> UpdatePriority.HIGH
            playPriority == 2 || (stalenessDays ?: 0) >= 5 -> UpdatePriority.MEDIUM
            else -> UpdatePriority.LOW
        }
    }

    private fun buildPlayFallbackReleaseNotes(priority: UpdatePriority, stalenessDays: Int?): String {
        val base = when (priority) {
            UpdatePriority.CRITICAL -> "Atualização crítica de segurança, compatibilidade OBD2 e estabilidade."
            UpdatePriority.HIGH -> "Melhorias importantes de desempenho, estabilidade e diagnósticos."
            UpdatePriority.MEDIUM -> "Novos aprimoramentos recomendados para o CoIA e correções gerais."
            UpdatePriority.LOW -> "Melhorias incrementais de estabilidade e experiência."
        }
        return if (stalenessDays != null && stalenessDays > 0) {
            "$base Disponível há $stalenessDays dia(s) na Google Play Store."
        } else {
            base
        }
    }

    private suspend fun <T> awaitTask(task: com.google.android.gms.tasks.Task<T>): T {
        return suspendCancellableCoroutine { cont ->
            task.addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }.addOnFailureListener { exception ->
                if (cont.isActive) cont.resumeWithException(exception)
            }
        }
    }
}
