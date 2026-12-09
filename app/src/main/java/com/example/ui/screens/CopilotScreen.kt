package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.GroundingSource
import com.example.data.local.CopilotMessageEntity
import com.example.data.local.DiagnosticStatus
import com.example.ui.CoiaMainUiState
import com.example.ui.CopilotStreamUiState
import com.example.ui.components.AssistantDisclaimerBanner
import com.example.ui.theme.LocalCoiaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CopilotScreen(
    uiState: CoiaMainUiState,
    onSendMessage: (String) -> Unit,
    onClearConversation: () -> Unit,
    prefillPrompt: String? = null,
    onConsumePrefill: () -> Unit = {}
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val coiaColors = LocalCoiaColors.current

    LaunchedEffect(prefillPrompt) {
        if (!prefillPrompt.isNullOrBlank()) {
            inputText = prefillPrompt
            onConsumePrefill()
        }
    }

    LaunchedEffect(uiState.copilotMessages.size, uiState.copilotStreamState) {
        if (uiState.copilotMessages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.copilotMessages.size - 1)
        }
    }

    val activeDtcs = uiState.diagnostics.filter { it.status == DiagnosticStatus.ACTIVE.name }
    val suggestions = buildList {
        add("Como está o funcionamento do meu carro agora?")
        if (activeDtcs.isNotEmpty()) {
            add("Explique o código ${activeDtcs.first().dtcCode} e o que devo fazer")
        } else {
            add("Quais cuidados preventivos recomenda para este mês?")
        }
        add("Qual óleo e cuidados recomendados para o meu motor?")
        add("Checklist rápido antes de viajar")
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Cabeçalho limpo e conversacional (sem expor limites de tokens ao usuário)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_coia_avatar),
                        contentDescription = "Avatar Copiloto CoIA",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                    )
                    Column {
                        Text("Copiloto CoIA", style = MaterialTheme.typography.titleLarge)
                        val vehicleLabel = uiState.activeVehicle?.let { "${it.brand} ${it.model}" } ?: "Sem veículo"
                        val simSuffix = if (uiState.liveSnapshot?.isSimulated == true) " • Simulação" else ""
                        Text(
                            text = "$vehicleLabel$simSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (uiState.copilotMessages.isNotEmpty()) {
                    IconButton(onClick = onClearConversation) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Limpar conversa")
                    }
                }
            }

            // Área de mensagens estilo chat natural
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (uiState.copilotMessages.isEmpty() && uiState.copilotStreamState is CopilotStreamUiState.Idle) {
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
                                Text(
                                    text = "Olá${uiState.driverProfile?.name?.let { ", $it" } ?: ""}! Sou o CoIA.",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Conheço os dados do seu carro e o resumo da telemetria quando conectada. Pode conversar comigo naturalmente sobre alertas, consumo, especificações ou manutenção.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    suggestions.forEach { prompt ->
                                        AssistChip(
                                            onClick = { onSendMessage(prompt) },
                                            label = { Text(prompt, style = MaterialTheme.typography.bodySmall) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(uiState.copilotMessages, key = { it.id }) { msg ->
                    ChatBubble(message = msg)
                }

                when (val stream = uiState.copilotStreamState) {
                    is CopilotStreamUiState.Loading -> {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "CoIA está pensando...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    is CopilotStreamUiState.Streaming -> {
                        item {
                            ChatBubble(
                                message = CopilotMessageEntity(
                                    vehicleId = 0L,
                                    role = "model",
                                    content = stream.partialText
                                )
                            )
                        }
                    }
                    is CopilotStreamUiState.Error -> {
                        item {
                            Surface(
                                color = coiaColors.criticalContainer,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Não foi possível responder agora: ${stream.message}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = coiaColors.critical,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                    is CopilotStreamUiState.Idle -> Unit
                }
            }

            AssistantDisclaimerBanner(
                text = "O Copiloto não executa comandos no carro e nunca substitui avaliação presencial de um mecânico."
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Pergunte sobre seu carro...") },
                    maxLines = 3,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("copilot_message_input")
                )
                val isBusy = uiState.copilotStreamState is CopilotStreamUiState.Loading ||
                    uiState.copilotStreamState is CopilotStreamUiState.Streaming
                FilledIconButton(
                    onClick = {
                        val toSend = inputText.trim()
                        if (toSend.isNotEmpty() && !isBusy) {
                            inputText = ""
                            onSendMessage(toSend)
                        }
                    },
                    enabled = inputText.isNotBlank() && !isBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copilot_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar pergunta ao Copiloto")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatBubble(message: CopilotMessageEntity) {
    val isUser = message.role == "user"
    val coiaColors = LocalCoiaColors.current
    val uriHandler = LocalUriHandler.current
    val sources = remember(message.contextTag) { parseGroundingSources(message.contextTag) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surface
            },
            contentColor = if (isUser) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (message.isOfflineFallback) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.CloudOff,
                            contentDescription = "Modo offline",
                            tint = coiaColors.preventive,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "ORIENTAÇÃO LOCAL OFFLINE",
                            style = MaterialTheme.typography.labelSmall,
                            color = coiaColors.preventive,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (sources.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sources.forEach { source ->
                            AssistChip(
                                onClick = { runCatching { uriHandler.openUri(source.uri) } },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Public,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = source.title.take(28),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseGroundingSources(contextTag: String): List<GroundingSource> {
    if ("sources=" !in contextTag) return emptyList()
    val raw = contextTag.substringAfter("sources=").substringBefore("|")
    if (raw.isBlank()) return emptyList()
    return raw.split(";;").mapNotNull { entry ->
        val parts = entry.split("::", limit = 2)
        if (parts.size == 2 && parts[1].startsWith("http")) {
            GroundingSource(title = parts[0], uri = parts[1])
        } else {
            null
        }
    }
}
