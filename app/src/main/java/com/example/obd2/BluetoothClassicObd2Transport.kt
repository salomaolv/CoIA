package com.example.obd2

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

private const val TAG = "BtClassicObd2"
private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

/**
 * Transporte real Bluetooth Classic (RFCOMM / SPP) para adaptadores ELM327.
 * Opera estritamente em modo somente leitura.
 */
class BluetoothClassicObd2Transport(
    private val bluetoothAdapter: BluetoothAdapter?
) : ObdTransport {

    override val transportType: ObdTransportType = ObdTransportType.BLUETOOTH_CLASSIC

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private var supportedPids: Set<ObdPid> = emptySet()
    private var detectedProtocol: String = "Automático"

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    private val _liveSnapshot = MutableStateFlow<ObdLiveSnapshot?>(null)
    override val liveSnapshot: StateFlow<ObdLiveSnapshot?> = _liveSnapshot.asStateFlow()

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: ObdDeviceInfo?) {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _connectionState.value = ObdConnectionState.Error("Bluetooth desativado ou indisponível neste dispositivo.")
            return
        }
        val targetInfo = device ?: run {
            _connectionState.value = ObdConnectionState.Error("Nenhum adaptador OBD2 selecionado.")
            return
        }

        pollingJob?.cancel()
        closeSocket()

        _connectionState.value = ObdConnectionState.Connecting(targetInfo.name, ObdTransportType.BLUETOOTH_CLASSIC)

        withContext(Dispatchers.IO) {
            try {
                adapter.cancelDiscovery()
                val btDevice: BluetoothDevice = adapter.getRemoteDevice(targetInfo.address)
                val btSocket = btDevice.createRfcommSocketToServiceRecord(SPP_UUID)
                btSocket.connect()

                socket = btSocket
                input = btSocket.inputStream
                output = btSocket.outputStream

                _connectionState.value = ObdConnectionState.InitializingProtocol(targetInfo.name)

                val atz = sendCommand("ATZ")
                if (atz.isBlank()) {
                    throw IOException("Adaptador não respondeu ao reset ELM327 (ATZ).")
                }
                sendCommand("ATE0") // Eco desligado
                sendCommand("ATL0") // Quebra de linha desligada
                sendCommand("ATS0") // Espaços desligados para economia
                sendCommand("ATSP0") // Protocolo automático

                val protocolRaw = sendCommand("ATDP")
                detectedProtocol = if (Elm327Parser.isErrorOrEmptyResponse(protocolRaw)) {
                    "ELM327 Automático"
                } else {
                    protocolRaw.trim().take(40)
                }

                val pidsRaw = sendCommand("0100")
                val probed = Elm327Parser.parseSupportedPids01To20(pidsRaw)
                supportedPids = if (probed.isNotEmpty()) {
                    probed
                } else {
                    // Fallback seguro de tentativa apenas nos PIDs essenciais caso 0100 retorne formato atípico
                    setOf(ObdPid.RPM, ObdPid.SPEED, ObdPid.COOLANT_TEMP, ObdPid.CONTROL_MODULE_VOLTAGE)
                }

                _connectionState.value = ObdConnectionState.Connected(
                    deviceName = targetInfo.name,
                    transportType = ObdTransportType.BLUETOOTH_CLASSIC,
                    protocolName = detectedProtocol,
                    isSimulated = false,
                    supportedPidsCount = supportedPids.size
                )

                startPollingLoop(btDevice, targetInfo.name)
            } catch (e: SecurityException) {
                Log.e(TAG, "Permissão Bluetooth ausente", e)
                closeSocket()
                _connectionState.value = ObdConnectionState.Error("Permissão de Bluetooth necessária para conectar.")
            } catch (e: Exception) {
                Log.e(TAG, "Falha ao conectar via Bluetooth Classic", e)
                closeSocket()
                _connectionState.value = ObdConnectionState.Error(
                    "Não foi possível conectar ao adaptador ${targetInfo.name}: ${e.localizedMessage ?: "verifique se a ignição está ligada"}."
                )
            }
        }
    }

    private fun startPollingLoop(btDevice: BluetoothDevice, deviceName: String) {
        pollingJob = scope.launch {
            var consecutiveErrors = 0
            while (isActive) {
                try {
                    val rpm = if (ObdPid.RPM in supportedPids) Elm327Parser.parseRpm(sendCommand("010C")) else null
                    val speed = if (ObdPid.SPEED in supportedPids) Elm327Parser.parseSpeedKmh(sendCommand("010D")) else null
                    val coolant = if (ObdPid.COOLANT_TEMP in supportedPids) Elm327Parser.parseCoolantTempC(sendCommand("0105")) else null
                    val load = if (ObdPid.ENGINE_LOAD in supportedPids) Elm327Parser.parseEngineLoadPct(sendCommand("0104")) else null
                    val throttle = if (ObdPid.THROTTLE_POS in supportedPids) Elm327Parser.parseThrottlePosPct(sendCommand("0111")) else null
                    val mapKpa = if (ObdPid.INTAKE_PRESSURE in supportedPids) Elm327Parser.parseIntakePressureKpa(sendCommand("010B")) else null
                    val stft = if (ObdPid.SHORT_TERM_FUEL_TRIM in supportedPids) Elm327Parser.parseShortTermFuelTrimPct(sendCommand("0106")) else null
                    val voltage = Elm327Parser.parseBatteryVoltage(sendCommand("ATRV"))

                    val hasAnyData = listOf(rpm, speed, coolant, load, throttle, mapKpa, voltage).any { it != null }
                    if (hasAnyData) {
                        consecutiveErrors = 0
                        _liveSnapshot.value = ObdLiveSnapshot(
                            rpm = rpm,
                            speedKmh = speed,
                            coolantTempC = coolant,
                            engineLoadPct = load,
                            throttlePosPct = throttle,
                            intakePressureKpa = mapKpa,
                            batteryVoltage = voltage,
                            shortTermFuelTrimPct = stft,
                            supportedPids = supportedPids,
                            isSimulated = false,
                            protocolName = detectedProtocol,
                            dataQualityNote = "Leitura real via Bluetooth Classic"
                        )
                    } else {
                        consecutiveErrors++
                    }

                    if (consecutiveErrors >= 5) {
                        attemptReconnect(btDevice, deviceName)
                        consecutiveErrors = 0
                    }

                    delay(800L)
                } catch (e: IOException) {
                    Log.w(TAG, "Perda de conexão no loop OBD2", e)
                    if (!attemptReconnect(btDevice, deviceName)) {
                        _connectionState.value = ObdConnectionState.Error("Conexão perdida com o adaptador OBD2.")
                        break
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun attemptReconnect(btDevice: BluetoothDevice, deviceName: String): Boolean {
        for (attempt in 1..2) {
            _connectionState.value = ObdConnectionState.Reconnecting(deviceName, attempt)
            closeSocket()
            delay(1_200L)
            try {
                val newSocket = btDevice.createRfcommSocketToServiceRecord(SPP_UUID)
                newSocket.connect()
                socket = newSocket
                input = newSocket.inputStream
                output = newSocket.outputStream
                sendCommand("ATE0")
                _connectionState.value = ObdConnectionState.Connected(
                    deviceName = deviceName,
                    transportType = ObdTransportType.BLUETOOTH_CLASSIC,
                    protocolName = detectedProtocol,
                    isSimulated = false,
                    supportedPidsCount = supportedPids.size
                )
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Tentativa de reconexão $attempt falhou", e)
            }
        }
        return false
    }

    override suspend fun readDtcCodes(): Result<List<String>> = withContext(Dispatchers.IO) {
        if (_connectionState.value !is ObdConnectionState.Connected) {
            return@withContext Result.failure(IllegalStateException("Adaptador Bluetooth Classic não conectado."))
        }
        return@withContext try {
            val raw = sendCommand("03")
            if (Elm327Parser.isErrorOrEmptyResponse(raw) && "NO DATA" !in raw.uppercase()) {
                Result.failure(IllegalStateException("O adaptador não conseguiu consultar códigos DTC: $raw"))
            } else {
                Result.success(Elm327Parser.parseDtcCodes(raw))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun disconnect() {
        pollingJob?.cancel()
        pollingJob = null
        closeSocket()
        _liveSnapshot.value = null
        _connectionState.value = ObdConnectionState.Disconnected
    }

    private suspend fun sendCommand(command: String): String {
        if (!Elm327Parser.isSafeReadOnlyCommand(command)) {
            Log.w(TAG, "Comando bloqueado pela política somente leitura: $command")
            return ""
        }
        val out = output ?: throw IOException("Stream de saída indisponível")
        val inp = input ?: throw IOException("Stream de entrada indisponível")

        return withTimeoutOrNull(2_500L) {
            out.write("$command\r".toByteArray(Charsets.US_ASCII))
            out.flush()

            val buffer = StringBuilder()
            val byteBuf = ByteArray(128)
            while (true) {
                if (inp.available() > 0) {
                    val read = inp.read(byteBuf)
                    if (read <= 0) break
                    val chunk = String(byteBuf, 0, read, Charsets.US_ASCII)
                    buffer.append(chunk)
                    if ('>' in chunk) break
                } else {
                    delay(35L)
                }
            }
            buffer.toString().replace(">", "").trim()
        }.orEmpty()
    }

    private fun closeSocket() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
    }
}
