package com.example.obd2

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.prefs.BtConnectionPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "Obd2Manager"

class Obd2Manager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    val simulatorTransport = SimulatedObd2Transport()
    private val classicTransport = BluetoothClassicObd2Transport(bluetoothAdapter)
    private val bleTransport = BleObd2Transport(context, bluetoothAdapter)

    private var activeTransport: ObdTransport? = null
    private var stateForwardJob: Job? = null
    private var snapshotForwardJob: Job? = null
    private var bleScanJob: Job? = null

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    private val _liveSnapshot = MutableStateFlow<ObdLiveSnapshot?>(null)
    val liveSnapshot: StateFlow<ObdLiveSnapshot?> = _liveSnapshot.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<ObdDeviceInfo>>(emptyList())
    val discoveredDevices: StateFlow<List<ObdDeviceInfo>> = _discoveredDevices.asStateFlow()

    private val _simulatorScenario = MutableStateFlow(SimulatorScenario.URBAN_NORMAL)
    val simulatorScenario: StateFlow<SimulatorScenario> = _simulatorScenario.asStateFlow()

    fun requiredBluetoothPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    fun hasBluetoothPermissions(): Boolean {
        return requiredBluetoothPermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothHardwareEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun refreshAvailableDevices(preference: BtConnectionPreference = BtConnectionPreference.AUTO) {
        if (!hasBluetoothPermissions()) {
            _connectionState.value = ObdConnectionState.Error(
                "Conceda as permissões de Bluetooth para buscar adaptadores OBD2 reais, ou utilize o Simulador OBD2."
            )
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _connectionState.value = ObdConnectionState.Error(
                "Bluetooth está desativado. Ative o Bluetooth do aparelho ou use o Simulador OBD2."
            )
            return
        }

        val devicesMap = LinkedHashMap<String, ObdDeviceInfo>()

        if (preference != BtConnectionPreference.BLE) {
            runCatching {
                adapter.bondedDevices.orEmpty().forEach { bt ->
                    val name = bt.name ?: "Dispositivo pareado"
                    val isBle = bt.type == android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE
                    devicesMap[bt.address] = ObdDeviceInfo(
                        name = name,
                        address = bt.address,
                        transportType = if (isBle && preference == BtConnectionPreference.AUTO) {
                            ObdTransportType.BLUETOOTH_BLE
                        } else {
                            ObdTransportType.BLUETOOTH_CLASSIC
                        },
                        isPaired = true
                    )
                }
            }.onFailure { Log.w(TAG, "Erro ao listar pareados", it) }
        }

        _discoveredDevices.value = devicesMap.values.toList()

        if (preference != BtConnectionPreference.CLASSIC) {
            startBleScan(adapter, devicesMap)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan(
        adapter: BluetoothAdapter,
        devicesMap: LinkedHashMap<String, ObdDeviceInfo>
    ) {
        val scanner = adapter.bluetoothLeScanner ?: return
        bleScanJob?.cancel()

        val scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = dev.name ?: result.scanRecord?.deviceName ?: return
                val upper = name.uppercase()
                val looksLikeObd = listOf("OBD", "ELM", "VGATE", "VEEPEAK", "CAR", "KONNWEI", "IOS-VLINK").any { it in upper }
                if (looksLikeObd || !devicesMap.containsKey(dev.address)) {
                    devicesMap[dev.address] = ObdDeviceInfo(
                        name = name,
                        address = dev.address,
                        transportType = ObdTransportType.BLUETOOTH_BLE,
                        isPaired = false,
                        rssi = result.rssi
                    )
                    _discoveredDevices.value = devicesMap.values.toList()
                }
            }
        }

        bleScanJob = scope.launch {
            if (_connectionState.value is ObdConnectionState.Disconnected || _connectionState.value is ObdConnectionState.Error) {
                _connectionState.value = ObdConnectionState.Scanning
            }
            runCatching { scanner.startScan(scanCallback) }
            delay(5_000L)
            runCatching { scanner.stopScan(scanCallback) }
            if (_connectionState.value is ObdConnectionState.Scanning) {
                _connectionState.value = ObdConnectionState.Disconnected
            }
        }
    }

    fun selectSimulatorScenario(scenario: SimulatorScenario) {
        _simulatorScenario.value = scenario
        simulatorTransport.setScenario(scenario)
    }

    suspend fun connectSimulator(scenario: SimulatorScenario = _simulatorScenario.value) {
        _simulatorScenario.value = scenario
        simulatorTransport.setScenario(scenario)
        switchTransport(simulatorTransport, null)
    }

    suspend fun connectDevice(device: ObdDeviceInfo) {
        val target = when (device.transportType) {
            ObdTransportType.BLUETOOTH_BLE -> bleTransport
            ObdTransportType.BLUETOOTH_CLASSIC -> classicTransport
            ObdTransportType.SIMULATOR -> simulatorTransport
            ObdTransportType.NONE -> return
        }
        switchTransport(target, device)
    }

    private suspend fun switchTransport(transport: ObdTransport, device: ObdDeviceInfo?) {
        activeTransport?.disconnect()
        stateForwardJob?.cancel()
        snapshotForwardJob?.cancel()

        activeTransport = transport
        stateForwardJob = scope.launch {
            transport.connectionState.collect { _connectionState.value = it }
        }
        snapshotForwardJob = scope.launch {
            transport.liveSnapshot.collect { _liveSnapshot.value = it }
        }
        transport.connect(device)
    }

    suspend fun disconnect() {
        bleScanJob?.cancel()
        activeTransport?.disconnect()
        activeTransport = null
        _liveSnapshot.value = null
        _connectionState.value = ObdConnectionState.Disconnected
    }

    suspend fun readActiveDtcs(): Result<List<String>> {
        val transport = activeTransport
            ?: return Result.failure(IllegalStateException("Conecte um adaptador OBD2 ou o Simulador primeiro."))
        return transport.readDtcCodes()
    }
}
