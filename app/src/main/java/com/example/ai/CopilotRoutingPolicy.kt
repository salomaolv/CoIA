package com.example.ai

import com.example.data.local.CopilotMessageEntity
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.prefs.UserPreferences
import com.example.obd2.DtcKnowledgeBase
import kotlin.math.ceil

enum class CopilotExecutionTier {
    LOCAL_DETERMINISTIC,
    FLASH_LITE_CHAT,
    GROUNDED_RESEARCH
}

sealed interface ThrottleDecision {
    data object Allowed : ThrottleDecision
    data class CooldownWait(val waitMs: Long) : ThrottleDecision
    data class SoftFallbackToLocal(val internalReason: String) : ThrottleDecision
}

data class GroundingSource(
    val title: String,
    val uri: String
)

data class AiTokenUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val thoughtTokens: Int = 0,
    val totalTokens: Int = 0
)

/**
 * Política de roteamento híbrido e governança de custos para o Copiloto CoIA.
 * Decide localmente quando usar regras sem custo, modelo econômico (Flash-Lite)
 * ou pesquisa fundamentada (Grounding) somente quando necessário.
 */
object CopilotRoutingPolicy {

    private val RESEARCH_KEYWORDS = listOf(
        "recall", "campanha", "especificação", "especificacoes", "manual",
        "capacidade", "viscosidade", "óleo recomendado", "oleo recomendado",
        "torque", "calibragem", "fusível", "fusivel", "boletim técnico",
        "boletim tecnico", "tabela fipe", "ficha técnica", "ficha tecnica",
        "código específico", "codigo especifico", "montadora"
    )

    private val PURE_STATUS_LOCAL_PHRASES = listOf(
        "quais são as leituras atuais",
        "leituras atuais",
        "status atual do obd",
        "resumo dos sensores agora",
        "temperatura agora",
        "tensão da bateria agora"
    )

    private val DTC_PATTERN = Regex("\\b[PCBU][0-9A-F]{4}\\b", RegexOption.IGNORE_CASE)

    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        return ceil(text.length / 4.0).toInt()
    }

    fun evaluateThrottleAndBudget(
        prefs: UserPreferences,
        nowMs: Long = System.currentTimeMillis()
    ): ThrottleDecision {
        val tier = prefs.planTier

        if (prefs.dailyAiCallsUsed >= tier.dailyCopilotLimit ||
            prefs.dailyTotalTokens >= tier.dailyTokenBudget
        ) {
            return ThrottleDecision.SoftFallbackToLocal("daily_tier_budget_reached")
        }

        val elapsedSinceLast = nowMs - prefs.lastAiRequestMs
        if (prefs.lastAiRequestMs > 0L && elapsedSinceLast in 0 until tier.minCooldownMs) {
            return ThrottleDecision.CooldownWait(tier.minCooldownMs - elapsedSinceLast)
        }

        val inCurrentMinute = (nowMs - prefs.minuteWindowStartMs) < 60_000L
        if (inCurrentMinute && prefs.minuteWindowCount >= tier.maxRequestsPerMinute) {
            return ThrottleDecision.SoftFallbackToLocal("per_minute_rate_limit")
        }

        return ThrottleDecision.Allowed
    }

    fun selectExecutionTier(
        question: String,
        activeDtcs: List<DiagnosticRecordEntity>,
        isOnline: Boolean,
        prefs: UserPreferences,
        hasLiveSnapshot: Boolean
    ): CopilotExecutionTier {
        if (!isOnline) {
            return CopilotExecutionTier.LOCAL_DETERMINISTIC
        }

        val normalized = question.trim().lowercase()

        // Perguntas puramente factuais de leitura instantânea podem ser respondidas 100% localmente sem gasto de tokens
        if (hasLiveSnapshot && PURE_STATUS_LOCAL_PHRASES.any { it in normalized }) {
            return CopilotExecutionTier.LOCAL_DETERMINISTIC
        }

        if (prefs.planTier.allowWebGrounding && needsTechnicalResearch(normalized, activeDtcs)) {
            return CopilotExecutionTier.GROUNDED_RESEARCH
        }

        return CopilotExecutionTier.FLASH_LITE_CHAT
    }

    fun needsTechnicalResearch(
        normalizedQuestion: String,
        activeDtcs: List<DiagnosticRecordEntity>
    ): Boolean {
        if (RESEARCH_KEYWORDS.any { it in normalizedQuestion }) {
            return true
        }

        // Se o usuário perguntar sobre um DTC específico que não está na base local conhecida
        val mentionedCodes = DTC_PATTERN.findAll(normalizedQuestion).map { it.value.uppercase() }.toList()
        if (mentionedCodes.any { code ->
                val lookup = DtcKnowledgeBase.lookup(code)
                lookup.title.startsWith("Código registrado em")
            }
        ) {
            return true
        }

        // Se houver DTC ativo desconhecido na base local e o usuário perguntar sobre falhas/códigos
        if (("código" in normalizedQuestion || "codigo" in normalizedQuestion || "dtc" in normalizedQuestion || "falha" in normalizedQuestion) &&
            activeDtcs.any { dtc -> DtcKnowledgeBase.lookup(dtc.dtcCode).title.startsWith("Código registrado em") }
        ) {
            return true
        }

        return false
    }

    /**
     * Garante que o histórico enviado ao modelo respeite limite de turnos e orçamento de caracteres
     * para evitar estouro de contexto e custo crescente em conversas longas.
     */
    fun trimHistoryToBudget(
        messages: List<CopilotMessageEntity>,
        maxTurns: Int,
        maxTotalChars: Int = 2_400
    ): List<CopilotMessageEntity> {
        val eligible = messages.filter { !it.isOfflineFallback && it.content.isNotBlank() }
            .takeLast(maxTurns)

        val selectedReversed = mutableListOf<CopilotMessageEntity>()
        var accumulatedChars = 0

        for (msg in eligible.asReversed()) {
            val clipped = msg.content.take(550)
            if (accumulatedChars + clipped.length > maxTotalChars && selectedReversed.isNotEmpty()) {
                break
            }
            selectedReversed.add(msg.copy(content = clipped))
            accumulatedChars += clipped.length
        }

        return selectedReversed.asReversed()
    }
}
