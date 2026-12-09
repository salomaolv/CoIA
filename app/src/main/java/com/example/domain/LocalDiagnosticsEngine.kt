package com.example.domain

import com.example.data.local.AlertEntity
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.local.DriverProfileEntity
import com.example.data.local.ExplanationStyle
import com.example.data.local.KnowledgeLevel
import com.example.data.local.SeverityLevel
import com.example.data.local.TelemetryReadingEntity
import com.example.data.local.TripEntity
import com.example.data.local.VehicleEntity
import com.example.obd2.ObdLiveSnapshot
import kotlin.math.roundToInt

enum class MonitoringBadgeLevel {
    DISCONNECTED,
    NORMAL,
    PREVENTIVE,
    CRITICAL
}

data class VehicleMonitoringSummary(
    val level: MonitoringBadgeLevel,
    val headline: String,
    val explanation: String,
    val limitationsNote: String
)

data class TelemetryAggregate(
    val sampleCount: Int,
    val avgRpm: Int?,
    val maxRpm: Int?,
    val avgSpeedKmh: Int?,
    val avgCoolantC: Int?,
    val maxCoolantC: Int?,
    val avgLoadPct: Int?,
    val minBatteryV: Float?,
    val avgBatteryV: Float?,
    val coolantTrendPt: String,
    val isSimulated: Boolean
)

/**
 * Motor determinístico local: processa leituras, calcula médias e tendências,
 * gera alertas preventivos/críticos e produz orientações offline sem simular IA generativa.
 */
object LocalDiagnosticsEngine {

    fun evaluateMonitoringSummary(
        snapshot: ObdLiveSnapshot?,
        activeDtcs: List<DiagnosticRecordEntity>,
        alerts: List<AlertEntity>,
        vehicle: VehicleEntity?,
        isAdvancedMode: Boolean
    ): VehicleMonitoringSummary {
        if (snapshot == null) {
            return VehicleMonitoringSummary(
                level = MonitoringBadgeLevel.DISCONNECTED,
                headline = "Aguardando conexão OBD2",
                explanation = if (vehicle != null) {
                    "Conecte seu adaptador Bluetooth ou ative o Simulador OBD2 para acompanhar o ${vehicle.brand} ${vehicle.model} em tempo real."
                } else {
                    "Cadastre seu veículo e conecte um adaptador OBD2 ou use o modo Simulador."
                },
                limitationsNote = "Sem leitura ativa no momento. Os históricos salvos permanecem acessíveis."
            )
        }

        val simPrefix = if (snapshot.isSimulated) "[Simulado] " else ""
        val criticalAlert = alerts.firstOrNull { !it.isAcknowledged && it.severity == SeverityLevel.CRITICAL.name }
        val criticalDtc = activeDtcs.firstOrNull { it.severity == SeverityLevel.CRITICAL.name }

        val coolant = snapshot.coolantTempC
        if (coolant != null && coolant >= 110) {
            return VehicleMonitoringSummary(
                level = MonitoringBadgeLevel.CRITICAL,
                headline = "${simPrefix}Temperatura crítica ($coolant °C)",
                explanation = "O líquido de arrefecimento ultrapassou o limite seguro. Pare em local seguro, desligue o motor se possível e aguarde esfriar antes de verificar.",
                limitationsNote = "Orientação conservadora de segurança baseada no sensor de temperatura (PID 0105)."
            )
        }

        if (criticalAlert != null || criticalDtc != null) {
            return VehicleMonitoringSummary(
                level = MonitoringBadgeLevel.CRITICAL,
                headline = "${simPrefix}Atenção prioritária recomendada",
                explanation = criticalDtc?.let { "Código ${it.dtcCode}: ${it.title}. Evite trajetos longos até inspeção." }
                    ?: criticalAlert?.message.orEmpty(),
                limitationsNote = "O monitoramento OBD2 auxilia na triagem e não substitui avaliação presencial de um mecânico."
            )
        }

        val battery = snapshot.batteryVoltage
        if (coolant != null && coolant >= 103) {
            return VehicleMonitoringSummary(
                level = MonitoringBadgeLevel.PREVENTIVE,
                headline = "${simPrefix}Temperatura elevada ($coolant °C)",
                explanation = if (isAdvancedMode) {
                    "ECT acima da linha base (${vehicle?.baselineCoolantC?.toInt() ?: 90} °C). Observe atuação da ventoinha e carga do motor."
                } else {
                    "O motor está mais quente que o habitual. Observe o painel e evite esforços intensos se continuar subindo."
                },
                limitationsNote = "Variações pontuais podem ocorrer em trânsito pesado ou subida íngreme."
            )
        }

        if (battery != null && battery < 12.1f) {
            return VehicleMonitoringSummary(
                level = MonitoringBadgeLevel.PREVENTIVE,
                headline = "${simPrefix}Tensão elétrica baixa (${"%.1f".format(battery)} V)",
                explanation = "A tensão está abaixo do ideal para o sistema elétrico. Recomenda-se testar bateria e alternador em breve.",
                limitationsNote = "Leitura pode variar conforme consumo de acessórios (faróis, ar-condicionado)."
            )
        }

        if (activeDtcs.isNotEmpty()) {
            return VehicleMonitoringSummary(
                level = MonitoringBadgeLevel.PREVENTIVE,
                headline = "${simPrefix}${activeDtcs.size} código(s) registrado(s)",
                explanation = "Há registro OBD2 (${activeDtcs.first().dtcCode}) para acompanhar. Veja detalhes na aba Diagnóstico.",
                limitationsNote = "Um código DTC indica hipótese inicial do sistema monitorado, não peça confirmada."
            )
        }

        if (coolant != null && coolant < 70) {
            return VehicleMonitoringSummary(
                level = MonitoringBadgeLevel.NORMAL,
                headline = "${simPrefix}Motor em aquecimento ($coolant °C)",
                explanation = "Fase normal após a partida. Evite acelerações bruscas até atingir a faixa ideal (~85–95 °C).",
                limitationsNote = "Monitoramento contínuo de parâmetros disponíveis (${snapshot.supportedPids.size} PIDs)."
            )
        }

        return VehicleMonitoringSummary(
            level = MonitoringBadgeLevel.NORMAL,
            headline = "${simPrefix}Comportamento dentro do esperado",
            explanation = if (isAdvancedMode) {
                "Parâmetros compatíveis com a linha base do veículo. ${snapshot.supportedPids.size} PIDs ativos via ${snapshot.protocolName}."
            } else {
                "Os sensores monitorados estão estáveis neste momento. Continue atento à manutenção preventiva."
            },
            limitationsNote = "O monitoramento observa sensores eletrônicos disponíveis e não detecta desgastes puramente mecânicos (pneus, freios, suspensão)."
        )
    }

