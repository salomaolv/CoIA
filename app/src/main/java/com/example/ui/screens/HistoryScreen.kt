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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.SeverityLevel
import com.example.ui.CoiaMainUiState
import com.example.ui.components.SeverityTag
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HistoryTab(val label: String) {
    TRIPS("Viagens"),
    ALERTS("Alertas"),
    DIAGNOSTICS("Diagnósticos"),
    MAINTENANCE("Manutenções"),
    EVOLUTION("Parâmetros")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    uiState: CoiaMainUiState,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(HistoryTab.TRIPS) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                    Column {
                        Text("Histórico", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = uiState.activeVehicle?.let { "${it.brand} ${it.model}" } ?: "Registro local",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HistoryTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }

            when (selectedTab) {
                HistoryTab.TRIPS -> {
                    if (uiState.trips.isEmpty()) {
                        item { EmptyHistoryCard("Nenhuma viagem gravada ainda. Inicie uma gravação na aba Telemetria.") }
                    } else {
                        items(uiState.trips, key = { it.id }) { trip ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${trip.distanceKm} km • ${trip.durationMinutes} min",
                                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (trip.isSimulated) "SIMULADO" else "OBD2 REAL",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "Consumo est.: ${trip.estimatedConsumptionKmL} km/L • Vel. méd. ${trip.avgSpeedKmh} km/h • Máx ${trip.maxRpm} rpm",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = "${dateFmt.format(Date(trip.startTime))} • ${trip.summaryNote}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                HistoryTab.ALERTS -> {
                    if (uiState.alerts.isEmpty()) {
                        item { EmptyHistoryCard("Nenhum alerta registrado até o momento.") }
                    } else {
                        items(uiState.alerts, key = { it.id }) { alert ->
                            val sev = runCatching { SeverityLevel.valueOf(alert.severity) }.getOrDefault(SeverityLevel.PREVENTIVE)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SeverityTag(sev, alert.isSimulated)
                                    Text(alert.title, style = MaterialTheme.typography.titleSmall)
                                    Text(alert.message, style = MaterialTheme.typography.bodySmall)
                                    Text(dateFmt.format(Date(alert.createdAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                HistoryTab.DIAGNOSTICS -> {
                    if (uiState.diagnostics.isEmpty()) {
                        item { EmptyHistoryCard("Nenhum diagnóstico DTC registrado.") }
                    } else {
                        items(uiState.diagnostics, key = { it.id }) { dtc ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${dtc.dtcCode} • ${dtc.title}", style = MaterialTheme.typography.titleSmall)
                                    Text("Status: ${dtc.status} • ${dateFmt.format(Date(dtc.detectedAt))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                HistoryTab.MAINTENANCE -> {
                    if (uiState.maintenances.isEmpty()) {
                        item { EmptyHistoryCard("Nenhuma manutenção registrada.") }
                    } else {
                        items(uiState.maintenances, key = { it.id }) { m ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(m.serviceType, style = MaterialTheme.typography.titleSmall)
                                    if (m.description.isNotBlank()) Text(m.description, style = MaterialTheme.typography.bodySmall)
                                    Text("${m.odometerKm} km • ${dateFmt.format(Date(m.performedAt))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                HistoryTab.EVOLUTION -> {
                    item {
                        val agg = uiState.telemetryAggregate
                        if (agg == null) {
                            EmptyHistoryCard("Sem leituras recentes para calcular evolução dos parâmetros.")
                        } else {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Resumo evolutivo recente (${agg.sampleCount} amostras)", style = MaterialTheme.typography.titleMedium)
                                    Text("• RPM médio: ${agg.avgRpm ?: "--"} rpm (máx. ${agg.maxRpm ?: "--"} rpm)", style = MaterialTheme.typography.bodyMedium)
                                    Text("• Temperatura média do motor: ${agg.avgCoolantC ?: "--"} °C (${agg.coolantTrendPt})", style = MaterialTheme.typography.bodyMedium)
                                    Text("• Carga média do motor: ${agg.avgLoadPct ?: "--"}%", style = MaterialTheme.typography.bodyMedium)
                                    Text("• Tensão elétrica mínima: ${agg.minBatteryV?.let { "%.1f V".format(it) } ?: "--"}", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = if (agg.isSimulated) "Fonte: inclui leituras do Simulador OBD2." else "Fonte: leituras reais via adaptador OBD2.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun EmptyHistoryCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}
