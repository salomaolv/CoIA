package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.LocalCoiaColors
import com.example.update.AppUpdateInfoModel
import com.example.update.AppUpdateUiState
import com.example.update.UpdateMode
import com.example.update.UpdatePriority

@Composable
fun UpdatePriorityBadge(priority: UpdatePriority) {
    val coiaColors = LocalCoiaColors.current
    val (bg, fg) = when (priority) {
        UpdatePriority.CRITICAL -> coiaColors.criticalContainer to coiaColors.critical
        UpdatePriority.HIGH -> coiaColors.preventiveContainer to coiaColors.preventive
        UpdatePriority.MEDIUM -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        UpdatePriority.LOW -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = bg,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = priority.labelPt.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun FlexibleUpdateBannerCard(
    updateState: AppUpdateUiState,
    onStartUpdate: (AppUpdateInfoModel) -> Unit,
    onCompleteFlexibleInstall: () -> Unit,
    onPostponeUpdate: (AppUpdateInfoModel) -> Unit,
    onRetryUpdate: (AppUpdateInfoModel?) -> Unit,
    onDismissError: () -> Unit
) {
    val coiaColors = LocalCoiaColors.current

    when (updateState) {
        is AppUpdateUiState.UpdateAvailable -> {
            val info = updateState.info
            if (info.updateMode == UpdateMode.MANDATORY) return
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("flexible_update_banner")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SystemUpdate,
                                contentDescription = "Atualização disponível",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Nova versão ${info.availableVersionName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        UpdatePriorityBadge(priority = info.priority)
                    }

                    Text(
                        text = info.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Versão atual: ${info.currentVersionName} • Seus veículos e histórico serão mantidos.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onPostponeUpdate(info) },
                            modifier = Modifier.testTag("postpone_update_button")
                        ) {
                            Text("Agora não")
                        }
                        Button(
                            onClick = { onStartUpdate(info) },
                            modifier = Modifier.testTag("start_flexible_update_button")
                        ) {
                            Text("Atualizar")
                        }
                    }
                }
            }
        }

        is AppUpdateUiState.Downloading -> {
            val info = updateState.info
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_downloading_banner")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = "Baixando atualização",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Baixando versão ${info.availableVersionName}...",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    val fraction = updateState.progressFraction
                    if (fraction != null) {
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        is AppUpdateUiState.ReadyToInstall -> {
            Card(
                colors = CardDefaults.cardColors(containerColor = coiaColors.healthyContainer.copy(alpha = 0.25f)),
                border = BorderStroke(1.dp, coiaColors.healthy.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_ready_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = "Reiniciar para concluir",
                            tint = coiaColors.healthy
                        )
                        Column {
                            Text(
                                text = "Atualização ${updateState.info.availableVersionName} baixada",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Reinicie o app para concluir preservando seus dados.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Button(
                        onClick = onCompleteFlexibleInstall,
                        modifier = Modifier.testTag("complete_flexible_update_button")
                    ) {
                        Text("Reiniciar")
                    }
                }
            }
        }

        is AppUpdateUiState.Error -> {
            if (updateState.isMandatoryBlocked || updateState.lastKnownInfo == null) return
            Card(
                colors = CardDefaults.cardColors(containerColor = coiaColors.preventiveContainer.copy(alpha = 0.22f)),
                border = BorderStroke(1.dp, coiaColors.preventive.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_error_banner")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Erro de atualização",
                            tint = coiaColors.preventive,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismissError) {
                            Text("Dispensar")
                        }
                        if (updateState.canRetry) {
                            Button(onClick = { onRetryUpdate(updateState.lastKnownInfo) }) {
                                Text("Tentar novamente")
                            }
                        }
                    }
                }
            }
        }

        else -> Unit
    }
}

@Composable
fun MandatoryUpdateDialog(
    updateState: AppUpdateUiState,
    onStartUpdate: (AppUpdateInfoModel) -> Unit,
    onRetryUpdate: (AppUpdateInfoModel) -> Unit
) {
    val mandatoryInfo: AppUpdateInfoModel?
    val errorNotice: String?

    when (updateState) {
        is AppUpdateUiState.UpdateAvailable -> {
            if (updateState.info.updateMode == UpdateMode.MANDATORY) {
                mandatoryInfo = updateState.info
                errorNotice = null
            } else {
                mandatoryInfo = null
                errorNotice = null
            }
        }
        is AppUpdateUiState.Error -> {
            if (updateState.isMandatoryBlocked && updateState.lastKnownInfo != null) {
                mandatoryInfo = updateState.lastKnownInfo
                errorNotice = updateState.message
            } else {
                mandatoryInfo = null
                errorNotice = null
            }
        }
        else -> {
            mandatoryInfo = null
            errorNotice = null
        }
    }

    if (mandatoryInfo == null) return

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        icon = {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = "Atualização obrigatória"
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Atualização obrigatória (${mandatoryInfo.availableVersionName})")
                UpdatePriorityBadge(priority = mandatoryInfo.priority)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = mandatoryInfo.releaseNotes,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!errorNotice.isNullOrBlank()) {
                    Text(
                        text = errorNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "Todos os seus veículos, preferências, diagnósticos e memória do Copiloto permanecem intactos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (errorNotice != null) onRetryUpdate(mandatoryInfo) else onStartUpdate(mandatoryInfo)
                },
                modifier = Modifier.testTag("mandatory_update_confirm_button")
            ) {
                Text(if (errorNotice != null) "Tentar novamente" else "Atualizar agora")
            }
        }
    )
}