    fun detectLocalAlerts(
        snapshot: ObdLiveSnapshot,
        vehicle: VehicleEntity,
        recentAlerts: List<AlertEntity>
    ): AlertEntity? {
        val now = System.currentTimeMillis()
        fun recentlyEmitted(category: String): Boolean =
            recentAlerts.any { it.category == category && (now - it.createdAt) < 120_000L }

        val coolant = snapshot.coolantTempC
        if (coolant != null && coolant >= 110 && !recentlyEmitted("COOLANT_CRITICAL")) {
            return AlertEntity(
                vehicleId = vehicle.id,
                title = "Superaquecimento crítico ($coolant °C)",
                message = "Temperatura do motor muito alta. Estacione em local seguro assim que possível e desligue o motor para evitar danos graves.",
                severity = SeverityLevel.CRITICAL.name,
                category = "COOLANT_CRITICAL",
                isSimulated = snapshot.isSimulated
            )
        }

        if (coolant != null && coolant in 103..109 && !recentlyEmitted("COOLANT_HIGH")) {
            return AlertEntity(
                vehicleId = vehicle.id,
                title = "Temperatura acima da faixa habitual ($coolant °C)",
                message = "O motor está operando mais quente que a média (${vehicle.baselineCoolantC.toInt()} °C). Reduza a exigência e monitore a tendência.",
                severity = SeverityLevel.PREVENTIVE.name,
                category = "COOLANT_HIGH",
                isSimulated = snapshot.isSimulated
            )
        }

        val voltage = snapshot.batteryVoltage
        if (voltage != null && voltage < 11.8f && !recentlyEmitted("LOW_VOLTAGE")) {
            return AlertEntity(
                vehicleId = vehicle.id,
                title = "Tensão baixa de bateria (${"%.1f".format(voltage)} V)",
                message = "A tensão elétrica caiu abaixo de 11,8 V. Verifique bateria e alternador preventivamente.",
                severity = SeverityLevel.PREVENTIVE.name,
                category = "LOW_VOLTAGE",
                isSimulated = snapshot.isSimulated
            )
        }

        return null
    }

