package com.example.obd2

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

interface ObdTransport {
    val transportType: ObdTransportType
    val connectionState: StateFlow<ObdConnectionState>
    val liveSnapshot: StateFlow<ObdLiveSnapshot?>

    suspend fun connect(device: ObdDeviceInfo? = null)
    suspend fun disconnect()
    suspend fun readDtcCodes(): Result<List<String>>
}

/**
 * Simulador OBD2 explícito e determinístico para testes sem veículo físico.
 * Toda leitura emitida é marcada com isSimulated = true.
 */
class SimulatedObd2Transport : ObdTransport {
    override val transportType: ObdTransportType = ObdTransportType.SIMULATOR

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pollingJob: Job? = null
    private var tickCount = 0

    private val _scenario = MutableStateFlow(SimulatorScenario.URBAN_NORMAL)
    val scenario: StateFlow<SimulatorScenario> = _scenario.asStateFlow()

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    private val _liveSnapshot = MutableStateFlow<ObdLiveSnapshot?>(null)
    override val liveSnapshot: StateFlow<ObdLiveSnapshot?> = _liveSnapshot.asStateFlow()

    fun setScenario(newScenario: SimulatorScenario) {
        _scenario.value = newScenario
        tickCount = 0
    }

    override suspend fun connect(device: ObdDeviceInfo?) {
        pollingJob?.cancel()
        _connectionState.value = ObdConnectionState.Connecting(
            deviceName = "Simulador CoIA ELM327",
            transportType = ObdTransportType.SIMULATOR
        )
        delay(350)
        _connectionState.value = ObdConnectionState.InitializingProtocol("Simulador CoIA ELM327")
        delay(300)

        val supported = setOf(
            ObdPid.RPM,
            ObdPid.SPEED,
            ObdPid.COOLANT_TEMP,
            ObdPid.ENGINE_LOAD,
            ObdPid.THROTTLE_POS,
            ObdPid.INTAKE_PRESSURE,
            ObdPid.CONTROL_MODULE_VOLTAGE,
            ObdPid.SHORT_TERM_FUEL_TRIM
        )

        _connectionState.value = ObdConnectionState.Connected(
            deviceName = "Simulador CoIA ELM327",
            transportType = ObdTransportType.SIMULATOR,
            protocolName = "SIMULADO • ISO 15765-4 (CAN 500kbps)",
            isSimulated = true,
            supportedPidsCount = supported.size
        )

        pollingJob = scope.launch {
            while (isActive) {
                tickCount++
                _liveSnapshot.value = generateSnapshot(tickCount, _scenario.value, supported)
                delay(1_000L)
            }
        }
    }

    override suspend fun disconnect() {
        pollingJob?.cancel()
        pollingJob = null
        _liveSnapshot.value = null
        _connectionState.value = ObdConnectionState.Disconnected
    }

    override suspend fun readDtcCodes(): Result<List<String>> {
        if (_connectionState.value !is ObdConnectionState.Connected) {
            return Result.failure(IllegalStateException("Simulador OBD2 não está conectado."))
        }
        delay(350)
        return when (_scenario.value) {
            SimulatorScenario.MISFIRE_DTC -> Result.success(listOf("P0301"))
            SimulatorScenario.OVERHEATING_WARNING -> Result.success(listOf("P0115"))
            SimulatorScenario.LOW_BATTERY -> Result.success(listOf("P0562"))
            else -> Result.success(emptyList())
        }
    }

