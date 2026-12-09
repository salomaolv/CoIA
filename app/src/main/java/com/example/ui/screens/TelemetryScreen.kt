package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.obd2.ObdConnectionState
import com.example.obd2.ObdPid
import com.example.obd2.SimulatorScenario
import com.example.ui.CoiaMainUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.TelemetryChartCanvas
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalCoiaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelemetryScreen(
    uiState: CoiaMainUiState,
    onOpenConnectionSheet: () -> Unit,
    onTogglePid: (ObdPid) -> Unit,
    onChangeSimulatorScenario: (SimulatorScenario) -> Unit,
    onStartTrip: () -> Unit,
    onStopTrip: () -> Unit
) {
    val coiaColors = LocalCoiaColors.current
    val snapshot = uiState.liveSnapshot
    val isAdvanced = uiState.preferences.isAdvancedMode
    val trip = uiState.activeTripTracker

    val availablePids = if (isAdvanced) {
        ObdPid.entries
    } else {
        ObdPid.entries.filter { it.isEssential || it == ObdPid.ENGINE_LOAD }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Telemetria OBD2", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = if (isAdvanced) "Parâmetros técnicos em tempo real" else "Leitura essencial do veículo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ConnectionStatusPill(
                        connectionState = uiState.connectionState,
                        onClick = onOpenConnectionSheet
                    )
                }
            }

            // Aviso explícito quando estiver em modo simulado
            if (uiState.connectionState is ObdConnectionState.Connected && snapshot?.isSimulated == true) {
                item {
                    Surface(
                        color = coiaColors.simulatedContainer.copy(alpha = 0.45f),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, coiaColors.simulated.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Science, contentDescription = null, tint = coiaColors.simulated, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Modo Simulador — Dados Fictícios",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = coiaColors.simulated
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SimulatorScenario.entries.forEach { scenario ->
                                    FilterChip(
                                        selected = uiState.simulatorScenario == scenario,
                                        onClick = { onChangeSimulatorScenario(scenario) },
                                        label = { Text(scenario.labelPt, style = MaterialTheme.typography.labelMedium) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Controle de gravação de viagem
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (trip.isRecording) "Viagem em gravação" else "Registro de viagem",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (trip.isRecording) {
                                    "${"%.1f".format(trip.distanceKm)} km • Máx ${trip.maxRpm} rpm"
                                } else {
                                    "Salva distância, rotações e consumo estimado no histórico."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (trip.isRecording) {
                            Button(
                                onClick = onStopTrip,
                                colors = ButtonDefaults.buttonColors(containerColor = coiaColors.critical),
                                modifier = Modifier.testTag("stop_trip_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Encerrar")
                            }
                        } else {
                            OutlinedButton(
                                onClick = onStartTrip,
                                enabled = snapshot != null,
                                modifier = Modifier.testTag("start_trip_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Iniciar")
                            }
                        }
                    }
                }
            }

            // Seleção de parâmetros no gráfico
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Selecionar parâmetros para o gráfico", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availablePids.forEach { pid ->
                            FilterChip(
                                selected = pid in uiState.selectedTelemetryPids,
                                onClick = { onTogglePid(pid) },
                                label = { Text(pid.labelPt, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            }

            // Gráfico Canvas
            item {
                TelemetryChartCanvas(
                    readings = uiState.recentReadings,
                    selectedPids = uiState.selectedTelemetryPids
                )
            }

            // Cartões numéricos de leitura atual
            item {
                if (snapshot == null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Sem telemetria ao vivo", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Conecte um adaptador OBD2 Bluetooth ou ative o Simulador para visualizar RPM, velocidade, arrefecimento e carga do motor.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onOpenConnectionSheet) {
                                Text("Conectar OBD2 / Simulador")
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val pidValues = availablePids.map { pid ->
                            val valueStr = when (pid) {
                                ObdPid.RPM -> snapshot.rpm?.toString() ?: "N/D"
                                ObdPid.SPEED -> snapshot.speedKmh?.toString() ?: "N/D"
                                ObdPid.COOLANT_TEMP -> snapshot.coolantTempC?.toString() ?: "N/D"
                                ObdPid.ENGINE_LOAD -> snapshot.engineLoadPct?.toString() ?: "N/D"
                                ObdPid.THROTTLE_POS -> snapshot.throttlePosPct?.toString() ?: "N/D"
                                ObdPid.INTAKE_PRESSURE -> snapshot.intakePressureKpa?.toString() ?: "N/D"
                                ObdPid.CONTROL_MODULE_VOLTAGE -> snapshot.batteryVoltage?.let { "%.1f".format(it) } ?: "N/D"
                                ObdPid.SHORT_TERM_FUEL_TRIM -> snapshot.shortTermFuelTrimPct?.let { "%+.1f".format(it) } ?: "N/D"
                            }
                            Triple(pid, valueStr, pid in snapshot.supportedPids)
                        }

                        pidValues.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { (pid, value, isSupported) ->
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = pid.labelPt,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(verticalAlignment = Alignment.Bottom) {
                                                Text(
                                                    text = value,
                                                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMonoFamily),
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (value == "N/D") "" else pid.unit,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = if (isSupported) "PID ${pid.code} ativo" else "Não reportado pela ECU",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