    fun aggregateReadings(readings: List<TelemetryReadingEntity>): TelemetryAggregate? {
        if (readings.isEmpty()) return null

        val rpms = readings.mapNotNull { it.rpm }
        val speeds = readings.mapNotNull { it.speedKmh }
        val coolants = readings.mapNotNull { it.coolantTempC }
        val loads = readings.mapNotNull { it.engineLoadPct }
        val volts = readings.mapNotNull { it.batteryVoltage }

        val coolantTrend = if (coolants.size >= 4) {
            val recentAvg = coolants.take(coolants.size / 2).average()
            val olderAvg = coolants.drop(coolants.size / 2).average()
            val diff = recentAvg - olderAvg
            when {
                diff > 3.0 -> "Em elevação (+${diff.roundToInt()} °C)"
                diff < -3.0 -> "Em redução (${diff.roundToInt()} °C)"
                else -> "Estável"
            }
        } else {
            "Estável"
        }

        return TelemetryAggregate(
            sampleCount = readings.size,
            avgRpm = rpms.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            maxRpm = rpms.maxOrNull(),
            avgSpeedKmh = speeds.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            avgCoolantC = coolants.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            maxCoolantC = coolants.maxOrNull(),
            avgLoadPct = loads.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            minBatteryV = volts.minOrNull(),
            avgBatteryV = volts.takeIf { it.isNotEmpty() }?.average()?.toFloat(),
            coolantTrendPt = coolantTrend,
            isSimulated = readings.any { it.isSimulated }
        )
    }

