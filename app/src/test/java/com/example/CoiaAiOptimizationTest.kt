package com.example

import com.example.ai.AiContextBuilder
import com.example.ai.CopilotExecutionTier
import com.example.ai.CopilotRoutingPolicy
import com.example.ai.ThrottleDecision
import com.example.data.local.CompactMemoryEntity
import com.example.data.local.CopilotMessageEntity
import com.example.data.local.DriverProfileEntity
import com.example.data.local.MaintenanceEntity
import com.example.data.local.VehicleEntity
import com.example.data.prefs.PlanTier
import com.example.data.prefs.UserPreferences
import com.example.domain.LocalDiagnosticsEngine
import com.example.obd2.ObdLiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoiaAiOptimizationTest {

    private val sampleVehicle = VehicleEntity(
        id = 1L,
        nickname = "Polo",
        brand = "Volkswagen",
        model = "Polo",
        year = 2023,
        engineSpec = "1.0 TSI",
        fuelType = "Flex",
        odometerKm = 24000
    )

    private val sampleProfile = DriverProfileEntity(
        name = "Marina",
        learnedTypicalRpmBand = "Faixa moderada (1.800–2.600 rpm)",
        learnedAvgTripMinutes = 25
    )

    @Test
    fun `routing selects local deterministic when offline or pure live status query`() {
        val prefs = UserPreferences()
        val offlineTier = CopilotRoutingPolicy.selectExecutionTier(
            question = "O que significa P0301?",
            activeDtcs = emptyList(),
            isOnline = false,
            prefs = prefs,
            hasLiveSnapshot = true
        )
        assertEquals(CopilotExecutionTier.LOCAL_DETERMINISTIC, offlineTier)

        val liveStatusTier = CopilotRoutingPolicy.selectExecutionTier(
            question = "Quais são as leituras atuais?",
            activeDtcs = emptyList(),
            isOnline = true,
            prefs = prefs,
            hasLiveSnapshot = true
        )
        assertEquals(CopilotExecutionTier.LOCAL_DETERMINISTIC, liveStatusTier)
    }

    @Test
    fun `routing uses flash-lite for normal conversation and grounded research only when needed`() {
        val prefs = UserPreferences()

        val casualTier = CopilotRoutingPolicy.selectExecutionTier(
            question = "Como melhorar meu consumo na cidade?",
            activeDtcs = emptyList(),
            isOnline = true,
            prefs = prefs,
            hasLiveSnapshot = true
        )
        assertEquals(CopilotExecutionTier.FLASH_LITE_CHAT, casualTier)

        val specTier = CopilotRoutingPolicy.selectExecutionTier(
            question = "Qual a especificação de óleo recomendada no manual?",
            activeDtcs = emptyList(),
            isOnline = true,
            prefs = prefs,
            hasLiveSnapshot = false
        )
        assertEquals(CopilotExecutionTier.GROUNDED_RESEARCH, specTier)

        val unknownDtcTier = CopilotRoutingPolicy.selectExecutionTier(
            question = "Apareceu o código P1234 no scanner, o que é?",
            activeDtcs = emptyList(),
            isOnline = true,
            prefs = prefs,
            hasLiveSnapshot = false
        )
        assertEquals(CopilotExecutionTier.GROUNDED_RESEARCH, unknownDtcTier)

        val knownDtcTier = CopilotRoutingPolicy.selectExecutionTier(
            question = "Explique o código P0301 e o que devo fazer",
            activeDtcs = emptyList(),
            isOnline = true,
            prefs = prefs,
            hasLiveSnapshot = false
        )
        assertEquals(CopilotExecutionTier.FLASH_LITE_CHAT, knownDtcTier)
    }

    @Test
    fun `throttle enforces cooldown wait, minute burst limit, and daily token budget invisibly`() {
        val now = 1_000_000L

        val allowed = CopilotRoutingPolicy.evaluateThrottleAndBudget(
            UserPreferences(planTier = PlanTier.FREE, lastAiRequestMs = now - 5_000L),
            nowMs = now
        )
        assertEquals(ThrottleDecision.Allowed, allowed)

        val cooldown = CopilotRoutingPolicy.evaluateThrottleAndBudget(
            UserPreferences(planTier = PlanTier.FREE, lastAiRequestMs = now - 500L),
            nowMs = now
        )
        assertTrue(cooldown is ThrottleDecision.CooldownWait)
        assertEquals(1_000L, (cooldown as ThrottleDecision.CooldownWait).waitMs)

        val burstLimited = CopilotRoutingPolicy.evaluateThrottleAndBudget(
            UserPreferences(
                planTier = PlanTier.FREE,
                lastAiRequestMs = now - 5_000L,
                minuteWindowStartMs = now - 10_000L,
                minuteWindowCount = PlanTier.FREE.maxRequestsPerMinute
            ),
            nowMs = now
        )
        assertTrue(burstLimited is ThrottleDecision.SoftFallbackToLocal)

        val tokenBudgetReached = CopilotRoutingPolicy.evaluateThrottleAndBudget(
            UserPreferences(
                planTier = PlanTier.FREE,
                dailyInputTokens = 20_000,
                dailyOutputTokens = 16_000
            ),
            nowMs = now
        )
        assertTrue(tokenBudgetReached is ThrottleDecision.SoftFallbackToLocal)
    }

    @Test
    fun `history trimmer drops offline fallbacks and clips oldest turns within budget`() {
        val messages = listOf(
            CopilotMessageEntity(id = 1, vehicleId = 1, role = "user", content = "A".repeat(500)),
            CopilotMessageEntity(id = 2, vehicleId = 1, role = "model", content = "Offline text", isOfflineFallback = true),
            CopilotMessageEntity(id = 3, vehicleId = 1, role = "model", content = "B".repeat(500)),
            CopilotMessageEntity(id = 4, vehicleId = 1, role = "user", content = "C".repeat(500)),
            CopilotMessageEntity(id = 5, vehicleId = 1, role = "model", content = "D".repeat(500))
        )

        val trimmed = CopilotRoutingPolicy.trimHistoryToBudget(
            messages = messages,
            maxTurns = 6,
            maxTotalChars = 1_100
        )

        assertFalse(trimmed.any { it.isOfflineFallback })
        assertEquals(listOf(4L, 5L), trimmed.map { it.id })
    }

    @Test
    fun `selective context omits unrelated telemetry and maintenance on follow-up turns`() {
        val live = ObdLiveSnapshot(rpm = 1850, speedKmh = 52, coolantTempC = 89, batteryVoltage = 14.1f)
        val maint = listOf(MaintenanceEntity(vehicleId = 1L, serviceType = "Troca de óleo", description = "Sintético 5W40", odometerKm = 20000))
        val mem = listOf(CompactMemoryEntity(vehicleId = 1L, memoryKey = "summary", summaryText = "Usa gasolina"))

        val followUpCasual = AiContextBuilder.buildCompactVehicleAndDriverSnapshot(
            vehicle = sampleVehicle,
            profile = sampleProfile,
            liveSnapshot = live,
            aggregate = null,
            activeDtcs = emptyList(),
            recentMaintenances = maint,
            memories = mem,
            includeTelemetry = true,
            includeFullProfileHeader = false,
            userQuestion = "Qual óleo devo usar na próxima revisão?"
        )

        assertTrue(followUpCasual.contains("VEÍCULO ATIVO: Volkswagen Polo"))
        assertFalse(followUpCasual.contains("MOTORISTA:"))
        assertFalse(followUpCasual.contains("TELEMETRIA"))
        assertTrue(followUpCasual.contains("MANUTENÇÕES:"))
        assertFalse(followUpCasual.contains("MEMÓRIA COMPACTA:"))
    }

    @Test
    fun `online local guidance uses live readings and never exposes token limits`() {
        val live = ObdLiveSnapshot(rpm = 2100, speedKmh = 64, coolantTempC = 92, batteryVoltage = 14.2f, isSimulated = false)
        val text = LocalDiagnosticsEngine.buildOfflineGuidance(
            question = "Quais são as leituras atuais?",
            vehicle = sampleVehicle,
            profile = sampleProfile,
            aggregate = null,
            activeDtcs = emptyList(),
            isOffline = false,
            liveSnapshot = live
        )

        assertTrue(text.contains("Análise Direta dos Sensores CoIA"))
        assertTrue(text.contains("RPM 2100"))
        assertFalse(text.contains("Modo Offline"))
        assertFalse(text.contains("token", ignoreCase = true))
        assertFalse(text.contains("limite diário", ignoreCase = true))
    }
}
