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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.VehicleEntity
import com.example.ui.CoiaMainUiState
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VehicleScreen(
    uiState: CoiaMainUiState,
    onSelectVehicle: (Long) -> Unit,
    onSaveVehicle: (VehicleEntity) -> Unit,
    onAddMaintenance: (serviceType: String, description: String, odometerKm: Int, costBrl: Double?, nextDueKm: Int?) -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToProfile: () -> Unit
) {
    val active = uiState.activeVehicle
    var showEditDialog by remember { mutableStateOf(false) }
    var editingExisting by remember { mutableStateOf<VehicleEntity?>(null) }
    var showMaintenanceDialog by remember { mutableStateOf(false) }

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
                        Text("Meu veículo", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "Perfil técnico, sensores e manutenções",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            editingExisting = null
                            showEditDialog = true
                        },
                        modifier = Modifier.testTag("add_vehicle_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Novo")
                    }
                }
            }

            // Seletor de veículos cadastrados
            if (uiState.vehicles.size > 1) {
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        uiState.vehicles.forEach { v ->
                            FilterChip(
                                selected = v.id == active?.id,
                                onClick = { onSelectVehicle(v.id) },
                                leadingIcon = { Icon(Icons.Filled.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("${v.brand} ${v.model} (${v.year})") }
                            )
                        }
                    }
                }
            }

            if (active != null) {
                // Ficha do Veículo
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = active.nickname.ifBlank { "${active.brand} ${active.model}" },
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "${active.brand} ${active.model} • ${active.year} • ${active.engineSpec} (${active.fuelType})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingExisting = active
                                        showEditDialog = true
                                    },
                                    modifier = Modifier.testTag("edit_vehicle_button")
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Editar veículo")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                InfoMiniBox("Quilometragem", "${active.odometerKm} km", Modifier.weight(1f))
                                InfoMiniBox("Protocolo OBD2", active.protocolHint.take(24), Modifier.weight(1f))
                            }

                            if (active.vin.isNotBlank()) {
                                Text(
                                    text = "Chassi / VIN: ${active.vin}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (active.modificationsNotes.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Observações / Modificações: ${active.modificationsNotes}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Perfil de funcionamento & Sensores disponíveis
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Perfil de funcionamento & sensores", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Referência do veículo: arrefecimento ~${active.baselineCoolantC.toInt()} °C • marcha lenta ~${active.baselineIdleRpm} rpm • bateria ~${"%.1f".format(active.baselineBatteryV)} V.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            val pidsText = if (active.supportedPidsCsv.isBlank()) {
                                "Conecte um adaptador OBD2 ou o Simulador para mapear automaticamente os PIDs suportados por este carro."
                            } else {
                                "PIDs identificados: ${active.supportedPidsCsv.replace(",", ", ")}"
                            }
                            Text(
                                text = pidsText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Ocorrências registradas: ${uiState.diagnostics.size} código(s) no histórico.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Manutenções
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Histórico de manutenção", style = MaterialTheme.typography.titleMedium)
                        TextButton(
                            onClick = { showMaintenanceDialog = true },
                            modifier = Modifier.testTag("add_maintenance_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Registrar")
                        }
                    }
                }

                if (uiState.maintenances.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Nenhuma manutenção registrada ainda. Registre trocas de óleo, filtros ou revisões para que o Copiloto considere o histórico.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(uiState.maintenances, key = { it.id }) { m ->
                        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(m.performedAt))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(m.serviceType, style = MaterialTheme.typography.titleSmall)
                                    if (m.description.isNotBlank()) {
                                        Text(m.description, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(
                                        text = "$dateStr • ${m.odometerKm} km" +
                                            (m.nextDueKm?.let { " • Próxima: $it km" } ?: ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Atalhos para Histórico Completo e Perfil & Configurações
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onNavigateToHistory,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vehicle_to_history_button")
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Histórico")
                    }
                    OutlinedButton(
                        onClick = onNavigateToProfile,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vehicle_to_profile_button")
                    ) {
                        Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Perfil e Config.")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    if (showEditDialog) {
        VehicleEditDialog(
            initial = editingExisting,
            onDismiss = { showEditDialog = false },
            onConfirm = { saved ->
                onSaveVehicle(saved)
                showEditDialog = false
            }
        )
    }

    if (showMaintenanceDialog && active != null) {
        AddMaintenanceDialog(
            currentOdometer = active.odometerKm,
            onDismiss = { showMaintenanceDialog = false },
            onConfirm = { type, desc, odo, cost, nextKm ->
                onAddMaintenance(type, desc, odo, cost, nextKm)
                showMaintenanceDialog = false
            }
        )
    }
}

@Composable
private fun InfoMiniBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun VehicleEditDialog(
    initial: VehicleEntity?,
    onDismiss: () -> Unit,
    onConfirm: (VehicleEntity) -> Unit
) {
    var nickname by remember { mutableStateOf(initial?.nickname.orEmpty()) }
    var brand by remember { mutableStateOf(initial?.brand.orEmpty()) }
    var model by remember { mutableStateOf(initial?.model.orEmpty()) }
    var yearText by remember { mutableStateOf((initial?.year ?: 2021).toString()) }
    var engine by remember { mutableStateOf(initial?.engineSpec ?: "1.0 Flex") }
    var fuel by remember { mutableStateOf(initial?.fuelType ?: "Flex") }
    var odometer by remember { mutableStateOf((initial?.odometerKm ?: 40000).toString()) }
    var vin by remember { mutableStateOf(initial?.vin.orEmpty()) }
    var mods by remember { mutableStateOf(initial?.modificationsNotes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Adicionar veículo" else "Editar veículo") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text("Marca") }, singleLine = true)
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Modelo") }, singleLine = true)
                OutlinedTextField(
                    value = yearText,
                    onValueChange = { yearText = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text("Ano") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(value = engine, onValueChange = { engine = it }, label = { Text("Motorização") }, singleLine = true)
                OutlinedTextField(value = fuel, onValueChange = { fuel = it }, label = { Text("Combustível") }, singleLine = true)
                OutlinedTextField(
                    value = odometer,
                    onValueChange = { odometer = it.filter { c -> c.isDigit() }.take(7) },
                    label = { Text("Quilometragem (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Apelido (opcional)") }, singleLine = true)
                OutlinedTextField(value = vin, onValueChange = { vin = it.uppercase().take(17) }, label = { Text("Chassi / VIN (opcional)") }, singleLine = true)
                OutlinedTextField(value = mods, onValueChange = { mods = it }, label = { Text("Modificações / Observações") }, maxLines = 3)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val base = initial ?: VehicleEntity(
                        nickname = "",
                        brand = "",
                        model = "",
                        year = 2021,
                        engineSpec = "",
                        fuelType = "",
                        odometerKm = 0
                    )
                    onConfirm(
                        base.copy(
                            nickname = nickname.ifBlank { "$brand $model" },
                            brand = brand.ifBlank { "Veículo" },
                            model = model.ifBlank { "Modelo" },
                            year = yearText.toIntOrNull() ?: 2021,
                            engineSpec = engine.ifBlank { "1.0" },
                            fuelType = fuel.ifBlank { "Flex" },
                            odometerKm = odometer.toIntOrNull() ?: 0,
                            vin = vin.trim(),
                            modificationsNotes = mods.trim()
                        )
                    )
                }
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddMaintenanceDialog(
    currentOdometer: Int,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Int, Double?, Int?) -> Unit
) {
    var serviceType by remember { mutableStateOf("Troca de óleo e filtro") }
    var description by remember { mutableStateOf("") }
    var odometer by remember { mutableStateOf(currentOdometer.toString()) }
    var nextDue by remember { mutableStateOf((currentOdometer + 10_000).toString()) }

    val quickServices = listOf("Troca de óleo e filtro", "Revisão periódica", "Pastilhas de freio", "Bateria", "Velas de ignição")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registrar manutenção") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quickServices.forEach { preset ->
                        AssistChip(onClick = { serviceType = preset }, label = { Text(preset) })
                    }
                }
                OutlinedTextField(value = serviceType, onValueChange = { serviceType = it }, label = { Text("Serviço realizado") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Observações (peças, oficina)") }, maxLines = 2)
                OutlinedTextField(
                    value = odometer,
                    onValueChange = { odometer = it.filter { c -> c.isDigit() }.take(7) },
                    label = { Text("Quilometragem atual (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = nextDue,
                    onValueChange = { nextDue = it.filter { c -> c.isDigit() }.take(7) },
                    label = { Text("Próxima revisão sugerida (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        serviceType.ifBlank { "Manutenção" },
                        description,
                        odometer.toIntOrNull() ?: currentOdometer,
                        null,
                        nextDue.toIntOrNull()
                    )
                }
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