    /**
     * Atualiza padrões aprendidos do motorista de forma neutra e não moralista.
     */
    fun updateDriverLearning(
        current: DriverProfileEntity,
        trips: List<TripEntity>
    ): DriverProfileEntity {
        if (trips.isEmpty()) return current
        val avgMinutes = trips.map { it.durationMinutes }.average().roundToInt().coerceAtLeast(1)
        val avgRpm = trips.map { it.avgRpm }.average().roundToInt()
        val rpmBand = when {
            avgRpm < 1800 -> "Faixa baixa (até 1.800 rpm)"
            avgRpm < 2600 -> "Faixa moderada (1.800–2.600 rpm)"
            else -> "Faixa mais alta (acima de 2.600 rpm)"
        }
        val habitNote = when {
            avgMinutes < 15 -> "Trajetos curtos predominantes (~$avgMinutes min): atenção extra a aquecimento e bateria."
            avgMinutes > 35 -> "Trajetos prolongados (~$avgMinutes min): bom regime térmico para o motor."
            else -> "Trajetos urbanos médios (~$avgMinutes min)."
        }
        return current.copy(
            learnedAvgTripMinutes = avgMinutes,
            learnedTypicalRpmBand = rpmBand,
            learnedDrivingProfileNote = habitNote,
            learnedTripsCount = trips.size,
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Orientação determinística local: funciona 100% offline ou como via rápida sem custo de tokens.
     * Nunca finge ser IA generativa e nunca expõe limites de tokens ao usuário.
     */
    fun buildOfflineGuidance(
        question: String,
        vehicle: VehicleEntity?,
        profile: DriverProfileEntity?,
        aggregate: TelemetryAggregate?,
        activeDtcs: List<DiagnosticRecordEntity>,
        isOffline: Boolean = true,
        liveSnapshot: ObdLiveSnapshot? = null
    ): String {
        val simple = profile?.explanationStyle == ExplanationStyle.SIMPLE.name ||
            profile?.knowledgeLevel == KnowledgeLevel.BEGINNER.name

        val qLower = question.lowercase()
        val sb = StringBuilder()
        if (isOffline) {
            sb.appendLine("[Modo Offline — Orientação por Regras Locais]")
            sb.appendLine("Sem conexão com a internet no momento; a resposta abaixo usa apenas seus dados locais e regras determinísticas.")
        } else {
            sb.appendLine("[Análise Direta dos Sensores CoIA]")
            sb.appendLine("Resposta baseada diretamente nas leituras locais do veículo e regras técnicas integradas.")
        }
        sb.appendLine()

        if (vehicle != null) {
            sb.appendLine("• Veículo: ${vehicle.brand} ${vehicle.model} ${vehicle.year} (${vehicle.odometerKm} km).")
        }
        if (liveSnapshot != null) {
            val simTag = if (liveSnapshot.isSimulated) " [Simulado]" else ""
            sb.appendLine(
                "• Leituras atuais$simTag: RPM ${liveSnapshot.rpm ?: "--"}, Vel ${liveSnapshot.speedKmh ?: "--"} km/h, " +
                    "arrefecimento ${liveSnapshot.coolantTempC ?: "--"} °C, carga ${liveSnapshot.engineLoadPct ?: "--"}%, " +
                    "bateria ${liveSnapshot.batteryVoltage?.let { "%.1f V".format(it) } ?: "--"}."
            )
        } else if (aggregate != null) {
            val simTag = if (aggregate.isSimulated) " [Simulado]" else ""
            sb.appendLine("• Resumo local$simTag: RPM médio ${aggregate.avgRpm ?: "--"}, arrefecimento ${aggregate.avgCoolantC ?: "--"} °C (${aggregate.coolantTrendPt}), bateria ${aggregate.avgBatteryV?.let { "%.1f V".format(it) } ?: "--"}.")
        } else {
            sb.appendLine("• Sem leituras recentes de OBD2 disponíveis.")
        }

        sb.appendLine()
        when {
            "temperatura" in qLower || "quente" in qLower || "ferv" in qLower -> {
                val currentOrMaxTemp = liveSnapshot?.coolantTempC ?: aggregate?.maxCoolantC
                if (currentOrMaxTemp != null && currentOrMaxTemp >= 103) {
                    sb.appendLine("Recomendação de segurança: a temperatura registrada foi de $currentOrMaxTemp °C. Se estiver acima de 105–110 °C ou subindo continuamente, pare em local seguro e desligue o motor.")
                } else {
                    sb.appendLine("Orientação: a faixa comum de trabalho costuma ficar entre 85 °C e 98 °C. Se houver aumento rápido ou alerta no painel, interrompa o trajeto e verifique com o motor frio.")
                }
            }
            "luz" in qLower || "erro" in qLower || "falha" in qLower || "dtc" in qLower || activeDtcs.isNotEmpty() -> {
                if (activeDtcs.isNotEmpty()) {
                    val dtc = activeDtcs.first()
                    sb.appendLine("Código ativo registrado: ${dtc.dtcCode} (${dtc.title}).")
                    sb.appendLine(if (simple) dtc.recommendedSteps else "${dtc.description} ${dtc.recommendedSteps}")
                } else {
                    sb.appendLine("Nenhum código DTC ativo foi lido ainda. Conecte o adaptador OBD2 (ou o Simulador) e use 'Ler códigos DTC' na aba Diagnóstico.")
                }
            }
            "bateria" in qLower || "partida" in qLower -> {
                val volt = liveSnapshot?.batteryVoltage ?: aggregate?.minBatteryV
                sb.appendLine("Tensão observada: ${volt?.let { "%.1f V".format(it) } ?: "não medida"}. Valores abaixo de 12,1 V com o motor ligado sugerem testar bateria e alternador.")
            }
            else -> {
                if (isOffline) {
                    sb.appendLine("Posso aprofundar a conversa assim que houver conexão com a internet. Enquanto isso, todas as leituras OBD2, alertas de temperatura e códigos DTC locais continuam funcionando normalmente.")
                } else {
                    sb.appendLine("Monitoramento local ativo. Se quiser uma análise detalhada de um sintoma específico, manutenção ou ruído, descreva o comportamento observado.")
                }
            }
        }
        return sb.toString().trim()
    }
}
