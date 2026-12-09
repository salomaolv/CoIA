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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.local.DriverProfileEntity
import com.example.data.local.ExplanationStyle
import com.example.data.local.KnowledgeLevel
import com.example.data.prefs.BtConnectionPreference
import com.example.data.prefs.PlanTier
import com.example.data.prefs.ThemeMode
import com.example.ui.CoiaMainUiState
import com.example.ui.components.UpdatePriorityBadge
import com.example.update.AppUpdateInfoModel
import com.example.update.AppUpdateUiState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.size
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsScreen(
    uiState: CoiaMainUiState,
    onBack: () -> Unit,
    onUpdateDriverProfile: (DriverProfileEntity) -> Unit,
    onDeleteDriverLearning: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAdvancedMode: (Boolean) -> Unit,
    onSetBtPreference: (BtConnectionPreference) -> Unit,
    onSetShareTelemetryWithAi: (Boolean) -> Unit,
    onSetSaveTripHistory: (Boolean) -> Unit,
    onRequestOptionalCloudSync: () -> Unit,
    onNavigateToVehicles: () -> Unit,
    onCheckUpdatesManual: () -> Unit = {},
    onStartUpdate: (AppUpdateInfoModel) -> Unit = {},
    onCompleteFlexibleInstall: () -> Unit = {},
    onRetryUpdate: (AppUpdateInfoModel?) -> Unit = {}
) {
    val profile = uiState.driverProfile
    val prefs = uiState.preferences

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                    Column {
                        Text("Perfil e Configurações", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "Personalização, privacidade e comunicação",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Perfil do Motorista & Aprendizado Local
            if (profile != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Perfil do motorista (${profile.name})", style = MaterialTheme.typography.titleMedium)

                            Text("Nível de conhecimento automotivo", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KnowledgeLevel.entries.forEach { lvl ->
                                    FilterChip(
                                        selected = profile.knowledgeLevel == lvl.name,
                                        onClick = { onUpdateDriverProfile(profile.copy(knowledgeLevel = lvl.name)) },
                                        label = { Text(lvl.labelPt.substringBefore(" —")) }
                                    )
                                }
                            }

                            Text("Estilo das explicações do Copiloto", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ExplanationStyle.entries.forEach { st ->
                                    FilterChip(
                                        selected = profile.explanationStyle == st.name,
                                        onClick = { onUpdateDriverProfile(profile.copy(explanationStyle = st.name)) },
                                        label = { Text(st.labelPt.substringBefore(" (")) }
                                    )
                                }
                            }

                            Text(
                                text = "Padrões aprendidos no dispositivo (${profile.learnedTripsCount} viagens): ${profile.learnedTypicalRpmBand}. ${profile.learnedDrivingProfileNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            TextButton(
                                onClick = onDeleteDriverLearning,
                                modifier = Modifier.testTag("reset_profile_button")
                            ) {
                                Text("Redefinir perfil e memória local", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // Experiência & Aparência
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Experiência e Aparência", style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Modo Avançado", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Exibe parâmetros técnicos, pressão do coletor, ajuste de combustível e gráficos completos.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = prefs.isAdvancedMode, onCheckedChange = onSetAdvancedMode)
                        }

                        Text("Tema visual (Dark mode opcional)", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = prefs.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    label = { Text(mode.labelPt) }
                                )
                            }
                        }
                    }
                }
            }

            // Comunicação OBD2
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Preferências de comunicação OBD2", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BtConnectionPreference.entries.forEach { bt ->
                                FilterChip(
                                    selected = prefs.btPreference == bt,
                                    onClick = { onSetBtPreference(bt) },
                                    label = { Text(bt.labelPt) }
                                )
                            }
                        }
                    }
                }
            }

            // Privacidade e Nuvem Opcional
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Privacidade e Armazenamento Local", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enviar resumo de telemetria à IA", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Envia apenas médias compactas (nunca leituras brutas contínuas) ao Copiloto.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = prefs.shareTelemetryWithAi, onCheckedChange = onSetShareTelemetryWithAi)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Salvar histórico de viagens localmente", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Armazenado apenas no aparelho via Room, sem conta obrigatória.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = prefs.saveTripHistory, onCheckedChange = onSetSaveTripHistory)
                        }

                        OutlinedButton(onClick = onRequestOptionalCloudSync) {
                            Text("Sincronização opcional em nuvem (Futuro)")
                        }
                    }
                }
            }

            // Gerenciamento de Veículos & Estrutura Freemium
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Plano e Veículos", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Plano atual: ${PlanTier.FREE.labelPt}. Preparado para futura expansão CoIA Plus com pesquisas técnicas ampliadas. Alertas críticos de segurança e monitoramento OBD2 nunca são bloqueados.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = onNavigateToVehicles) {
                            Text("Gerenciar veículos (${uiState.vehicles.size})")
                        }
                    }
                }
            }

            // Versão e Atualizações (Sistema Modular)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Versão e Atualizações", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Versão instalada: ${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE}) • Canal: ${uiState.distributionChannel.labelPt}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val lastCheckedText = if (prefs.lastUpdateCheckMs > 0L) {
                            val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                            "Última verificação: ${fmt.format(Date(prefs.lastUpdateCheckMs))}"
                        } else {
                            "Verificação automática ativa a cada 12h."
                        }
                        Text(
                            text = lastCheckedText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        when (val upd = uiState.appUpdateState) {
                            AppUpdateUiState.Checking -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Verificando atualizações...", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            is AppUpdateUiState.UpToDate -> {
                                Text(
                                    text = "Você já está usando a versão mais recente disponível.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            is AppUpdateUiState.ChannelNotConfigured -> {
                                Text(
                                    text = upd.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            is AppUpdateUiState.UpdateAvailable -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Nova versão ${upd.info.availableVersionName}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    UpdatePriorityBadge(priority = upd.info.priority)
                                }
                                Text(upd.info.releaseNotes, style = MaterialTheme.typography.bodySmall)
                                Button(onClick = { onStartUpdate(upd.info) }) {
                                    Text("Atualizar para ${upd.info.availableVersionName}")
                                }
                            }
                            is AppUpdateUiState.Downloading -> {
                                Text(
                                    text = "Baixando atualização ${upd.info.availableVersionName}...",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            is AppUpdateUiState.ReadyToInstall -> {
                                Button(onClick = onCompleteFlexibleInstall) {
                                    Text("Reiniciar e instalar ${upd.info.availableVersionName}")
                                }
                            }
                            is AppUpdateUiState.Error -> {
                                Text(
                                    text = upd.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                if (upd.canRetry) {
                                    OutlinedButton(onClick = { onRetryUpdate(upd.lastKnownInfo) }) {
                                        Text("Tentar novamente")
                                    }
                                }
                            }
                            AppUpdateUiState.Idle -> Unit
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onCheckUpdatesManual,
                                enabled = uiState.appUpdateState !is AppUpdateUiState.Checking,
                                modifier = Modifier.testTag("check_updates_button")
                            ) {
                                Text("Verificar atualizações")
                            }
                        }

                        Text(
                            text = "Atualizações preservam veículos, perfil do motorista, histórico OBD2 e memória do Copiloto.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
