package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DrivingFrequency
import com.example.data.local.ExplanationStyle
import com.example.data.local.KnowledgeLevel
import com.example.data.local.UsagePurpose

private data class VehicleTemplatePreset(
    val label: String,
    val brand: String,
    val model: String,
    val year: Int,
    val engine: String,
    val fuel: String,
    val odometer: Int
)

private val PRESET_VEHICLES = listOf(
    VehicleTemplatePreset("Hatch 1.0 Flex", "Hyundai", "HB20", 2021, "1.0 Kappa Flex", "Flex", 48500),
    VehicleTemplatePreset("Sedan 1.6/2.0", "Toyota", "Corolla", 2020, "2.0 Dynamic Force", "Flex", 62000),
    VehicleTemplatePreset("SUV Turbo", "Volkswagen", "T-Cross", 2022, "1.0 200 TSI", "Flex", 34000)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    onComplete: (
        driverName: String,
        knowledgeLevel: KnowledgeLevel,
        usagePurpose: UsagePurpose,
        drivingFrequency: DrivingFrequency,
        explanationStyle: ExplanationStyle,
        interests: List<String>,
        vehicleNickname: String,
        brand: String,
        model: String,
        year: Int,
        engineSpec: String,
        fuelType: String,
        odometerKm: Int,
        startSimulatorImmediately: Boolean
    ) -> Unit
) {
    var step by remember { mutableIntStateOf(1) }

    // Passo 1: Motorista
    var driverName by remember { mutableStateOf("") }
    var knowledgeLevel by remember { mutableStateOf(KnowledgeLevel.BEGINNER) }
    var usagePurpose by remember { mutableStateOf(UsagePurpose.DAILY_COMMUTE) }
    var drivingFrequency by remember { mutableStateOf(DrivingFrequency.DAILY) }
    var explanationStyle by remember { mutableStateOf(ExplanationStyle.SIMPLE) }
    val allInterests = listOf("Manutenção preventiva", "Economia de combustível", "Viagens em família", "Telemetria e desempenho")
    var selectedInterests by remember { mutableStateOf(setOf("Manutenção preventiva", "Economia de combustível")) }

    // Passo 2: Veículo
    var nickname by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("Hyundai") }
    var model by remember { mutableStateOf("HB20") }
    var yearText by remember { mutableStateOf("2021") }
    var engineSpec by remember { mutableStateOf("1.0 Flex") }
    var fuelType by remember { mutableStateOf("Flex") }
    var odometerText by remember { mutableStateOf("48500") }
    var startSimulator by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Cabeçalho com arte do cockpit
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_cockpit),
                        contentDescription = "Banner do CoIA",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(MaterialTheme.shapes.large)
                    )
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "CoIA — Seu Copiloto de IA",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = if (step == 1) {
                                "Etapa 1 de 2 • Vamos adaptar a linguagem para você"
                            } else {
                                "Etapa 2 de 2 • Cadastre seu primeiro veículo"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (step == 1) {
                OutlinedTextField(
                    value = driverName,
                    onValueChange = { driverName = it },
                    label = { Text("Como gostaria de ser chamado?") },
                    placeholder = { Text("Ex.: Lucas") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_name_input")
                )

                Text("Qual é seu nível de conhecimento automotivo?", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    KnowledgeLevel.entries.forEach { level ->
                        FilterChip(
                            selected = knowledgeLevel == level,
                            onClick = {
                                knowledgeLevel = level
                                explanationStyle = when (level) {
                                    KnowledgeLevel.BEGINNER -> ExplanationStyle.SIMPLE
                                    KnowledgeLevel.INTERMEDIATE -> ExplanationStyle.BALANCED
                                    KnowledgeLevel.ENTHUSIAST -> ExplanationStyle.TECHNICAL
                                }
                            },
                            label = { Text(level.labelPt) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Text("Principal uso do veículo", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UsagePurpose.entries.forEach { purpose ->
                        FilterChip(
                            selected = usagePurpose == purpose,
                            onClick = { usagePurpose = purpose },
                            label = { Text(purpose.labelPt) }
                        )
                    }
                }

                Text("Frequência de condução", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DrivingFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = drivingFrequency == freq,
                            onClick = { drivingFrequency = freq },
                            label = { Text(freq.labelPt) }
                        )
                    }
                }

                Text("Como prefere as explicações do Copiloto?", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExplanationStyle.entries.forEach { style ->
                        FilterChip(
                            selected = explanationStyle == style,
                            onClick = { explanationStyle = style },
                            label = { Text(style.labelPt) }
                        )
                    }
                }

                Text("Interesses principais", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allInterests.forEach { item ->
                        FilterChip(
                            selected = item in selectedInterests,
                            onClick = {
                                selectedInterests = if (item in selectedInterests && selectedInterests.size > 1) {
                                    selectedInterests - item
                                } else {
                                    selectedInterests + item
                                }
                            },
                            label = { Text(item) }
                        )
                    }
                }

                Button(
                    onClick = { step = 2 },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_next_button")
                ) {
                    Text("Avançar para dados do veículo")
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }
            } else {
                Text("Preenchimento assistido rápido (opcional)", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PRESET_VEHICLES.forEach { preset ->
                        FilterChip(
                            selected = brand == preset.brand && model == preset.model,
                            onClick = {
                                brand = preset.brand
                                model = preset.model
                                yearText = preset.year.toString()
                                engineSpec = preset.engine
                                fuelType = preset.fuel
                                odometerText = preset.odometer.toString()
                                nickname = "${preset.brand} ${preset.model}"
                            },
                            leadingIcon = { Icon(Icons.Filled.DirectionsCar, contentDescription = null) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text("Marca") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Modelo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = yearText,
                        onValueChange = { yearText = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text("Ano") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = odometerText,
                        onValueChange = { odometerText = it.filter { ch -> ch.isDigit() }.take(7) },
                        label = { Text("Quilometragem (km)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = engineSpec,
                        onValueChange = { engineSpec = it },
                        label = { Text("Motorização") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fuelType,
                        onValueChange = { fuelType = it },
                        label = { Text("Combustível") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text("Apelido do veículo (opcional)") },
                    placeholder = { Text("Ex.: Carro da família") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Iniciar com Simulador OBD2", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Permite testar leitura e Copiloto imediatamente sem adaptador físico.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(checked = startSimulator, onCheckedChange = { startSimulator = it })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { step = 1 },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Voltar")
                    }
                    Button(
                        onClick = {
                            onComplete(
                                driverName,
                                knowledgeLevel,
                                usagePurpose,
                                drivingFrequency,
                                explanationStyle,
                                selectedInterests.toList(),
                                nickname,
                                brand.ifBlank { "Veículo" },
                                model.ifBlank { "Padrão" },
                                yearText.toIntOrNull() ?: 2020,
                                engineSpec.ifBlank { "1.0" },
                                fuelType.ifBlank { "Flex" },
                                odometerText.toIntOrNull() ?: 0,
                                startSimulator
                            )
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("onboarding_finish_button")
                    ) {
                        Text("Começar no CoIA")
                    }
                }
            }
        }
    }
}
