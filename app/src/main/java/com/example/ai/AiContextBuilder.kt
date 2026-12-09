package com.example.ai

import com.example.data.local.CompactMemoryEntity
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.local.DriverProfileEntity
import com.example.data.local.ExplanationStyle
import com.example.data.local.KnowledgeLevel
import com.example.data.local.MaintenanceEntity
import com.example.data.local.VehicleEntity
import com.example.domain.TelemetryAggregate
import com.example.obd2.ObdLiveSnapshot

/**
 * Construtor de contexto compacto seletivo para economia de tokens.
 * Nunca envia séries brutas de telemetria à IA; envia apenas o subconjunto relevante para cada pergunta.
 */
object AiContextBuilder {

    fun buildSystemInstruction(groundedMode: Boolean = false): String = buildString {
        appendLine("Você é o CoIA, copiloto automotivo inteligente em português brasileiro.")
        appendLine("Conduza a conversa de forma natural, acolhedora e objetiva, como um especialista acessível.")
        appendLine()
        appendLine("REGRAS OBRIGATÓRIAS:")
        appendLine("1. Diferencie claramente fatos observados (sensores/DTCs/histórico no contexto), hipóteses possíveis e recomendações práticas.")
        appendLine("2. Nunca invente leituras de sensores, especificações técnicas ou conclusões definitivas.")
        appendLine("3. Se os dados estiverem ausentes ou marcados como [SIMULADO], mencione isso com transparência.")
        appendLine("4. Em riscos críticos (superaquecimento, luz de injeção piscando, falha elétrica severa), priorize parar em local seguro e buscar um mecânico.")
        appendLine("5. Adapte o vocabulário ao perfil do motorista. Nunca mencione limites de tokens ou cotas internas na conversa.")
        if (groundedMode) {
            appendLine("6. Ao consultar fontes externas para especificações, recalls ou códigos incomuns, cite apenas fatos verificados e reconheça incertezas se a versão exata do motor/ano divergir.")
        }
    }.trim()

    fun buildCompactVehicleAndDriverSnapshot(
        vehicle: VehicleEntity?,
        profile: DriverProfileEntity?,
        liveSnapshot: ObdLiveSnapshot?,
        aggregate: TelemetryAggregate?,
        activeDtcs: List<DiagnosticRecordEntity>,
        recentMaintenances: List<MaintenanceEntity>,
        memories: List<CompactMemoryEntity>,
        includeTelemetry: Boolean,
        includeFullProfileHeader: Boolean,
        userQuestion: String = ""
    ): String {
        val sb = StringBuilder()
        val qLower = userQuestion.lowercase()

        if (includeFullProfileHeader) {
            if (profile != null) {
                val style = runCatching { ExplanationStyle.valueOf(profile.explanationStyle).labelPt }.getOrElse { profile.explanationStyle }
                val level = runCatching { KnowledgeLevel.valueOf(profile.knowledgeLevel).labelPt }.getOrElse { profile.knowledgeLevel }
                sb.appendLine("MOTORISTA: ${profile.name} | Nível: $level | Estilo: $style | Hábito: ${profile.learnedTypicalRpmBand}, trajeto médio ${profile.learnedAvgTripMinutes} min.")
            }
            if (vehicle != null) {
                sb.append("VEÍCULO: ${vehicle.brand} ${vehicle.model} ${vehicle.year} (${vehicle.engineSpec}, ${vehicle.fuelType}), ${vehicle.odometerKm} km.")
                if (vehicle.modificationsNotes.isNotBlank()) {
                    sb.append(" Mods/Obs: ${vehicle.modificationsNotes.take(100)}.")
                }
                sb.appendLine()
                sb.appendLine("BASELINE: Temp ~${vehicle.baselineCoolantC.toInt()}°C, Lenta ~${vehicle.baselineIdleRpm} rpm, Bat ~${"%.1f".format(vehicle.baselineBatteryV)}V.")
            } else {
                sb.appendLine("VEÍCULO: não cadastrado.")
            }
        } else if (vehicle != null) {
            // Em turnos seguintes, envia apenas identificador mínimo se precisar
            sb.appendLine("VEÍCULO ATIVO: ${vehicle.brand} ${vehicle.model} ${vehicle.year} (${vehicle.odometerKm} km).")
        }

        val asksAboutTelemetryOrProblem = qLower.isBlank() || listOf(
            "motor", "carro", "agora", "consumo", "rpm", "temp", "quente", "bateria",
            "falha", "luz", "erro", "dtc", "viagem", "problema", "barulho", "vibra"
        ).any { it in qLower }

        if (includeTelemetry && asksAboutTelemetryOrProblem) {
            when {
                liveSnapshot != null -> {
                    val simTag = if (liveSnapshot.isSimulated) "[SIMULADO]" else "[OBD2 REAL]"
                    sb.appendLine(
                        "TELEMETRIA $simTag: RPM=${liveSnapshot.rpm ?: "N/D"}, Vel=${liveSnapshot.speedKmh ?: "N/D"}km/h, Temp=${liveSnapshot.coolantTempC ?: "N/D"}°C, Carga=${liveSnapshot.engineLoadPct ?: "N/D"}%, Bat=${liveSnapshot.batteryVoltage?.let { "%.1fV".format(it) } ?: "N/D"}."
                    )
                }
                aggregate != null -> {
                    val simTag = if (aggregate.isSimulated) "[SIMULADO]" else "[OBD2 REAL]"
                    sb.appendLine(
                        "RESUMO RECENTE $simTag (${aggregate.sampleCount} amostras): RPM méd ${aggregate.avgRpm ?: "N/D"} (máx ${aggregate.maxRpm ?: "N/D"}), Temp ${aggregate.avgCoolantC ?: "N/D"}°C (${aggregate.coolantTrendPt}), Bat mín ${aggregate.minBatteryV?.let { "%.1fV".format(it) } ?: "N/D"}."
                    )
                }
                else -> {
                    sb.appendLine("TELEMETRIA: sem leitura OBD2 ativa no momento.")
                }
            }
        } else if (!includeTelemetry) {
            sb.appendLine("TELEMETRIA: compartilhamento desativado pelo motorista (privacidade).")
        }

        if (activeDtcs.isNotEmpty()) {
            val dtcsCompact = activeDtcs.take(4).joinToString("; ") { "${it.dtcCode} (${it.title})" }
            sb.appendLine("DTCs ATIVOS: $dtcsCompact.")
        }

        val asksMaintenance = includeFullProfileHeader || "manuten" in qLower || "óleo" in qLower || "oleo" in qLower || "revis" in qLower
        if (asksMaintenance && recentMaintenances.isNotEmpty()) {
            val maintCompact = recentMaintenances.take(2).joinToString("; ") { "${it.serviceType} (${it.odometerKm} km)" }
            sb.appendLine("MANUTENÇÕES: $maintCompact.")
        }

        if (includeFullProfileHeader && memories.isNotEmpty()) {
            val memCompact = memories.take(2).joinToString(" | ") { it.summaryText.take(100) }
            sb.appendLine("MEMÓRIA COMPACTA: $memCompact")
        }

        return sb.toString().trim()
    }
}
