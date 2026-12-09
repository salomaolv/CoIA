package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.local.DiagnosticStatus
import com.example.data.local.SeverityLevel
import com.example.obd2.ObdConnectionState
import com.example.ui.CoiaMainUiState
import com.example.ui.components.AssistantDisclaimerBanner
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.SeverityTag
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalCoiaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    uiState: CoiaMainUiState,
    onOpenConnectionSheet: () -> Unit,
    onScanDtcs: () -> Unit,
    onMarkResolved: (Long) -> Unit,
    onAskCopilotAboutDtc: (DiagnosticRecordEntity) -> Unit
) {
    val activeRecords = uiState.diagnostics.filter { it.status == DiagnosticStatus.ACTIVE.name }
    val resolvedRecords = uiState.diagnostics.filter { it.status != DiagnosticStatus.ACTIVE.name }
    val isConnected = uiState.connectionState is ObdConnectionState.Connected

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
                        Text("Diagnóstico (DTC)", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "Leitura de códigos de falha e orientações",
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

            // Card de Leitura Somente Leitura
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Consultar códigos na central (Modo 03)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "A consulta verifica códigos armazenados na ECU sem apagar nem modificar módulos do veículo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (isConnected) onScanDtcs() else onOpenConnectionSheet()
                                },
                                enabled = !uiState.isScanningDtc,
                                modifier = Modifier.testTag("scan_dtc_button")
                            ) {
                                if (uiState.isScanningDtc) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isConnected) "Ler códigos DTC" else "Conectar para ler")
                            }
                        }
                    }
                }
            }

            // Limitações do diagnóstico
            item {
                AssistantDisclaimerBanner(
                    text = "Limitações: códigos OBD2 indicam áreas monitoradas pela injeção eletrônica. Não garantem a detecção de todas as falhas mecânicas nem substituem diagnóstico presencial."
                )
            }

            // Códigos Ativos
            item {
                Text("Ocorrências ativas (${activeRecords.size})", style = MaterialTheme.typography.titleMedium)
            }

            if (activeRecords.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = LocalCoiaColors.current.healthy
                            )
                            Text(
                                text = "Nenhum código de falha ativo registrado.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            } else {
                items(activeRecords, key = { it.id }) { record ->
                    DiagnosticRecordCard(
                        record = record,
                        isAdvanced = uiState.preferences.isAdvancedMode,
                        onMarkResolved = { onMarkResolved(record.id) },
                        onAskCopilot = { onAskCopilotAboutDtc(record) }
                    )
                }
            }

            if (resolvedRecords.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Histórico resolvido (${resolvedRecords.size})", style = MaterialTheme.typography.titleMedium)
                }
                items(resolvedRecords.take(8), key = { it.id }) { record ->
                    DiagnosticRecordCard(
                        record = record,
                        isAdvanced = uiState.preferences.isAdvancedMode,
                        onMarkResolved = null,
                        onAskCopilot = { onAskCopilotAboutDtc(record) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun DiagnosticRecordCard(
    record: DiagnosticRecordEntity,
    isAdvanced: Boolean,
    onMarkResolved: (() -> Unit)?,
    onAskCopilot: () -> Unit
) {
    val severity = runCatching { SeverityLevel.valueOf(record.severity) }.getOrDefault(SeverityLevel.ATTENTION)
    val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(record.detectedAt))

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = record.dtcCode,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                SeverityTag(severity = severity, isSimulated = record.isSimulated)
            }

            Text(record.title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = if (isAdvanced) record.description else record.description.substringBefore("\n\nDetalhe técnico:"),
                style = MaterialTheme.typography.bodySmall
            )

            Text("Possíveis causas (hipóteses):", style = MaterialTheme.typography.labelLarge)
            Text(
                text = record.possibleCauses,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Próximos passos: ${record.recommendedSteps}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Text(
                text = "Registrado em $dateStr • ${record.limitationsNote}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAskCopilot) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Perguntar ao Copiloto")
                }
                if (onMarkResolved != null) {
                    TextButton(onClick = onMarkResolved) {
                        Text("Marcar resolvido")
                    }
                }
            }
        }
    }
}
