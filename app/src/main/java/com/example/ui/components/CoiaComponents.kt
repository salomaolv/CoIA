package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SeverityLevel
import com.example.data.local.TelemetryReadingEntity
import com.example.obd2.Obd2Manager
import com.example.obd2.ObdConnectionState
import com.example.obd2.ObdDeviceInfo
import com.example.obd2.ObdPid
import com.example.obd2.SimulatorScenario
import com.example.ui.theme.LocalCoiaColors

@Composable
fun ConnectionStatusPill(
    connectionState: ObdConnectionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coiaColors = LocalCoiaColors.current
    val (bg, fg, label, icon) = when (connectionState) {
        is ObdConnectionState.Connected -> {
            if (connectionState.isSimulated) {
                Quad(
                    coiaColors.simulatedContainer,
                    coiaColors.simulated,
                    "SIMULAÇÃO ATIVA",
                    Icons.Filled.Science
                )
            } else {
                Quad(
                    coiaColors.healthyContainer,
                    coiaColors.healthy,
                    "OBD2 CONECTADO",
                    Icons.Filled.BluetoothConnected
                )
            }
        }
        is ObdConnectionState.Connecting,
        is ObdConnectionState.InitializingProtocol,
        is ObdConnectionState.Scanning,
        is ObdConnectionState.Reconnecting -> Quad(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            "CONECTANDO...",
            Icons.Filled.Bluetooth
        )
        is ObdConnectionState.Error -> Quad(
            coiaColors.criticalContainer,
            coiaColors.critical,
            "ERRO OBD2",
            Icons.Filled.ErrorOutline
        )
        is ObdConnectionState.Disconnected -> Quad(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "DESCONECTADO",
            Icons.Outlined.SensorsOff
        )
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag("connection_status_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun ExperienceModeChip(
    isAdvancedMode: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = isAdvancedMode,
        onClick = { onToggle(!isAdvancedMode) },
        label = {
            Text(
                text = if (isAdvancedMode) "Avançado" else "Simplificado",
                style = MaterialTheme.typography.labelMedium
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = "Alternar modo de experiência",
                modifier = Modifier.size(16.dp)
            )
        },
        modifier = modifier.testTag("experience_mode_chip")
    )
}

@Composable
fun SeverityTag(severity: SeverityLevel, isSimulated: Boolean = false) {
    val coiaColors = LocalCoiaColors.current
    val (bg, fg) = when (severity) {
        SeverityLevel.INFO -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        SeverityLevel.PREVENTIVE -> coiaColors.preventiveContainer to coiaColors.preventive
        SeverityLevel.ATTENTION -> coiaColors.preventiveContainer to coiaColors.preventive
        SeverityLevel.CRITICAL -> coiaColors.criticalContainer to coiaColors.critical
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
            Text(
                text = severity.labelPt.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        if (isSimulated) {
            Surface(color = coiaColors.simulatedContainer, shape = RoundedCornerShape(8.dp)) {
                Text(
                    text = "SIMULADO",
                    style = MaterialTheme.typography.labelSmall,
                    color = coiaColors.simulated,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun AssistantDisclaimerBanner(
    text: String = "O CoIA é um assistente automotivo informativo. Em alertas críticos ou dúvidas mecânicas, consulte um profissional.",
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = "Aviso informativo",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ObdConnectionBottomSheet(
    connectionState: ObdConnectionState,
    discoveredDevices: List<ObdDeviceInfo>,
    selectedScenario: SimulatorScenario,
    obd2Manager: Obd2Manager,
    onSelectScenario: (SimulatorScenario) -> Unit,
    onConnectSimulator: (SimulatorScenario) -> Unit,
    onScanDevices: () -> Unit,
    onConnectDevice: (ObdDeviceInfo) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val coiaColors = LocalCoiaColors.current
    var permissionMessage by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = grants.values.all { it }
        if (allGranted) {
            permissionMessage = null
            onScanDevices()
        } else {
            permissionMessage = "Permissão Bluetooth negada. Você pode conceder nas configurações ou usar o Simulador OBD2."
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Conexão OBD2",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Modo somente leitura: o CoIA lê parâmetros e códigos de falha sem alterar configurações do veículo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Estado atual
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (connectionState) {
                                is ObdConnectionState.Connected -> connectionState.deviceName
                                is ObdConnectionState.Connecting -> "Conectando a ${connectionState.deviceName}..."
                                is ObdConnectionState.InitializingProtocol -> "Detectando protocolo OBD2..."
                                is ObdConnectionState.Scanning -> "Buscando adaptadores BLE/Classic..."
                                is ObdConnectionState.Reconnecting -> "Reconectando (${connectionState.attempt})..."
                                is ObdConnectionState.Error -> "Falha de conexão"
                                is ObdConnectionState.Disconnected -> "Nenhum adaptador conectado"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        val detail = when (connectionState) {
                            is ObdConnectionState.Connected ->
                                "${connectionState.protocolName} • ${connectionState.supportedPidsCount} PIDs"
                            is ObdConnectionState.Error -> connectionState.message
                            else -> "Escolha um adaptador físico Bluetooth ou o Simulador"
                        }
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (connectionState is ObdConnectionState.Connected) {
                        TextButton(
                            onClick = onDisconnect,
                            modifier = Modifier.testTag("disconnect_obd_button")
                        ) {
                            Text("Desconectar")
                        }
                    }
                }
            }

            // Bloco Simulador OBD2
            Card(
                colors = CardDefaults.cardColors(containerColor = coiaColors.simulatedContainer.copy(alpha = 0.35f)),
                border = BorderStroke(1.dp, coiaColors.simulated.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Science,
                            contentDescription = "Simulador OBD2",
                            tint = coiaColors.simulated
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Ambiente de Simulação OBD2",
                            style = MaterialTheme.typography.titleMedium,
                            color = coiaColors.simulated
                        )
                    }
                    Text(
                        text = "Teste todas as telas, alertas e o Copiloto usando dados fictícios claramente identificados como simulados.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SimulatorScenario.entries.forEach { scenario ->
                            FilterChip(
                                selected = selectedScenario == scenario,
                                onClick = { onSelectScenario(scenario) },
                                label = {
                                    Text(scenario.labelPt, style = MaterialTheme.typography.labelMedium)
                                }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onConnectSimulator(selectedScenario)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("start_simulator_button")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Conectar Simulador (${selectedScenario.labelPt})")
                    }
                }
            }

            // Bloco Bluetooth Real
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Adaptadores Bluetooth (Real)",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedButton(
                    onClick = {
                        if (obd2Manager.hasBluetoothPermissions()) {
                            permissionMessage = null
                            onScanDevices()
                        } else {
                            permissionLauncher.launch(obd2Manager.requiredBluetoothPermissions())
                        }
                    },
                    modifier = Modifier.testTag("scan_bluetooth_button")
                ) {
                    if (connectionState is ObdConnectionState.Scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Buscar")
                }
            }

            if (permissionMessage != null) {
                Text(
                    text = permissionMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (discoveredDevices.isEmpty()) {
                Text(
                    text = "Nenhum adaptador ELM327 encontrado ainda. Pareie seu adaptador nas configurações do Android ou toque em Buscar para localizar BLE.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    discoveredDevices.forEach { device ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    onConnectDevice(device)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${device.transportType.labelPt} • ${device.address}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = if (device.isPaired) "Pareado" else "BLE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryChartCanvas(
    readings: List<TelemetryReadingEntity>,
    selectedPids: Set<ObdPid>,
    modifier: Modifier = Modifier
) {
    val ordered = remember(readings) { readings.take(40).reversed() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    val seriesPalette = remember(primaryColor, secondaryColor, tertiaryColor) {
        mapOf(
            ObdPid.RPM to primaryColor,
            ObdPid.COOLANT_TEMP to Color(0xFFF97316),
            ObdPid.SPEED to secondaryColor,
            ObdPid.ENGINE_LOAD to tertiaryColor,
            ObdPid.THROTTLE_POS to Color(0xFFA78BFA),
            ObdPid.INTAKE_PRESSURE to Color(0xFFEC4899),
            ObdPid.CONTROL_MODULE_VOLTAGE to Color(0xFF10B981),
            ObdPid.SHORT_TERM_FUEL_TRIM to Color(0xFF38BDF8)
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Evolução em tempo real", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${ordered.size} pontos",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (ordered.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Aguardando amostras de telemetria para traçar o gráfico...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                ) {
                    val h = size.height
                    val w = size.width

                    // Linhas de grade horizontais discretas
                    for (step in 1..3) {
                        val y = h * (step / 4f)
                        drawLine(
                            color = gridColor.copy(alpha = 0.5f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    selectedPids.forEach { pid ->
                        val values: List<Float?> = ordered.map { r ->
                            when (pid) {
                                ObdPid.RPM -> r.rpm?.toFloat()?.div(6000f)
                                ObdPid.SPEED -> r.speedKmh?.toFloat()?.div(160f)
                                ObdPid.COOLANT_TEMP -> r.coolantTempC?.toFloat()?.div(130f)
                                ObdPid.ENGINE_LOAD -> r.engineLoadPct?.toFloat()?.div(100f)
                                ObdPid.THROTTLE_POS -> r.throttlePosPct?.toFloat()?.div(100f)
                                ObdPid.INTAKE_PRESSURE -> r.intakePressureKpa?.toFloat()?.div(150f)
                                ObdPid.CONTROL_MODULE_VOLTAGE -> r.batteryVoltage?.minus(10f)?.div(6f)
                                ObdPid.SHORT_TERM_FUEL_TRIM -> r.shortTermFuelTrimPct?.plus(25f)?.div(50f)
                            }?.coerceIn(0.02f, 0.98f)
                        }

                        val path = Path()
                        var started = false
                        val stepX = w / (ordered.size - 1).coerceAtLeast(1)

                        values.forEachIndexed { idx, norm ->
                            if (norm != null) {
                                val x = idx * stepX
                                val y = h - (norm * h)
                                if (!started) {
                                    path.moveTo(x, y)
                                    started = true
                                } else {
                                    path.lineTo(x, y)
                                }
                            }
                        }

                        if (started) {
                            drawPath(
                                path = path,
                                color = seriesPalette[pid] ?: primaryColor,
                                style = Stroke(
                                    width = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }
                }

                // Legenda compacta
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    selectedPids.take(4).forEach { pid ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(seriesPalette[pid] ?: primaryColor)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = pid.labelPt.substringBefore(" "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
