package com.example

import com.example.data.local.DriverProfileEntity
import com.example.data.local.ExplanationStyle
import com.example.data.local.KnowledgeLevel
import com.example.data.local.SeverityLevel
import com.example.data.local.TelemetryReadingEntity
import com.example.data.local.VehicleEntity
import com.example.domain.LocalDiagnosticsEngine
import com.example.domain.MonitoringBadgeLevel
import com.example.obd2.DtcKnowledgeBase
import com.example.obd2.Elm327Parser
import com.example.obd2.ObdLiveSnapshot
import com.example.obd2.ObdPid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoiaObdAndDomainTest {

    @Test
    fun `read-only guard blocks mode 04 clear dtc and actuation commands`() {
        assertTrue(Elm327Parser.isSafeReadOnlyCommand("ATZ"))
        assertTrue(Elm327Parser.isSafeReadOnlyCommand("010C"))
        assertTrue(Elm327Parser.isSafeReadOnlyCommand("03"))
        assertFalse(Elm327Parser.isSafeReadOnlyCommand("04"))
        assertFalse(Elm327Parser.isSafeReadOnlyCommand("2F1234"))
        assertFalse(Elm327Parser.isSafeReadOnlyCommand("ATPP"))
    }

    @Test
    fun `parser decodes valid pids and rejects invalid or missing data safely`() {
        assertEquals(1726, Elm327Parser.parseRpm("41 0C 1A F8"))
        assertEquals(60, Elm327Parser.parseSpeedKmh("41 0D 3C"))
        assertEquals(83, Elm327Parser.parseCoolantTempC("41 05 7B"))
        assertEquals(13.9f, Elm327Parser.parseBatteryVoltage("13.9V"))

        // Leituras inválidas / adaptador sem resposta
        assertNull(Elm327Parser.parseRpm("NO DATA"))
        assertNull(Elm327Parser.parseSpeedKmh("UNABLE TO CONNECT"))
        assertNull(Elm327Parser.parseCoolantTempC("?"))
        assertNull(Elm327Parser.parseRpm("41 0C")) // frame truncado
    }

    @Test
    fun `supported pids bitmask detects available and absent vehicle sensors`() {
        // Bitmask BE 1F A8 13 -> inclui 0104, 0105, 0106, 010B, 010C, 010D, 0111
        val supported = Elm327Parser.parseSupportedPids01To20("41 00 BE 1F A8 13")
        assertTrue(ObdPid.RPM in supported)
        assertTrue(ObdPid.SPEED in supported)
        assertTrue(ObdPid.COOLANT_TEMP in supported)
        assertTrue(ObdPid.THROTTLE_POS in supported)

        // Quando só RPM (010C) e Coolant (0105) estão no bitmask: 08 10 00 00
        val minimal = Elm327Parser.parseSupportedPids01To20("41 00 08 10 00 00")
        assertTrue(ObdPid.COOLANT_TEMP in minimal)
        assertTrue(ObdPid.RPM in minimal)
        assertFalse(ObdPid.SPEED in minimal)
    }

    @Test
    fun `dtc parser decodes multiple codes and knowledge base returns safe guidance`() {
        val codes = Elm327Parser.parseDtcCodes("43 03 01 01 71 00 00")
        assertEquals(listOf("P0301", "P0171"), codes)

        val dtcInfo = DtcKnowledgeBase.lookup("P0301")
        assertEquals(SeverityLevel.ATTENTION, dtcInfo.severity)
        assertTrue(dtcInfo.limitationsNote.isNotBlank())
    }

    @Test
    fun `offline diagnostics engine triggers critical overheating alert and honest offline text`() {
        val vehicle = VehicleEntity(
            id = 1L,
            nickname = "Teste",
            brand = "Fiat",
            model = "Argo",
            year = 2022,
            engineSpec = "1.0",
            fuelType = "Flex",
            odometerKm = 30000
        )
        val hotSnapshot = ObdLiveSnapshot(
            rpm = 2400,
            speedKmh = 40,
            coolantTempC = 112,
            batteryVoltage = 13.7f,
            isSimulated = true,
            protocolName = "SIMULADO"
        )

        val alert = LocalDiagnosticsEngine.detectLocalAlerts(hotSnapshot, vehicle, emptyList())
        assertNotNull(alert)
        assertEquals(SeverityLevel.CRITICAL.name, alert?.severity)

        val summary = LocalDiagnosticsEngine.evaluateMonitoringSummary(
            snapshot = hotSnapshot,
            activeDtcs = emptyList(),
            alerts = listOfNotNull(alert),
            vehicle = vehicle,
            isAdvancedMode = false
        )
        assertEquals(MonitoringBadgeLevel.CRITICAL, summary.level)

        val agg = LocalDiagnosticsEngine.aggregateReadings(
            listOf(
                TelemetryReadingEntity(
                    vehicleId = 1L,
                    rpm = 2000,
                    speedKmh = 40,
                    coolantTempC = 112,
                    engineLoadPct = 50,
                    throttlePosPct = 25,
                    intakePressureKpa = 55,
                    batteryVoltage = 13.7f,
                    shortTermFuelTrimPct = 1f,
                    isSimulated = true,
                    sourceProtocol = "SIM"
                )
            )
        )
        val offlineMsg = LocalDiagnosticsEngine.buildOfflineGuidance(
            question = "A temperatura está muito quente?",
            vehicle = vehicle,
            profile = DriverProfileEntity(
                knowledgeLevel = KnowledgeLevel.BEGINNER.name,
                explanationStyle = ExplanationStyle.SIMPLE.name
            ),
            aggregate = agg,
            activeDtcs = emptyList()
        )
        assertTrue(offlineMsg.contains("Modo Offline"))
        assertTrue(offlineMsg.contains("112"))
    }
}