    private fun generateSnapshot(
        tick: Int,
        scenario: SimulatorScenario,
        supported: Set<ObdPid>
    ): ObdLiveSnapshot {
        val wave = sin(tick * 0.35)
        val jitter = Random.nextInt(-35, 36)

        return when (scenario) {
            SimulatorScenario.URBAN_NORMAL -> {
                val speed = (34 + (wave * 24).toInt()).coerceIn(0, 68)
                val rpm = if (speed < 4) 790 + jitter else (1650 + speed * 26 + jitter).coerceIn(760, 3200)
                val throttle = if (speed < 4) 12 else (19 + (wave * 11).toInt()).coerceIn(12, 42)
                val load = (24 + (throttle * 0.85).toInt()).coerceIn(18, 65)
                ObdLiveSnapshot(
                    rpm = rpm,
                    speedKmh = speed,
                    coolantTempC = (89 + (tick % 4) / 2).coerceIn(88, 93),
                    engineLoadPct = load,
                    throttlePosPct = throttle,
                    intakePressureKpa = (36 + load / 2).coerceIn(30, 96),
                    batteryVoltage = 14.1f,
                    shortTermFuelTrimPct = (wave * 2.5).toFloat(),
                    supportedPids = supported,
                    isSimulated = true,
                    protocolName = "SIMULADO • CAN 500kbps",
                    dataQualityNote = "Dados fictícios gerados pelo simulador urbano"
                )
            }

            SimulatorScenario.HIGHWAY_CRUISE -> {
                val speed = (98 + (wave * 7).toInt()).coerceIn(88, 108)
                val rpm = (2650 + (wave * 160).toInt() + jitter / 2).coerceIn(2300, 3100)
                ObdLiveSnapshot(
                    rpm = rpm,
                    speedKmh = speed,
                    coolantTempC = 90,
                    engineLoadPct = (36 + (wave * 8).toInt()).coerceIn(28, 48),
                    throttlePosPct = (26 + (wave * 5).toInt()).coerceIn(20, 35),
                    intakePressureKpa = 58,
                    batteryVoltage = 14.2f,
                    shortTermFuelTrimPct = (wave * 1.4).toFloat(),
                    supportedPids = supported,
                    isSimulated = true,
                    protocolName = "SIMULADO • CAN 500kbps",
                    dataQualityNote = "Dados fictícios em regime de estrada"
                )
            }

            SimulatorScenario.COLD_START -> {
                val temp = (34 + tick * 2).coerceAtMost(84)
                val rpm = (1180 - tick * 12).coerceAtLeast(810) + jitter / 2
                ObdLiveSnapshot(
                    rpm = rpm,
                    speedKmh = 0,
                    coolantTempC = temp,
                    engineLoadPct = 29,
                    throttlePosPct = 15,
                    intakePressureKpa = 39,
                    batteryVoltage = 14.3f,
                    shortTermFuelTrimPct = 3.8f,
                    supportedPids = supported,
                    isSimulated = true,
                    protocolName = "SIMULADO • CAN 500kbps",
                    dataQualityNote = "Dados fictícios de aquecimento inicial"
                )
            }

            SimulatorScenario.OVERHEATING_WARNING -> {
                val temp = (103 + (tick % 8)).coerceAtMost(112)
                ObdLiveSnapshot(
                    rpm = 2250 + jitter,
                    speedKmh = 42,
                    coolantTempC = temp,
                    engineLoadPct = 68,
                    throttlePosPct = 34,
                    intakePressureKpa = 72,
                    batteryVoltage = 13.8f,
                    shortTermFuelTrimPct = 4.2f,
                    supportedPids = supported,
                    isSimulated = true,
                    protocolName = "SIMULADO • CAN 500kbps",
                    dataQualityNote = "Cenário simulado de superaquecimento"
                )
            }

            SimulatorScenario.MISFIRE_DTC -> {
                ObdLiveSnapshot(
                    rpm = (820 + (wave * 140).toInt() + Random.nextInt(-90, 95)).coerceAtLeast(620),
                    speedKmh = 28,
                    coolantTempC = 91,
                    engineLoadPct = 49,
                    throttlePosPct = 24,
                    intakePressureKpa = 52,
                    batteryVoltage = 13.9f,
                    shortTermFuelTrimPct = 8.9f,
                    supportedPids = supported,
                    isSimulated = true,
                    protocolName = "SIMULADO • CAN 500kbps",
                    dataQualityNote = "Cenário simulado com falha P0301"
                )
            }

            SimulatorScenario.LOW_BATTERY -> {
                ObdLiveSnapshot(
                    rpm = 780 + jitter / 2,
                    speedKmh = 0,
                    coolantTempC = 86,
                    engineLoadPct = 22,
                    throttlePosPct = 12,
                    intakePressureKpa = 34,
                    batteryVoltage = 11.5f + (wave * 0.2f).toFloat(),
                    shortTermFuelTrimPct = 1.2f,
                    supportedPids = supported,
                    isSimulated = true,
                    protocolName = "SIMULADO • CAN 500kbps",
                    dataQualityNote = "Cenário simulado de tensão baixa"
                )
            }
        }
    }
}
