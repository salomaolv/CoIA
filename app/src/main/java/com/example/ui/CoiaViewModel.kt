package com.example.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.CoiaApplication
import com.example.ai.AiContextBuilder
import com.example.ai.CopilotAiRepository
import com.example.ai.CopilotExecutionTier
import com.example.ai.CopilotRoutingPolicy
import com.example.ai.CopilotStreamEvent
import com.example.ai.ThrottleDecision
import kotlinx.coroutines.delay
import com.example.data.local.AlertEntity
import com.example.data.local.CompactMemoryEntity
import com.example.data.local.CopilotMessageEntity
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.local.DiagnosticStatus
import com.example.data.local.DriverProfileEntity
import com.example.data.local.DrivingFrequency
import com.example.data.local.ExplanationStyle
import com.example.data.local.KnowledgeLevel
import com.example.data.local.MaintenanceEntity
import com.example.data.local.TelemetryReadingEntity
import com.example.data.local.TripEntity
import com.example.data.local.UsagePurpose
import com.example.data.local.VehicleEntity
import com.example.data.prefs.BtConnectionPreference
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.CoiaRepository
import com.example.domain.LocalDiagnosticsEngine
import com.example.domain.TelemetryAggregate
import com.example.domain.VehicleMonitoringSummary
import com.example.obd2.DtcKnowledgeBase
import com.example.obd2.Obd2Manager
import com.example.obd2.ObdConnectionState
import com.example.obd2.ObdDeviceInfo
import com.example.obd2.ObdLiveSnapshot
import com.example.obd2.ObdPid
import com.example.obd2.SimulatorScenario
import com.example.update.AppUpdateCoordinator
import com.example.update.AppUpdateInfoModel
import com.example.update.AppUpdateUiState
import com.example.update.DistributionChannel
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface CopilotStreamUiState {
    data object Idle : CopilotStreamUiState
    data object Loading : CopilotStreamUiState
    data class Streaming(val partialText: String) : CopilotStreamUiState
    data class Error(val message: String) : CopilotStreamUiState
}

data class ActiveTripTracker(
    val isRecording: Boolean = false,
    val startTimeMs: Long = 0L,
    val distanceKm: Float = 0f,
    val sampleCount: Int = 0,
    val speedSum: Int = 0,
    val rpmSum: Long = 0L,
    val maxRpm: Int = 0,
    val coolantSum: Int = 0,
    val fuelLitersEstimate: Float = 0f,
    val isSimulated: Boolean = false
)

data class CoiaMainUiState(
    val preferences: UserPreferences = UserPreferences(),
    val driverProfile: DriverProfileEntity? = null,
    val vehicles: List<VehicleEntity> = emptyList(),
    val activeVehicle: VehicleEntity? = null,
    val connectionState: ObdConnectionState = ObdConnectionState.Disconnected,
    val liveSnapshot: ObdLiveSnapshot? = null,
    val discoveredDevices: List<ObdDeviceInfo> = emptyList(),
    val simulatorScenario: SimulatorScenario = SimulatorScenario.URBAN_NORMAL,
    val recentReadings: List<TelemetryReadingEntity> = emptyList(),
    val telemetryAggregate: TelemetryAggregate? = null,
    val monitoringSummary: VehicleMonitoringSummary = LocalDiagnosticsEngine.evaluateMonitoringSummary(
        null, emptyList(), emptyList(), null, false
    ),
    val trips: List<TripEntity> = emptyList(),
    val diagnostics: List<DiagnosticRecordEntity> = emptyList(),
    val alerts: List<AlertEntity> = emptyList(),
    val maintenances: List<MaintenanceEntity> = emptyList(),
    val copilotMessages: List<CopilotMessageEntity> = emptyList(),
    val compactMemories: List<CompactMemoryEntity> = emptyList(),
    val copilotStreamState: CopilotStreamUiState = CopilotStreamUiState.Idle,
    val selectedTelemetryPids: Set<ObdPid> = setOf(ObdPid.RPM, ObdPid.COOLANT_TEMP, ObdPid.SPEED),
    val activeTripTracker: ActiveTripTracker = ActiveTripTracker(),
    val statusBannerMessage: String? = null,
    val isScanningDtc: Boolean = false,
    val appUpdateState: AppUpdateUiState = AppUpdateUiState.Idle,
    val distributionChannel: DistributionChannel = DistributionChannel.GOOGLE_PLAY
)

