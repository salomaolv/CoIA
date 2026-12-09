package com.example

import android.app.Activity
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CoiaDatabase
import com.example.data.local.CopilotMessageEntity
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.local.DriverProfileEntity
import com.example.data.local.VehicleEntity
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.CoiaRepository
import com.example.update.AppUpdateCoordinator
import com.example.update.AppUpdateInfoModel
import com.example.update.AppUpdateProvider
import com.example.update.AppUpdateUiState
import com.example.update.DirectApkUpdateProvider
import com.example.update.DistributionChannel
import com.example.update.ProviderInstallProgress
import com.example.update.UpdateCheckPolicy
import com.example.update.UpdateCheckResult
import com.example.update.UpdateMode
import com.example.update.UpdatePriority
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoiaUpdateManagementTest {

    private lateinit var context: Context
    private lateinit var db: CoiaDatabase
    private lateinit var coiaRepo: CoiaRepository
    private lateinit var prefsRepo: UserPreferencesRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoiaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        coiaRepo = CoiaRepository(db)
        prefsRepo = UserPreferencesRepository(context)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `manifest parser accepts valid https release notes and enforces mandatory threshold`() {
        val validSha = "a".repeat(64)
        val json = """
            {
              "versionCode": 5,
              "versionName": "1.5.0",
              "minSupportedVersionCode": 3,
              "priority": "HIGH",
              "mandatory": false,
              "releaseNotes": [
                "Melhorias na leitura OBD2 BLE",
                "Correção de estabilidade térmica"
              ],
              "downloadUrl": "https://cdn.example.com/coia-1.5.0.apk",
              "sha256": "$validSha"
            }
        """.trimIndent()

        val result = DirectApkUpdateProvider.parseManifestJson(json, currentVersionCode = 2, currentVersionName = "1.1.0")
        assertTrue(result is UpdateCheckResult.Available)
        val info = (result as UpdateCheckResult.Available).info
        assertEquals(5, info.availableVersionCode)
        assertEquals("1.5.0", info.availableVersionName)
        assertEquals(UpdateMode.MANDATORY, info.updateMode)
        assertEquals(UpdatePriority.CRITICAL, info.priority)
        assertTrue(info.releaseNotes.contains("OBD2 BLE"))
        assertEquals(validSha, info.sha256Checksum)

        val upToDate = DirectApkUpdateProvider.parseManifestJson(json, currentVersionCode = 5, currentVersionName = "1.5.0")
        assertTrue(upToDate is UpdateCheckResult.UpToDate)
    }

    @Test
    fun `manifest parser rejects insecure http url and malformed checksum`() {
        val httpJson = """
            {
              "versionCode": 4,
              "versionName": "1.4.0",
              "downloadUrl": "http://insecure.example.com/coia.apk"
            }
        """.trimIndent()
        val httpRes = DirectApkUpdateProvider.parseManifestJson(httpJson, 1, "1.0")
        assertTrue(httpRes is UpdateCheckResult.Failure)

        val badShaJson = """
            {
              "versionCode": 4,
              "versionName": "1.4.0",
              "downloadUrl": "https://secure.example.com/coia.apk",
              "sha256": "invalid_short_hash"
            }
        """.trimIndent()
        val shaRes = DirectApkUpdateProvider.parseManifestJson(badShaJson, 1, "1.0")
        assertTrue(shaRes is UpdateCheckResult.Failure)
    }

    @Test
    fun `update check policy prevents excessive checks and respects flexible snooze only`() {
        val now = 10_000_000_000L
        assertTrue(UpdateCheckPolicy.shouldRunAutoCheck(lastCheckMs = 0L, nowMs = now))
        assertFalse(UpdateCheckPolicy.shouldRunAutoCheck(lastCheckMs = now - 60_000L, nowMs = now))
        assertTrue(UpdateCheckPolicy.shouldRunAutoCheck(lastCheckMs = now - UpdateCheckPolicy.AUTO_CHECK_COOLDOWN_MS, nowMs = now))

        val flexInfo = sampleUpdateInfo(mode = UpdateMode.FLEXIBLE, versionCode = 3)
        val mandInfo = sampleUpdateInfo(mode = UpdateMode.MANDATORY, versionCode = 3)

        assertTrue(
            UpdateCheckPolicy.shouldSuppressFlexiblePrompt(
                info = flexInfo,
                dismissedVersionCode = 3,
                dismissedAtMs = now - 1_000L,
                nowMs = now
            )
        )
        assertFalse(
            UpdateCheckPolicy.shouldSuppressFlexiblePrompt(
                info = mandInfo,
                dismissedVersionCode = 3,
                dismissedAtMs = now - 1_000L,
                nowMs = now
            )
        )
    }

    @Test
    fun `coordinator throttles auto checks, handles download progress, failures, and preserves local data`() = runTest {
        // Grava dados locais antes do ciclo de atualização
        val vehicleId = coiaRepo.saveVehicle(
            VehicleEntity(
                nickname = "Onix",
                brand = "Chevrolet",
                model = "Onix",
                year = 2022,
                engineSpec = "1.0 Turbo",
                fuelType = "Flex",
                odometerKm = 41000
            )
        )
        coiaRepo.saveDriverProfile(DriverProfileEntity(name = "Lucas", onboardingCompleted = true))
        coiaRepo.saveDiagnostic(
            DiagnosticRecordEntity(
                vehicleId = vehicleId,
                dtcCode = "P0171",
                title = "Mistura pobre",
                description = "Banco 1 pobre",
                possibleCauses = "Entrada falsa de ar",
                recommendedSteps = "Inspecionar",
                limitationsNote = "Nota",
                isSimulated = false
            )
        )
        coiaRepo.saveCopilotMessage(CopilotMessageEntity(vehicleId = vehicleId, role = "user", content = "Olá CoIA"))
        coiaRepo.upsertCompactMemory(vehicleId, "summary", "Usa etanol")

        val flexInfo = sampleUpdateInfo(mode = UpdateMode.FLEXIBLE, versionCode = 2)
        val fakeProvider = FakeAppUpdateProvider(UpdateCheckResult.Available(flexInfo))
        val coordinator = AppUpdateCoordinator(context, prefsRepo, fakeProvider)
        coordinator.attachInstallListener(this)

        // 1. Offline auto-check não exibe erro intrusivo
        coordinator.checkForUpdatesIfDue(force = false, isNetworkAvailable = false, nowMs = 5_000_000L)
        assertEquals(0, fakeProvider.checkCount)
        assertEquals(AppUpdateUiState.Idle, coordinator.updateState.value)

        // 2. Online auto-check consulta uma vez e detecta atualização flexível
        coordinator.checkForUpdatesIfDue(force = false, isNetworkAvailable = true, nowMs = 5_100_000L)
        assertEquals(1, fakeProvider.checkCount)
        assertTrue(coordinator.updateState.value is AppUpdateUiState.UpdateAvailable)

        // 3. Segunda chamada automática logo em seguida é suprimida pelo cooldown
        coordinator.checkForUpdatesIfDue(force = false, isNetworkAvailable = true, nowMs = 5_150_000L)
        assertEquals(1, fakeProvider.checkCount)

        // 4. Progresso de download -> falha recuperável -> pronto para instalar
        coordinator.startUpdate(flexInfo, NoOpLauncher, context)
        fakeProvider.emitProgress(ProviderInstallProgress.Downloading(50L, 100L))
        assertTrue(coordinator.updateState.value is AppUpdateUiState.Downloading)

        fakeProvider.emitProgress(ProviderInstallProgress.Failed(-6, "Erro de rede"))
        val errState = coordinator.updateState.value as AppUpdateUiState.Error
        assertTrue(errState.canRetry)
        assertFalse(errState.isMandatoryBlocked)

        fakeProvider.emitProgress(ProviderInstallProgress.Downloaded)
        assertTrue(coordinator.updateState.value is AppUpdateUiState.ReadyToInstall)

        // 5. Adiar atualização flexível grava snooze no DataStore
        coordinator.postponeFlexibleUpdate(flexInfo)
        assertEquals(AppUpdateUiState.Idle, coordinator.updateState.value)
        assertEquals(2, prefsRepo.preferencesFlow.first().dismissedUpdateVersionCode)

        // 6. Cancelamento em atualização obrigatória mantém bloqueio com opção de tentar novamente
        val mandInfo = sampleUpdateInfo(mode = UpdateMode.MANDATORY, versionCode = 9)
        fakeProvider.nextResult = UpdateCheckResult.Available(mandInfo)
        coordinator.checkForUpdatesIfDue(force = true, isNetworkAvailable = true, nowMs = 5_200_000L)
        coordinator.handleActivityUpdateResult(Activity.RESULT_CANCELED)
        val blockedState = coordinator.updateState.value as AppUpdateUiState.Error
        assertTrue(blockedState.isMandatoryBlocked)
        assertTrue(blockedState.canRetry)

        coordinator.release()

        // Garante preservação integral dos dados do usuário no Room
        assertEquals(1, coiaRepo.observeVehicles().first().size)
        assertEquals("Lucas", coiaRepo.getDriverProfile()?.name)
        assertEquals(1, coiaRepo.getActiveDiagnostics(vehicleId).size)
        assertEquals(1, coiaRepo.getRecentCopilotMessages(vehicleId, 10).size)
        assertEquals(1, coiaRepo.observeCompactMemories(vehicleId).first().size)
    }

    private fun sampleUpdateInfo(mode: UpdateMode, versionCode: Int): AppUpdateInfoModel {
        return AppUpdateInfoModel(
            currentVersionCode = 1,
            currentVersionName = "1.0",
            availableVersionCode = versionCode,
            availableVersionName = "1.$versionCode.0",
            releaseNotes = "Melhorias de telemetria e segurança.",
            priority = if (mode == UpdateMode.MANDATORY) UpdatePriority.CRITICAL else UpdatePriority.MEDIUM,
            updateMode = mode,
            distributionChannel = DistributionChannel.GOOGLE_PLAY,
            supportsInAppFlow = true
        )
    }

    private class FakeAppUpdateProvider(
        var nextResult: UpdateCheckResult
    ) : AppUpdateProvider {
        override val channel: DistributionChannel = DistributionChannel.GOOGLE_PLAY
        var checkCount: Int = 0
        private var listener: ((ProviderInstallProgress) -> Unit)? = null

        override suspend fun checkForUpdate(): UpdateCheckResult {
            checkCount++
            return nextResult
        }

        override fun startUpdateFlow(
            info: AppUpdateInfoModel,
            launcher: ActivityResultLauncher<IntentSenderRequest>,
            context: Context
        ): Boolean = true

        override suspend fun completeFlexibleUpdate(): Result<Unit> = Result.success(Unit)

        override fun registerInstallListener(onStateChanged: (ProviderInstallProgress) -> Unit) {
            listener = onStateChanged
        }

        override fun unregisterInstallListener() {
            listener = null
        }

        fun emitProgress(progress: ProviderInstallProgress) {
            listener?.invoke(progress)
        }
    }

    private object NoOpLauncher : ActivityResultLauncher<IntentSenderRequest>() {
        override fun launch(input: IntentSenderRequest, options: androidx.core.app.ActivityOptionsCompat?) = Unit
        override fun unregister() = Unit
        override val contract: androidx.activity.result.contract.ActivityResultContract<IntentSenderRequest, *>
            get() = androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    }
}
