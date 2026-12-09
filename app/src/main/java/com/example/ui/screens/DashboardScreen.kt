package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SeverityLevel
import com.example.domain.MonitoringBadgeLevel
import com.example.obd2.ObdConnectionState
import com.example.ui.CoiaMainUiState
import com.example.ui.components.AssistantDisclaimerBanner
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.ExperienceModeChip
import com.example.ui.components.FlexibleUpdateBannerCard
import com.example.ui.components.SeverityTag
import com.example.ui.theme.LocalCoiaColors
import com.example.update.AppUpdateInfoModel

@Composable
fun DashboardScreen(
    uiState: CoiaMainUiState,
    onOpenConnectionSheet: () -> Unit,
    onToggleAdvancedMode: (Boolean) -> Unit,
    onNavigateToCopilot: () -> Unit,
    onNavigateToTelemetry: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onAcknowledgeAlert: (Long) -> Unit,
    onStartUpdate: (AppUpdateInfoModel) -> Unit = {},
    onCompleteFlexibleInstall: () -> Unit = {},
    onPostponeUpdate: (AppUpdateInfoModel) -> Unit = {},
    onRetryUpdate: (AppUpdateInfoModel?) -> Unit = {},
    onDismissUpdateError: () -> Unit = {}
) {
    val coiaColors = LocalCoiaColors.current
    val snapshot = uiState.liveSnapshot
    val vehicle = uiState.activeVehicle
    val isAdvanced = uiState.preferences.isAdvancedMode
    val unackedAlerts = uiState.alerts.filter { !it.isAcknowledged }.take(3)

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Barra superior compacta e limpa
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CoIA",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = vehicle?.let { "${it.brand} ${it.model} • ${it.year}" }
                                ?: "Seu Copiloto Automotivo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onNavigateToHistory,
                            modifier = Modifier.testTag("dashboard_history_button")
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = "Abrir Histórico")
                        }
                        IconButton(
                            onClick = onNavigateToProfile,
                            modifier = Modifier.testTag("dashboard_profile_button")
                        ) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Abrir Perfil e Configurações")
                        }
                    }
                }
            }

            // Linha de estado OBD2 + Alternância de Modo Simplificado / Avançado
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ConnectionStatusPill(
                        connectionState = uiState.connectionState,
                        onClick = onOpenConnectionSheet
                    )
                    ExperienceModeChip(
                        isAdvancedMode = isAdvanced,
                        onToggle = onToggleAdvancedMode
                    )
                }
            }

            item {
                FlexibleUpdateBannerCard(
                    updateState = uiState.appUpdateState,
                    onStartUpdate = onStartUpdate,
                    onCompleteFlexibleInstall = onCompleteFlexibleInstall,
                    onPostponeUpdate = onPostponeUpdate,
                    onRetryUpdate = onRetryUpdate,
                    onDismissError = onDismissUpdateError
                )
            }

            // Card Hero de Monitoramento (nunca afirma diagnóstico definitivo!)
            item {
                val (accentColor, containerColor) = when (uiState.monitoringSummary.level) {
                    MonitoringBadgeLevel.DISCONNECTED ->
                        MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.surface
                    MonitoringBadgeLevel.NORMAL ->
                        coiaColors.healthy to coiaColors.healthyContainer.copy(alpha = 0.25f)
                    MonitoringBadgeLevel.PREVENTIVE ->
                        coiaColors.preventive to coiaColors.preventiveContainer.copy(alpha = 0.30f)
                    MonitoringBadgeLevel.CRITICAL ->
                        coiaColors.critical to coiaColors.criticalContainer.copy(alpha = 0.35f)
                }

                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_hero_cockpit),
                                contentDescription = "Painel do veículo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                                            )
                                        )
                                    )
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = containerColor,
                                    shape = CircleShape
                                ) {
                                    Icon(
                                        imageVector = when (uiState.monitoringSummary.level) {
                                            MonitoringBadgeLevel.CRITICAL -> Icons.Filled.Warning
                                            MonitoringBadgeLevel.PREVENTIVE -> Icons.Filled.Warning
                                            MonitoringBadgeLevel.NORMAL -> Icons.Filled.CheckCircle
                                            MonitoringBadgeLevel.DISCONNECTED -> Icons.Filled.DirectionsCar
                                        },
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier
                                            .padding(6.dp)
                                            .size(18.dp)
                                    )
                                }
                                Text(
                                    text = uiState.monitoringSummary.headline,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = uiState.monitoringSummary.explanation,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = uiState.monitoringSummary.limitationsNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (uiState.connectionState is ObdConnectionState.Disconnected) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = onOpenConnectionSheet,
                                        modifier = Modifier.testTag("hero_connect_obd_button")
                                    ) {
                                        Text("Conectar OBD2 / Simulador")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Leitura Rápida dos Parâmetros Essenciais
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Parâmetros principais", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onNavigateToTelemetry) {
                        Text("Ver telemetria")
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickMetricTile(
                        title = "Arrefecimento",
                        value = snapshot?.coolantTempC?.let { "$it °C" } ?: "--",
                        icon = Icons.Filled.Thermostat,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToTelemetry
                    )
                    QuickMetricTile(
                        title = "Motor (RPM)",
                        value = snapshot?.rpm?.toString() ?: "--",
                        icon = Icons.Filled.Speed,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToTelemetry
                    )
                    QuickMetricTile(
                        title = "Bateria",
                        value = snapshot?.batteryVoltage?.let { "%.1f V".format(it) } ?: "--",
                        icon = Icons.Filled.BatteryChargingFull,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToTelemetry
                    )
                }

                if (isAdvanced && snapshot != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickMetricTile(
                            title = "Velocidade",
                            value = snapshot.speedKmh?.let { "$it km/h" } ?: "--",
                            icon = Icons.Filled.DirectionsCar,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToTelemetry
                        )
                        QuickMetricTile(
                            title = "Carga",
                            value = snapshot.engineLoadPct?.let { "$it%" } ?: "--",
                            icon = Icons.Filled.Speed,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToTelemetry
                        )
                        QuickMetricTile(
                            title = "Coletor",
                            value = snapshot.intakePressureKpa?.let { "$it kPa" } ?: "--",
                            icon = Icons.Filled.Speed,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToTelemetry
                        )
                    }
                }
            }

            // Acesso rápido ao Copiloto CoIA
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable(onClick = onNavigateToCopilot)
                        .testTag("dashboard_copilot_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_coia_avatar),
                            contentDescription = "Avatar do Copiloto CoIA",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text("Perguntar ao Copiloto CoIA", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = "Tire dúvidas sobre alertas, consumo, ruídos ou códigos do seu carro.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Abrir Copiloto",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Últimos alertas
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Últimos alertas", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onNavigateToDiagnostics) {
                        Text("Diagnóstico")
                    }
                }

                if (unackedAlerts.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Nenhum alerta pendente no momento.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        unackedAlerts.forEach { alert ->
                            val sev = runCatching { SeverityLevel.valueOf(alert.severity) }
                                .getOrDefault(SeverityLevel.PREVENTIVE)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SeverityTag(severity = sev, isSimulated = alert.isSimulated)
                                    Text(alert.title, style = MaterialTheme.typography.titleSmall)
                                    Text(alert.message, style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { onAcknowledgeAlert(alert.id) }) {
                                            Text("Entendido")
                                        }
                                        TextButton(onClick = onNavigateToCopilot) {
                                            Text("Analisar no Copiloto")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                AssistantDisclaimerBanner()
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun QuickMetricTile(
    title: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