@OptIn(ExperimentalCoroutinesApi::class)
class CoiaViewModel(
    private val appContext: Context,
    private val repository: CoiaRepository,
    private val prefsRepo: UserPreferencesRepository,
    val obd2Manager: Obd2Manager,
    private val aiRepository: CopilotAiRepository,
    private val updateCoordinator: AppUpdateCoordinator = AppUpdateCoordinator(appContext, prefsRepo)
) : ViewModel() {

    private val _selectedTelemetryPids = MutableStateFlow(
        setOf(ObdPid.RPM, ObdPid.COOLANT_TEMP, ObdPid.SPEED)
    )
    private val _copilotStreamState = MutableStateFlow<CopilotStreamUiState>(CopilotStreamUiState.Idle)
    private val _activeTripTracker = MutableStateFlow(ActiveTripTracker())
    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    private val _isScanningDtc = MutableStateFlow(false)

    private var lastPersistedTelemetryMs = 0L
    private var lastSnapshotTimestampMs = 0L
    private var copilotJob: Job? = null

    private val activeVehicleFlow: StateFlow<VehicleEntity?> = combine(
        repository.observeVehicles(),
        prefsRepo.preferencesFlow
    ) { vehicles, prefs ->
        vehicles.firstOrNull { it.id == prefs.activeVehicleId } ?: vehicles.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val vehicleTelemetryFlow = activeVehicleFlow.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else repository.observeRecentReadings(v.id, 60)
    }
    private val vehicleTripsFlow = activeVehicleFlow.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else repository.observeTrips(v.id)
    }
    private val vehicleDiagnosticsFlow = activeVehicleFlow.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else repository.observeDiagnostics(v.id)
    }
    private val vehicleAlertsFlow = activeVehicleFlow.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else repository.observeAlerts(v.id)
    }
    private val vehicleMaintenancesFlow = activeVehicleFlow.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else repository.observeMaintenances(v.id)
    }
    private val vehicleMessagesFlow = activeVehicleFlow.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else repository.observeCopilotMessages(v.id)
    }
    private val vehicleMemoriesFlow = activeVehicleFlow.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else repository.observeCompactMemories(v.id)
    }

    private val baseStateFlow = combine(
        prefsRepo.preferencesFlow,
        repository.observeDriverProfile(),
        repository.observeVehicles(),
        activeVehicleFlow,
        obd2Manager.connectionState
    ) { prefs, driver, vehicles, activeVehicle, connState ->
        BaseSlice(prefs, driver, vehicles, activeVehicle, connState)
    }

    private val liveObdFlow = combine(
        obd2Manager.liveSnapshot,
        obd2Manager.discoveredDevices,
        obd2Manager.simulatorScenario,
        vehicleTelemetryFlow,
        vehicleTripsFlow
    ) { snapshot, devices, scenario, readings, trips ->
        LiveSlice(snapshot, devices, scenario, readings, trips)
    }

    private val recordsFlow = combine(
        vehicleDiagnosticsFlow,
        vehicleAlertsFlow,
        vehicleMaintenancesFlow,
        vehicleMessagesFlow,
        vehicleMemoriesFlow
    ) { dtcs, alerts, maintenances, messages, memories ->
        RecordsSlice(dtcs, alerts, maintenances, messages, memories)
    }

    private val uiInteractionFlow = combine(
        _selectedTelemetryPids,
        _copilotStreamState,
        _activeTripTracker,
        _statusBannerMessage,
        _isScanningDtc
    ) { pids, stream, trip, banner, scanning ->
        UiSlice(pids, stream, trip, banner, scanning)
    }

    val uiState: StateFlow<CoiaMainUiState> = combine(
        baseStateFlow,
        liveObdFlow,
        recordsFlow,
        uiInteractionFlow,
        updateCoordinator.updateState
    ) { base, live, records, ui, appUpdateState ->
        val activeDtcs = records.diagnostics.filter { it.status == DiagnosticStatus.ACTIVE.name }
        val aggregate = LocalDiagnosticsEngine.aggregateReadings(live.readings)
        val summary = LocalDiagnosticsEngine.evaluateMonitoringSummary(
            snapshot = live.snapshot,
            activeDtcs = activeDtcs,
            alerts = records.alerts,
            vehicle = base.activeVehicle,
            isAdvancedMode = base.prefs.isAdvancedMode
        )

        CoiaMainUiState(
            preferences = base.prefs,
            driverProfile = base.driverProfile,
            vehicles = base.vehicles,
            activeVehicle = base.activeVehicle,
            connectionState = base.connectionState,
            liveSnapshot = live.snapshot,
            discoveredDevices = live.devices,
            simulatorScenario = live.scenario,
            recentReadings = live.readings,
            telemetryAggregate = aggregate,
            monitoringSummary = summary,
            trips = live.trips,
            diagnostics = records.diagnostics,
            alerts = records.alerts,
            maintenances = records.maintenances,
            copilotMessages = records.messages,
            compactMemories = records.memories,
            copilotStreamState = ui.copilotStreamState,
            selectedTelemetryPids = ui.selectedPids,
            activeTripTracker = ui.activeTripTracker,
            statusBannerMessage = ui.banner,
            isScanningDtc = ui.isScanningDtc,
            appUpdateState = appUpdateState,
            distributionChannel = updateCoordinator.activeChannel
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CoiaMainUiState())

    init {
        observeTelemetryForPersistenceAndTrips()
        updateCoordinator.attachInstallListener(viewModelScope)
        viewModelScope.launch {
            updateCoordinator.checkForUpdatesIfDue(
                force = false,
                isNetworkAvailable = isInternetAvailable()
            )
        }
    }

    override fun onCleared() {
        updateCoordinator.release()
        super.onCleared()
    }

    private fun observeTelemetryForPersistenceAndTrips() {
        viewModelScope.launch {
            obd2Manager.liveSnapshot.collect { snapshot ->
                if (snapshot == null) return@collect
                val vehicle = activeVehicleFlow.value ?: return@collect

                val now = snapshot.timestamp
                val dtHours = if (lastSnapshotTimestampMs > 0L) {
                    ((now - lastSnapshotTimestampMs).coerceIn(100L, 5_000L)) / 3_600_000f
                } else {
                    1f / 3_600f
                }
                lastSnapshotTimestampMs = now

                // Atualiza rastreador de viagem ativo
                val currentTrip = _activeTripTracker.value
                if (currentTrip.isRecording) {
                    val speed = snapshot.speedKmh ?: 0
                    val rpm = snapshot.rpm ?: 0
                    val load = snapshot.engineLoadPct ?: 25
                    val coolant = snapshot.coolantTempC ?: 85
                    val deltaDist = speed * dtHours
                    // Estimativa simples de consumo instantâneo baseada em carga e RPM
                    val estLitersPerHour = (0.7f + (rpm / 3000f) * (load / 100f) * 6.5f)
                    val deltaFuel = estLitersPerHour * dtHours

                    _activeTripTracker.value = currentTrip.copy(
                        distanceKm = currentTrip.distanceKm + deltaDist,
                        sampleCount = currentTrip.sampleCount + 1,
                        speedSum = currentTrip.speedSum + speed,
                        rpmSum = currentTrip.rpmSum + rpm,
                        maxRpm = max(currentTrip.maxRpm, rpm),
                        coolantSum = currentTrip.coolantSum + coolant,
                        fuelLitersEstimate = currentTrip.fuelLitersEstimate + deltaFuel,
                        isSimulated = currentTrip.isSimulated || snapshot.isSimulated
                    )
                }

                // Downsampling para Room: persiste a cada 4 segundos para economizar armazenamento e bateria
                if (now - lastPersistedTelemetryMs >= 4_000L) {
                    lastPersistedTelemetryMs = now
                    repository.saveTelemetryReading(
                        TelemetryReadingEntity(
                            vehicleId = vehicle.id,
                            timestamp = now,
                            rpm = snapshot.rpm,
                            speedKmh = snapshot.speedKmh,
                            coolantTempC = snapshot.coolantTempC,
                            engineLoadPct = snapshot.engineLoadPct,
                            throttlePosPct = snapshot.throttlePosPct,
                            intakePressureKpa = snapshot.intakePressureKpa,
                            batteryVoltage = snapshot.batteryVoltage,
                            shortTermFuelTrimPct = snapshot.shortTermFuelTrimPct,
                            isSimulated = snapshot.isSimulated,
                            sourceProtocol = snapshot.protocolName
                        )
                    )

                    // Atualiza PIDs suportados conhecidos no veículo
                    val pidCsv = snapshot.supportedPids.joinToString(",") { it.code }
                    if (pidCsv.isNotBlank() && pidCsv != vehicle.supportedPidsCsv) {
                        repository.saveVehicle(
                            vehicle.copy(
                                supportedPidsCsv = pidCsv,
                                protocolHint = snapshot.protocolName
                            )
                        )
                    }

                    // Avalia alertas determinísticos locais
                    val recentAlerts = uiState.value.alerts
                    val newAlert = LocalDiagnosticsEngine.detectLocalAlerts(snapshot, vehicle, recentAlerts)
                    if (newAlert != null) {
                        repository.saveAlert(newAlert)
                    }
                }
            }
        }
    }

    fun clearBanner() {
        _statusBannerMessage.value = null
    }

    fun showBanner(message: String) {
        _statusBannerMessage.value = message
    }

    // --- Onboarding & Perfil ---
    fun completeOnboarding(
        driverName: String,
        knowledgeLevel: KnowledgeLevel,
        usagePurpose: UsagePurpose,
        drivingFrequency: DrivingFrequency,
        explanationStyle: ExplanationStyle,
        interests: List<String>,
        vehicleNickname: String,
        brand: String,
        model: String,
        year: Int,
        engineSpec: String,
        fuelType: String,
        odometerKm: Int,
        startSimulatorImmediately: Boolean
    ) {
        viewModelScope.launch {
            val profile = DriverProfileEntity(
                id = 1L,
                name = driverName.ifBlank { "Motorista" },
                knowledgeLevel = knowledgeLevel.name,
                usagePurpose = usagePurpose.name,
                drivingFrequency = drivingFrequency.name,
                explanationStyle = explanationStyle.name,
                interestsCsv = interests.joinToString(","),
                onboardingCompleted = true
            )
            repository.saveDriverProfile(profile)

            val vehicleId = repository.saveVehicle(
                VehicleEntity(
                    nickname = vehicleNickname.ifBlank { "$brand $model" },
                    brand = brand.trim(),
                    model = model.trim(),
                    year = year,
                    engineSpec = engineSpec.trim(),
                    fuelType = fuelType.trim(),
                    odometerKm = odometerKm
                )
            )
            prefsRepo.setActiveVehicleId(vehicleId)

            if (startSimulatorImmediately) {
                obd2Manager.connectSimulator(SimulatorScenario.URBAN_NORMAL)
            }
        }
    }

    fun updateDriverProfile(profile: DriverProfileEntity) {
        viewModelScope.launch {
            repository.saveDriverProfile(profile)
            showBanner("Perfil do motorista atualizado.")
        }
    }

    fun deleteDriverLearningAndProfile() {
        viewModelScope.launch {
            repository.resetDriverProfile()
            activeVehicleFlow.value?.let { repository.clearCompactMemories(it.id) }
            showBanner("Perfil e memória local redefinidos.")
        }
    }

    // --- Veículo & Manutenção ---
    fun selectActiveVehicle(vehicleId: Long) {
        viewModelScope.launch {
            prefsRepo.setActiveVehicleId(vehicleId)
        }
    }

    fun saveVehicle(vehicle: VehicleEntity) {
        viewModelScope.launch {
            val id = repository.saveVehicle(vehicle)
            if (uiState.value.activeVehicle == null || vehicle.id == 0L) {
                prefsRepo.setActiveVehicleId(id)
            }
            showBanner("Dados do veículo salvos.")
        }
    }

    fun deleteVehicle(vehicleId: Long) {
        viewModelScope.launch {
            repository.deleteVehicle(vehicleId)
            val remaining = repository.getLatestVehicle()
            prefsRepo.setActiveVehicleId(remaining?.id ?: 0L)
            showBanner("Veículo removido.")
        }
    }

    fun addMaintenance(
        serviceType: String,
        description: String,
        odometerKm: Int,
        costBrl: Double?,
        nextDueKm: Int?
    ) {
        val vehicle = activeVehicleFlow.value ?: return
        viewModelScope.launch {
            repository.saveMaintenance(
                MaintenanceEntity(
                    vehicleId = vehicle.id,
                    serviceType = serviceType.trim(),
                    description = description.trim(),
                    odometerKm = odometerKm,
                    costBrl = costBrl,
                    nextDueKm = nextDueKm
                )
            )
            if (odometerKm > vehicle.odometerKm) {
                repository.saveVehicle(vehicle.copy(odometerKm = odometerKm))
            }
            repository.upsertCompactMemory(
                vehicleId = vehicle.id,
                key = "last_maintenance",
                summaryText = "Última manutenção: $serviceType aos $odometerKm km."
            )
            showBanner("Manutenção registrada no histórico do veículo.")
        }
    }

    // --- Preferências ---
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setAdvancedMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAdvancedMode(enabled) }
    }

    fun setBtPreference(pref: BtConnectionPreference) {
        viewModelScope.launch { prefsRepo.setBtPreference(pref) }
    }

    fun setShareTelemetryWithAi(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShareTelemetryWithAi(enabled) }
    }

    fun setSaveTripHistory(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSaveTripHistory(enabled) }
    }

    fun requestOptionalCloudSync() {
        val vehicle = activeVehicleFlow.value ?: return
        viewModelScope.launch {
            val result = repository.cloudSyncPort.requestOptionalSync(vehicle.id)
            showBanner(result.exceptionOrNull()?.message ?: "Sincronização concluída.")
        }
    }

    // --- OBD2 & Simulador ---
    fun startSimulator(scenario: SimulatorScenario = uiState.value.simulatorScenario) {
        viewModelScope.launch {
            obd2Manager.connectSimulator(scenario)
        }
    }

    fun changeSimulatorScenario(scenario: SimulatorScenario) {
        obd2Manager.selectSimulatorScenario(scenario)
    }

    fun scanBluetoothDevices() {
        obd2Manager.refreshAvailableDevices(uiState.value.preferences.btPreference)
    }

    fun connectToBluetoothDevice(device: ObdDeviceInfo) {
        viewModelScope.launch {
            obd2Manager.connectDevice(device)
        }
    }

    fun disconnectObd2() {
        viewModelScope.launch {
            if (_activeTripTracker.value.isRecording) {
                stopAndSaveTrip()
            }
            obd2Manager.disconnect()
        }
    }

    fun toggleTelemetryPid(pid: ObdPid) {
        val current = _selectedTelemetryPids.value.toMutableSet()
        if (pid in current && current.size > 1) {
            current.remove(pid)
        } else {
            current.add(pid)
        }
        _selectedTelemetryPids.value = current
    }

    // --- Viagens ---
    fun startTripRecording() {
        val snapshot = obd2Manager.liveSnapshot.value
        if (snapshot == null) {
            showBanner("Conecte o OBD2 ou o Simulador antes de iniciar uma viagem.")
            return
        }
        _activeTripTracker.value = ActiveTripTracker(
            isRecording = true,
            startTimeMs = System.currentTimeMillis(),
            isSimulated = snapshot.isSimulated
        )
    }

    fun stopAndSaveTrip() {
        val tracker = _activeTripTracker.value
        if (!tracker.isRecording) return
        _activeTripTracker.value = ActiveTripTracker()

        val vehicle = activeVehicleFlow.value ?: return
        if (!uiState.value.preferences.saveTripHistory) {
            showBanner("Viagem encerrada (histórico desativado nas configurações de privacidade).")
            return
        }

        viewModelScope.launch {
            val endTime = System.currentTimeMillis()
            val durationMin = (((endTime - tracker.startTimeMs) / 60_000L).toInt()).coerceAtLeast(1)
            val samples = tracker.sampleCount.coerceAtLeast(1)
            val distance = tracker.distanceKm.coerceAtLeast(0.1f)
            val fuel = tracker.fuelLitersEstimate.coerceAtLeast(0.02f)
            val kmPerL = (distance / fuel).coerceIn(2.0f, 35.0f)

            val trip = TripEntity(
                vehicleId = vehicle.id,
                startTime = tracker.startTimeMs,
                endTime = endTime,
                distanceKm = (distance * 10f).roundToInt() / 10f,
                durationMinutes = durationMin,
                avgSpeedKmh = tracker.speedSum / samples,
                maxRpm = tracker.maxRpm,
                avgRpm = (tracker.rpmSum / samples).toInt(),
                avgCoolantC = tracker.coolantSum / samples,
                estimatedFuelLiters = (fuel * 100f).roundToInt() / 100f,
                estimatedConsumptionKmL = (kmPerL * 10f).roundToInt() / 10f,
                isSimulated = tracker.isSimulated,
                summaryNote = if (tracker.isSimulated) "Trajeto simulado para validação" else "Trajeto monitorado via OBD2"
            )
            repository.saveTrip(trip)

            // Aprendizado progressivo não moralista do perfil do motorista
            val profile = repository.getDriverProfile()
            val allTrips = repository.getRecentTrips(vehicle.id, 20)
            if (profile != null) {
                val updatedProfile = LocalDiagnosticsEngine.updateDriverLearning(profile, allTrips)
                repository.saveDriverProfile(updatedProfile)
            }
            showBanner("Viagem salva: ${trip.distanceKm} km • ${trip.estimatedConsumptionKmL} km/L est.")
        }
    }

    // --- Diagnóstico (DTCs) & Alertas ---
    fun scanDtcs() {
        val vehicle = activeVehicleFlow.value ?: return
        viewModelScope.launch {
            _isScanningDtc.value = true
            val result = obd2Manager.readActiveDtcs()
            _isScanningDtc.value = false

            result.onSuccess { codes ->
                if (codes.isEmpty()) {
                    showBanner("Nenhum código de falha (DTC) ativo retornado pela ECU.")
                } else {
                    val isSim = obd2Manager.liveSnapshot.value?.isSimulated ?: false
                    val existingActive = repository.getActiveDiagnostics(vehicle.id).map { it.dtcCode }.toSet()
                    var addedCount = 0
                    for (code in codes) {
                        if (code !in existingActive) {
                            val info = DtcKnowledgeBase.lookup(code)
                            repository.saveDiagnostic(
                                DiagnosticRecordEntity(
                                    vehicleId = vehicle.id,
                                    dtcCode = info.code,
                                    title = info.title,
                                    description = "${info.simpleDescription}\n\nDetalhe técnico: ${info.technicalDescription}",
                                    possibleCauses = info.possibleCauses.joinToString("\n• ", prefix = "• "),
                                    severity = info.severity.name,
                                    recommendedSteps = info.recommendedSteps,
                                    limitationsNote = info.limitationsNote,
                                    status = DiagnosticStatus.ACTIVE.name,
                                    isSimulated = isSim
                                )
                            )
                            addedCount++
                        }
                    }
                    showBanner(
                        if (addedCount > 0) "$addedCount novo(s) código(s) DTC registrado(s)."
                        else "Códigos ativos confirmados: ${codes.joinToString(", ")}."
                    )
                }
            }.onFailure { err ->
                showBanner(err.message ?: "Falha ao consultar códigos DTC.")
            }
        }
    }

    fun markDiagnosticResolved(id: Long) {
        viewModelScope.launch {
            repository.markDiagnosticResolved(id)
            showBanner("Registro marcado como resolvido no histórico.")
        }
    }

    fun acknowledgeAlert(alertId: Long) {
        viewModelScope.launch {
            repository.acknowledgeAlert(alertId)
        }
    }

    // --- Copiloto IA (Arquitetura Híbrida + Governança Invisível de Custos) ---
    fun sendCopilotMessage(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank()) return
        val vehicle = activeVehicleFlow.value ?: return
        val prefs = uiState.value.preferences

        copilotJob?.cancel()
        copilotJob = viewModelScope.launch {
            repository.saveCopilotMessage(
                CopilotMessageEntity(
                    vehicleId = vehicle.id,
                    role = "user",
                    content = trimmed
                )
            )

            val profile = repository.getDriverProfile()
            val recentReadings = repository.getRecentReadings(vehicle.id, 30)
            val aggregate = LocalDiagnosticsEngine.aggregateReadings(recentReadings)
            val activeDtcs = repository.getActiveDiagnostics(vehicle.id)
            val recentMaint = repository.getRecentMaintenances(vehicle.id)
            val memories = uiState.value.compactMemories
            val recentMessages = repository.getRecentCopilotMessages(vehicle.id, 12)
            val liveSnapshot = obd2Manager.liveSnapshot.value

            val isOnline = isInternetAvailable()
            val executionTier = CopilotRoutingPolicy.selectExecutionTier(
                question = trimmed,
                activeDtcs = activeDtcs,
                isOnline = isOnline,
                prefs = prefs,
                hasLiveSnapshot = liveSnapshot != null
            )

            if (executionTier == CopilotExecutionTier.LOCAL_DETERMINISTIC) {
                val localText = LocalDiagnosticsEngine.buildOfflineGuidance(
                    question = trimmed,
                    vehicle = vehicle,
                    profile = profile,
                    aggregate = aggregate,
                    activeDtcs = activeDtcs,
                    isOffline = !isOnline,
                    liveSnapshot = liveSnapshot
                )
                repository.saveCopilotMessage(
                    CopilotMessageEntity(
                        vehicleId = vehicle.id,
                        role = "model",
                        content = localText,
                        contextTag = "tier=LOCAL_DETERMINISTIC",
                        isOfflineFallback = !isOnline
                    )
                )
                _copilotStreamState.value = CopilotStreamUiState.Idle
                return@launch
            }

            when (val throttle = CopilotRoutingPolicy.evaluateThrottleAndBudget(prefs)) {
                is ThrottleDecision.CooldownWait -> {
                    _copilotStreamState.value = CopilotStreamUiState.Loading
                    delay(throttle.waitMs)
                }
                is ThrottleDecision.SoftFallbackToLocal -> {
                    val softFallbackText = LocalDiagnosticsEngine.buildOfflineGuidance(
                        question = trimmed,
                        vehicle = vehicle,
                        profile = profile,
                        aggregate = aggregate,
                        activeDtcs = activeDtcs,
                        isOffline = false,
                        liveSnapshot = liveSnapshot
                    )
                    repository.saveCopilotMessage(
                        CopilotMessageEntity(
                            vehicleId = vehicle.id,
                            role = "model",
                            content = softFallbackText,
                            contextTag = "tier=LOCAL_DETERMINISTIC",
                            isOfflineFallback = false
                        )
                    )
                    _copilotStreamState.value = CopilotStreamUiState.Idle
                    return@launch
                }
                ThrottleDecision.Allowed -> Unit
            }

            // Economia de tokens: só envia cabeçalho completo no início da conversa e seleciona apenas contexto pertinente
            val isFirstTurnInHistory = recentMessages.size <= 1
            val trimmedHistory = CopilotRoutingPolicy.trimHistoryToBudget(
                messages = recentMessages.dropLast(1),
                maxTurns = prefs.planTier.maxHistoryTurns,
                maxTotalChars = 2_400
            )
            val compactContext = AiContextBuilder.buildCompactVehicleAndDriverSnapshot(
                vehicle = vehicle,
                profile = profile,
                liveSnapshot = liveSnapshot,
                aggregate = aggregate,
                activeDtcs = activeDtcs,
                recentMaintenances = recentMaint,
                memories = memories,
                includeTelemetry = prefs.shareTelemetryWithAi,
                includeFullProfileHeader = isFirstTurnInHistory,
                userQuestion = trimmed
            )

            _copilotStreamState.value = CopilotStreamUiState.Loading

            aiRepository.sendCopilotMessageStream(
                compactContext = compactContext,
                userQuestion = trimmed,
                trimmedHistory = trimmedHistory,
                executionTier = executionTier,
                maxOutputTokens = prefs.planTier.maxOutputTokens
            ).collect { event ->
                when (event) {
                    is CopilotStreamEvent.Delta -> {
                        _copilotStreamState.value = CopilotStreamUiState.Streaming(event.accumulatedText)
                    }
                    is CopilotStreamEvent.Completed -> {
                        _copilotStreamState.value = CopilotStreamUiState.Idle
                        prefsRepo.recordAiUsage(
                            inputTokens = event.tokenUsage.inputTokens,
                            outputTokens = event.tokenUsage.outputTokens,
                            thoughtTokens = event.tokenUsage.thoughtTokens
                        )
                        val encodedSources = event.sources.take(3).joinToString(";;") { src ->
                            val cleanTitle = src.title.replace("|", " ").replace("::", " ").replace(";;", " ").trim()
                            val cleanUri = src.uri.replace("|", "").replace(";;", "").trim()
                            "$cleanTitle::$cleanUri"
                        }
                        val metaTag = buildString {
                            append("tier=").append(executionTier.name)
                            if (encodedSources.isNotBlank()) {
                                append("|sources=").append(encodedSources)
                            }
                        }
                        repository.saveCopilotMessage(
                            CopilotMessageEntity(
                                vehicleId = vehicle.id,
                                role = "model",
                                content = event.fullText,
                                contextTag = metaTag
                            )
                        )
                        // Compacta memória de forma econômica a cada 6 mensagens (apenas dentro do orçamento)
                        if (recentMessages.size % 6 == 0) {
                            val updatedPrefs = uiState.value.preferences
                            if (updatedPrefs.dailyAiCallsUsed + 1 < updatedPrefs.planTier.dailyCopilotLimit &&
                                updatedPrefs.dailyTotalTokens + 500 < updatedPrefs.planTier.dailyTokenBudget
                            ) {
                                compactVehicleMemory(vehicle.id, trimmed, event.fullText)
                            }
                        }
                    }
                    is CopilotStreamEvent.Error -> {
                        if (event.isTransientNetworkOrQuota) {
                            val fallbackText = LocalDiagnosticsEngine.buildOfflineGuidance(
                                question = trimmed,
                                vehicle = vehicle,
                                profile = profile,
                                aggregate = aggregate,
                                activeDtcs = activeDtcs,
                                isOffline = !isInternetAvailable(),
                                liveSnapshot = liveSnapshot
                            )
                            repository.saveCopilotMessage(
                                CopilotMessageEntity(
                                    vehicleId = vehicle.id,
                                    role = "model",
                                    content = fallbackText,
                                    contextTag = "tier=LOCAL_DETERMINISTIC",
                                    isOfflineFallback = !isInternetAvailable()
                                )
                            )
                            _copilotStreamState.value = CopilotStreamUiState.Idle
                        } else {
                            _copilotStreamState.value = CopilotStreamUiState.Error(
                                "Não foi possível responder agora. Tente novamente em instantes."
                            )
                        }
                    }
                }
            }
        }
    }

    private fun compactVehicleMemory(vehicleId: Long, userQ: String, modelReply: String) {
        viewModelScope.launch {
            val snippet = "Pergunta: ${userQ.take(150)} | Resumo resposta: ${modelReply.take(280)}"
            aiRepository.summarizeCompactMemory(snippet).onSuccess { summary ->
                repository.upsertCompactMemory(vehicleId, "copilot_summary", summary)
            }
        }
    }

    fun clearCopilotConversation() {
        val vehicle = activeVehicleFlow.value ?: return
        viewModelScope.launch {
            repository.clearCopilotConversation(vehicle.id)
            _copilotStreamState.value = CopilotStreamUiState.Idle
        }
    }

    // --- Gerenciamento Modular de Atualizações ---
    fun checkForUpdatesManual() {
        viewModelScope.launch {
            updateCoordinator.checkForUpdatesIfDue(
                force = true,
                isNetworkAvailable = isInternetAvailable()
            )
        }
    }

    fun onResumeSyncUpdates() {
        viewModelScope.launch {
            updateCoordinator.syncPendingPlayStateOnResume(isInternetAvailable())
        }
    }

    fun startAppUpdate(
        info: AppUpdateInfoModel,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        activityContext: Context
    ) {
        updateCoordinator.startUpdate(info, launcher, activityContext)
    }

    fun handlePlayUpdateActivityResult(resultCode: Int) {
        updateCoordinator.handleActivityUpdateResult(resultCode)
    }

    fun completeFlexibleUpdateInstall() {
        viewModelScope.launch {
            updateCoordinator.completeFlexibleInstall()
        }
    }

    fun postponeFlexibleUpdate(info: AppUpdateInfoModel) {
        viewModelScope.launch {
            updateCoordinator.postponeFlexibleUpdate(info)
        }
    }

    fun dismissUpdateError() {
        updateCoordinator.clearError()
    }

    private fun isInternetAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private data class BaseSlice(
        val prefs: UserPreferences,
        val driverProfile: DriverProfileEntity?,
        val vehicles: List<VehicleEntity>,
        val activeVehicle: VehicleEntity?,
        val connectionState: ObdConnectionState
    )

    private data class LiveSlice(
        val snapshot: ObdLiveSnapshot?,
        val devices: List<ObdDeviceInfo>,
        val scenario: SimulatorScenario,
        val readings: List<TelemetryReadingEntity>,
        val trips: List<TripEntity>
    )

    private data class RecordsSlice(
        val diagnostics: List<DiagnosticRecordEntity>,
        val alerts: List<AlertEntity>,
        val maintenances: List<MaintenanceEntity>,
        val messages: List<CopilotMessageEntity>,
        val memories: List<CompactMemoryEntity>
    )

    private data class UiSlice(
        val selectedPids: Set<ObdPid>,
        val copilotStreamState: CopilotStreamUiState,
        val activeTripTracker: ActiveTripTracker,
        val banner: String?,
        val isScanningDtc: Boolean
    )

    class Factory(private val app: CoiaApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CoiaViewModel(
                appContext = app.applicationContext,
                repository = app.coiaRepository,
                prefsRepo = app.preferencesRepository,
                obd2Manager = app.obd2Manager,
                aiRepository = app.copilotAiRepository,
                updateCoordinator = app.appUpdateCoordinator
            ) as T
        }
    }
}
