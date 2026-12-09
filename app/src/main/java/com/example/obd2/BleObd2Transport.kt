package com.example.obd2

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

private const val TAG = "BleObd2"

/**
 * Transporte real Bluetooth Low Energy (BLE) para adaptadores OBD2 compatíveis com GATT
 * (ex.: Vgate, Veepeak, OBDLink, perfis FFF0/FFE0/18F0/Nordic UART).
 * Opera estritamente em modo somente leitura.
 */
class BleObd2Transport(
    private val context: Context,
    private val bluetoothAdapter: BluetoothAdapter?
) : ObdTransport {

    override val transportType: ObdTransportType = ObdTransportType.BLUETOOTH_BLE

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commandMutex = Mutex()
    private var pollingJob: Job? = null
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyChar: BluetoothGattCharacteristic? = null
    private var supportedPids: Set<ObdPid> = emptySet()
    private var detectedProtocol: String = "BLE OBD2"

    private val responseBuffer = StringBuilder()
    private var pendingResponse: CompletableDeferred<String>? = null
    private var servicesReadyDeferred: CompletableDeferred<Boolean>? = null

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    private val _liveSnapshot = MutableStateFlow<ObdLiveSnapshot?>(null)
    override val liveSnapshot: StateFlow<ObdLiveSnapshot?> = _liveSnapshot.asStateFlow()

    private val knownServiceUuids = listOf(
        UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb"),
        UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb"),
        UUID.fromString("000018f0-0000-1000-8000-00805f9b34fb"),
        UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    )

    private val cccDescriptorUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: ObdDeviceInfo?) {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _connectionState.value = ObdConnectionState.Error("Bluetooth desativado ou indisponível.")
            return
        }
        val targetInfo = device ?: run {
            _connectionState.value = ObdConnectionState.Error("Nenhum adaptador BLE selecionado.")
            return
        }

        pollingJob?.cancel()
        closeGatt()

        _connectionState.value = ObdConnectionState.Connecting(targetInfo.name, ObdTransportType.BLUETOOTH_BLE)
        servicesReadyDeferred = CompletableDeferred()

        try {
            val btDevice = adapter.getRemoteDevice(targetInfo.address)
            gatt = btDevice.connectGatt(context, false, gattCallback)

            val discovered = withTimeoutOrNull(10_000L) {
                servicesReadyDeferred?.await()
            } ?: false

            if (!discovered || writeChar == null || notifyChar == null) {
                closeGatt()
                _connectionState.value = ObdConnectionState.Error(
                    "Adaptador ${targetInfo.name} não expõe um perfil GATT ELM327 compatível."
                )
                return
            }

            _connectionState.value = ObdConnectionState.InitializingProtocol(targetInfo.name)
            val atz = sendCommand("ATZ")
            if (atz.isBlank()) {
                closeGatt()
                _connectionState.value = ObdConnectionState.Error("Adaptador BLE não respondeu ao comando ATZ.")
                return
            }
            sendCommand("ATE0")
            sendCommand("ATL0")
            sendCommand("ATS0")
            sendCommand("ATSP0")

            val proto = sendCommand("ATDP")
            detectedProtocol = if (Elm327Parser.isErrorOrEmptyResponse(proto)) "BLE ELM327" else proto.take(40)

            val pids = Elm327Parser.parseSupportedPids01To20(sendCommand("0100"))
            supportedPids = if (pids.isNotEmpty()) {
                pids
            } else {
                setOf(ObdPid.RPM, ObdPid.SPEED, ObdPid.COOLANT_TEMP, ObdPid.CONTROL_MODULE_VOLTAGE)
            }

            _connectionState.value = ObdConnectionState.Connected(
                deviceName = targetInfo.name,
                transportType = ObdTransportType.BLUETOOTH_BLE,
                protocolName = detectedProtocol,
                isSimulated = false,
                supportedPidsCount = supportedPids.size
            )

            pollingJob = scope.launch {
                while (isActive && _connectionState.value is ObdConnectionState.Connected) {
                    val rpm = if (ObdPid.RPM in supportedPids) Elm327Parser.parseRpm(sendCommand("010C")) else null
                    val speed = if (ObdPid.SPEED in supportedPids) Elm327Parser.parseSpeedKmh(sendCommand("010D")) else null
                    val coolant = if (ObdPid.COOLANT_TEMP in supportedPids) Elm327Parser.parseCoolantTempC(sendCommand("0105")) else null
                    val load = if (ObdPid.ENGINE_LOAD in supportedPids) Elm327Parser.parseEngineLoadPct(sendCommand("0104")) else null
                    val throttle = if (ObdPid.THROTTLE_POS in supportedPids) Elm327Parser.parseThrottlePosPct(sendCommand("0111")) else null
                    val mapKpa = if (ObdPid.INTAKE_PRESSURE in supportedPids) Elm327Parser.parseIntakePressureKpa(sendCommand("010B")) else null
                    val voltage = Elm327Parser.parseBatteryVoltage(sendCommand("ATRV"))

                    if (listOf(rpm, speed, coolant, load, throttle, mapKpa, voltage).any { it != null }) {
                        _liveSnapshot.value = ObdLiveSnapshot(
                            rpm = rpm,
                            speedKmh = speed,
                            coolantTempC = coolant,
                            engineLoadPct = load,
                            throttlePosPct = throttle,
                            intakePressureKpa = mapKpa,
                            batteryVoltage = voltage,
                            supportedPids = supportedPids,
                            isSimulated = false,
                            protocolName = detectedProtocol,
                            dataQualityNote = "Leitura real via Bluetooth Low Energy"
                        )
                    }
                    delay(900L)
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Permissão BLE ausente", e)
            closeGatt()
            _connectionState.value = ObdConnectionState.Error("Permissão de Bluetooth necessária para BLE.")
        } catch (e: Exception) {
            Log.e(TAG, "Erro na conexão BLE", e)
            closeGatt()
            _connectionState.value = ObdConnectionState.Error(
                "Falha na conexão BLE: ${e.localizedMessage ?: "erro desconhecido"}"
            )
        }
    }

    override suspend fun readDtcCodes(): Result<List<String>> {
        if (_connectionState.value !is ObdConnectionState.Connected) {
            return Result.failure(IllegalStateException("Adaptador BLE não conectado."))
        }
        val raw = sendCommand("03")
        return if (Elm327Parser.isErrorOrEmptyResponse(raw) && "NO DATA" !in raw.uppercase()) {
            Result.failure(IllegalStateException("Falha ao consultar DTC via BLE: $raw"))
        } else {
            Result.success(Elm327Parser.parseDtcCodes(raw))
        }
    }

    override suspend fun disconnect() {
        pollingJob?.cancel()
        pollingJob = null
        closeGatt()
        _liveSnapshot.value = null
        _connectionState.value = ObdConnectionState.Disconnected
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendCommand(command: String): String = commandMutex.withLock {
        if (!Elm327Parser.isSafeReadOnlyCommand(command)) return ""
        val activeGatt = gatt ?: return ""
        val characteristic = writeChar ?: return ""

        val deferred = CompletableDeferred<String>()
        synchronized(responseBuffer) {
            responseBuffer.clear()
            pendingResponse = deferred
        }

        val payload = "$command\r".toByteArray(Charsets.US_ASCII)
        val writeSuccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val writeType = if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            activeGatt.writeCharacteristic(characteristic, payload, writeType) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.value = payload
            @Suppress("DEPRECATION")
            activeGatt.writeCharacteristic(characteristic)
        }

        if (!writeSuccess) {
            pendingResponse = null
            return ""
        }

        return withTimeoutOrNull(3_000L) { deferred.await() }
            .orEmpty()
            .replace(">", "")
            .trim()
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                servicesReadyDeferred?.complete(false)
                pendingResponse?.complete("")
                if (_connectionState.value is ObdConnectionState.Connected) {
                    _connectionState.value = ObdConnectionState.Error("Adaptador BLE desconectado.")
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                servicesReadyDeferred?.complete(false)
                return
            }

            val candidateServices = knownServiceUuids.mapNotNull { gatt.getService(it) }
                .ifEmpty { gatt.services.orEmpty() }

            for (service in candidateServices) {
                val chars = service.characteristics.orEmpty()
                val writer = chars.firstOrNull {
                    (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) ||
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                }
                val notifier = chars.firstOrNull {
                    (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) ||
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0)
                }
                if (writer != null && notifier != null) {
                    writeChar = writer
                    notifyChar = notifier
                    gatt.setCharacteristicNotification(notifier, true)
                    val desc = notifier.getDescriptor(cccDescriptorUuid)
                    if (desc != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                        } else {
                            @Suppress("DEPRECATION")
                            desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            @Suppress("DEPRECATION")
                            gatt.writeDescriptor(desc)
                        }
                    }
                    servicesReadyDeferred?.complete(true)
                    return
                }
            }
            servicesReadyDeferred?.complete(false)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            handleIncomingBytes(characteristic.value ?: ByteArray(0))
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingBytes(value)
        }
    }

    private fun handleIncomingBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val chunk = String(bytes, Charsets.US_ASCII)
        synchronized(responseBuffer) {
            responseBuffer.append(chunk)
            if ('>' in chunk) {
                pendingResponse?.complete(responseBuffer.toString())
                pendingResponse = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        writeChar = null
        notifyChar = null
    }
}
