package com.example.update

import android.app.Activity
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.google.android.play.core.install.model.ActivityResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Orquestrador modular de atualizações do CoIA.
 * Isola a lógica de verificação, frequência, progresso e falhas de rede do canal de distribuição.
 */
class AppUpdateCoordinator(
    private val appContext: Context,
    private val prefsRepo: UserPreferencesRepository,
    private val provider: AppUpdateProvider = createDefaultProvider(appContext)
) {

    private val _updateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    val activeChannel: DistributionChannel
        get() = provider.channel

    private var lastAutoCheckSessionMs = 0L
    private var activeUpdateInfo: AppUpdateInfoModel? = null
    private var listenerRegistered = false

    fun attachInstallListener(scope: CoroutineScope) {
        if (listenerRegistered) return
        listenerRegistered = true
        provider.registerInstallListener { progress ->
            val currentInfo = activeUpdateInfo ?: return@registerInstallListener
            when (progress) {
                is ProviderInstallProgress.Downloading -> {
                    _updateState.value = AppUpdateUiState.Downloading(
                        info = currentInfo,
                        bytesDownloaded = progress.bytesDownloaded,
                        totalBytes = progress.totalBytes
                    )
                }
                ProviderInstallProgress.Downloaded -> {
                    _updateState.value = AppUpdateUiState.ReadyToInstall(currentInfo)
                }
                ProviderInstallProgress.Installing -> {
                    _updateState.value = AppUpdateUiState.Downloading(
                        info = currentInfo,
                        bytesDownloaded = 1L,
                        totalBytes = 1L
                    )
                }
                ProviderInstallProgress.Installed -> {
                    _updateState.value = AppUpdateUiState.UpToDate(
                        channel = provider.channel,
                        checkedAtMs = System.currentTimeMillis()
                    )
                }
                ProviderInstallProgress.Canceled -> {
                    _updateState.value = if (currentInfo.updateMode == UpdateMode.MANDATORY) {
                        AppUpdateUiState.Error(
                            message = "A atualização obrigatória foi cancelada. Toque para tentar novamente.",
                            canRetry = true,
                            lastKnownInfo = currentInfo,
                            isMandatoryBlocked = true
                        )
                    } else {
                        AppUpdateUiState.UpdateAvailable(currentInfo)
                    }
                }
                is ProviderInstallProgress.Failed -> {
                    _updateState.value = AppUpdateUiState.Error(
                        message = progress.message,
                        canRetry = true,
                        lastKnownInfo = currentInfo,
                        isMandatoryBlocked = currentInfo.updateMode == UpdateMode.MANDATORY
                    )
                }
            }
        }
    }

    fun release() {
        if (listenerRegistered) {
            provider.unregisterInstallListener()
            listenerRegistered = false
        }
    }

    suspend fun checkForUpdatesIfDue(
        force: Boolean = false,
        isNetworkAvailable: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val prefs = prefsRepo.preferencesFlow.first()

        // Evita consultas excessivas em aberturas/recomposições rápidas
        if (!force) {
            if ((nowMs - lastAutoCheckSessionMs) in 0L until 120_000L && lastAutoCheckSessionMs > 0L) {
                return
            }
            if (!UpdateCheckPolicy.shouldRunAutoCheck(prefs.lastUpdateCheckMs, nowMs)) {
                return
            }
        }

        if (!isNetworkAvailable) {
            if (force) {
                _updateState.value = AppUpdateUiState.Error(
                    message = "Sem conexão com a internet para verificar atualizações.",
                    canRetry = true,
                    lastKnownInfo = activeUpdateInfo,
                    isMandatoryBlocked = false
                )
            }
            return
        }

        lastAutoCheckSessionMs = nowMs
        if (force) {
            _updateState.value = AppUpdateUiState.Checking
        }

        when (val result = provider.checkForUpdate()) {
            is UpdateCheckResult.UpToDate -> {
                prefsRepo.recordUpdateCheck(nowMs)
                activeUpdateInfo = null
                _updateState.value = if (force) {
                    AppUpdateUiState.UpToDate(result.channel, nowMs)
                } else {
                    AppUpdateUiState.Idle
                }
            }

            is UpdateCheckResult.ChannelNotConfigured -> {
                prefsRepo.recordUpdateCheck(nowMs)
                _updateState.value = if (force) {
                    AppUpdateUiState.ChannelNotConfigured(result.channel, result.message)
                } else {
                    AppUpdateUiState.Idle
                }
            }

            is UpdateCheckResult.Available -> {
                prefsRepo.recordUpdateCheck(nowMs)
                activeUpdateInfo = result.info

                when {
                    result.downloadedReadyToInstall -> {
                        _updateState.value = AppUpdateUiState.ReadyToInstall(result.info)
                    }
                    result.inProgressImmediate -> {
                        _updateState.value = AppUpdateUiState.UpdateAvailable(result.info)
                    }
                    !force && UpdateCheckPolicy.shouldSuppressFlexiblePrompt(
                        info = result.info,
                        dismissedVersionCode = prefs.dismissedUpdateVersionCode,
                        dismissedAtMs = prefs.dismissedUpdateAtMs,
                        nowMs = nowMs
                    ) -> {
                        _updateState.value = AppUpdateUiState.Idle
                    }
                    else -> {
                        _updateState.value = AppUpdateUiState.UpdateAvailable(result.info)
                    }
                }
            }

            is UpdateCheckResult.Failure -> {
                _updateState.value = if (force) {
                    AppUpdateUiState.Error(
                        message = result.message,
                        canRetry = true,
                        lastKnownInfo = activeUpdateInfo,
                        isMandatoryBlocked = false
                    )
                } else {
                    // Em verificações automáticas, nunca atrapalha o motorista offline
                    AppUpdateUiState.Idle
                }
            }
        }
    }

    /**
     * Chamado em onResume para retomar atualizações imediatas interrompidas ou
     * avisar sobre pacotes flexíveis já baixados aguardando reinício.
     */
    suspend fun syncPendingPlayStateOnResume(isNetworkAvailable: Boolean) {
        if (provider.channel != DistributionChannel.GOOGLE_PLAY || !isNetworkAvailable) return
        when (val result = provider.checkForUpdate()) {
            is UpdateCheckResult.Available -> {
                activeUpdateInfo = result.info
                if (result.downloadedReadyToInstall) {
                    _updateState.value = AppUpdateUiState.ReadyToInstall(result.info)
                } else if (result.inProgressImmediate) {
                    _updateState.value = AppUpdateUiState.UpdateAvailable(result.info)
                }
            }
            else -> Unit
        }
    }

    fun startUpdate(
        info: AppUpdateInfoModel,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        activityContext: Context
    ): Boolean {
        activeUpdateInfo = info
        val started = provider.startUpdateFlow(info, launcher, activityContext)
        if (!started) {
            _updateState.value = AppUpdateUiState.Error(
                message = if (info.distributionChannel == DistributionChannel.GOOGLE_PLAY) {
                    "Não foi possível iniciar o instalador da Google Play no momento."
                } else {
                    "Não foi possível abrir o link seguro de atualização."
                },
                canRetry = true,
                lastKnownInfo = info,
                isMandatoryBlocked = info.updateMode == UpdateMode.MANDATORY
            )
        }
        return started
    }

    fun handleActivityUpdateResult(resultCode: Int) {
        val info = activeUpdateInfo
        when (resultCode) {
            android.app.Activity.RESULT_OK -> Unit
            android.app.Activity.RESULT_CANCELED -> {
                _updateState.value = if (info?.updateMode == UpdateMode.MANDATORY) {
                    AppUpdateUiState.Error(
                        message = "Esta atualização obrigatória precisa ser concluída para garantir segurança e compatibilidade.",
                        canRetry = true,
                        lastKnownInfo = info,
                        isMandatoryBlocked = true
                    )
                } else if (info != null) {
                    AppUpdateUiState.UpdateAvailable(info)
                } else {
                    AppUpdateUiState.Idle
                }
            }
            ActivityResult.RESULT_IN_APP_UPDATE_FAILED -> {
                _updateState.value = AppUpdateUiState.Error(
                    message = "A atualização foi interrompida durante o preparo. Tente novamente com conexão estável.",
                    canRetry = true,
                    lastKnownInfo = info,
                    isMandatoryBlocked = info?.updateMode == UpdateMode.MANDATORY
                )
            }
            else -> Unit
        }
    }

    suspend fun completeFlexibleInstall(): Result<Unit> {
        val res = provider.completeFlexibleUpdate()
        if (res.isFailure) {
            _updateState.value = AppUpdateUiState.Error(
                message = "Não foi possível reiniciar para concluir a atualização.",
                canRetry = true,
                lastKnownInfo = activeUpdateInfo,
                isMandatoryBlocked = false
            )
        }
        return res
    }

    suspend fun postponeFlexibleUpdate(info: AppUpdateInfoModel) {
        if (info.updateMode == UpdateMode.MANDATORY) return
        prefsRepo.dismissFlexibleUpdate(info.availableVersionCode)
        _updateState.value = AppUpdateUiState.Idle
    }

    fun clearError(keepLastUpdateIfMandatory: Boolean = true) {
        val current = _updateState.value
        if (current is AppUpdateUiState.Error && current.isMandatoryBlocked && keepLastUpdateIfMandatory) {
            return
        }
        _updateState.value = AppUpdateUiState.Idle
    }

    companion object {
        fun createDefaultProvider(context: Context): AppUpdateProvider {
            return when (DistributionDetector.detectDistributionChannel(context)) {
                DistributionChannel.GOOGLE_PLAY -> PlayInAppUpdateProvider(
                    context = context,
                    releaseNotesCompanion = DirectApkUpdateProvider()
                )
                DistributionChannel.DIRECT_APK -> DirectApkUpdateProvider()
            }
        }
    }
}
