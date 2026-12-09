package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiContextBuilder
import com.example.data.local.CoiaDatabase
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.local.DriverProfileEntity
import com.example.data.local.ExplanationStyle
import com.example.data.local.KnowledgeLevel
import com.example.data.local.TelemetryReadingEntity
import com.example.data.local.TripEntity
import com.example.data.local.VehicleEntity
import com.example.data.repository.CoiaRepository
import com.example.domain.LocalDiagnosticsEngine
import com.example.obd2.Obd2Manager
import com.example.obd2.ObdConnectionState
import com.example.obd2.SimulatorScenario
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: CoiaDatabase
    private lateinit var repository: CoiaRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoiaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoiaRepository(db)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `app name matches CoIA`() {
        assertEquals("CoIA", context.getString(R.string.app_name))
    }

    @Test
    fun `room persistence saves and reads vehicle driver telemetry and diagnostics`() = runTest {
        val vehicleId = repository.saveVehicle(
            VehicleEntity(
                nickname = "HB20 Família",
                brand = "Hyundai",
                model = "HB20",
                year = 2021,
                engineSpec = "1.0 Kappa",
                fuelType = "Flex",
                odometerKm = 52000
            )
        )
        assertTrue(vehicleId > 0)

        repository.saveDriverProfile(
            DriverProfileEntity(
                name = "Ana",
                knowledgeLevel = KnowledgeLevel.BEGINNER.name,
                explanationStyle = ExplanationStyle.SIMPLE.name,
                onboardingCompleted = true
            )
        )

        repository.saveTelemetryReading(
            TelemetryReadingEntity(
                vehicleId = vehicleId,
                rpm = 2100,
                speedKmh = 48,
                coolantTempC = 90,
                engineLoadPct = 35,
                throttlePosPct = 22,
                intakePressureKpa = 45,
                batteryVoltage = 14.0f,
                shortTermFuelTrimPct = 1.5f,
                isSimulated = true,
                sourceProtocol = "SIMULADO"
            )
        )

        repository.saveDiagnostic(
            DiagnosticRecordEntity(
                vehicleId = vehicleId,
                dtcCode = "P0301",
                title = "Falha Cilindro 1",
                description = "Descrição teste",
                possibleCauses = "Vela ou bobina",
                recommendedSteps = "Inspecionar",
                limitationsNote = "Limitação",
                isSimulated = true
            )
        )

        val vehicles = repository.observeVehicles().first()
        val profile = repository.getDriverProfile()
        val readings = repository.getRecentReadings(vehicleId, 10)
        val dtcs = repository.getActiveDiagnostics(vehicleId)

        assertEquals(1, vehicles.size)
        assertEquals("Ana", profile?.name)
        assertEquals(1, readings.size)
        assertEquals("P0301", dtcs.first().dtcCode)
    }

    @Test
    fun `obd2 manager handles simulator connection dtcs and bluetooth permission error gracefully`() = runTest {
        val manager = Obd2Manager(context)
        // Sem permissão Bluetooth em teste JVM, refreshAvailableDevices deve emitir erro recuperável sem travar
        manager.refreshAvailableDevices()
        assertTrue(manager.connectionState.value is ObdConnectionState.Error)

        // Conexão com Simulador + leitura DTC P0301 + desconexão
        manager.connectSimulator(SimulatorScenario.MISFIRE_DTC)
        val conn = manager.connectionState.value
        assertTrue(conn is ObdConnectionState.Connected && conn.isSimulated)

        val dtcResult = manager.readActiveDtcs()
        assertTrue(dtcResult.isSuccess)
        assertEquals(listOf("P0301"), dtcResult.getOrNull())

        manager.disconnect()
        assertTrue(manager.connectionState.value is ObdConnectionState.Disconnected)
    }

    @Test
    fun `personalization updates learned driving habits and ai context respects privacy`() = runTest {
        val initialProfile = DriverProfileEntity(
            name = "Carlos",
            knowledgeLevel = KnowledgeLevel.ENTHUSIAST.name,
            explanationStyle = ExplanationStyle.TECHNICAL.name,
            onboardingCompleted = true
        )
        val trips = listOf(
            TripEntity(
                vehicleId = 1L,
                startTime = 1000L,
                endTime = 1_801_000L,
                distanceKm = 18.5f,
                durationMinutes = 30,
                avgSpeedKmh = 37,
                maxRpm = 3100,
                avgRpm = 2050,
                avgCoolantC = 90,
                estimatedFuelLiters = 1.6f,
                estimatedConsumptionKmL = 11.5f,
                isSimulated = false,
                summaryNote = "Teste"
            )
        )

        val learned = LocalDiagnosticsEngine.updateDriverLearning(initialProfile, trips)
        assertEquals(30, learned.learnedAvgTripMinutes)
        assertTrue(learned.learnedTypicalRpmBand.contains("moderada", ignoreCase = true))

        val vehicle = VehicleEntity(
            id = 1L,
            nickname = "Civic",
            brand = "Honda",
            model = "Civic",
            year = 2019,
            engineSpec = "2.0",
            fuelType = "Flex",
            odometerKm = 71000
        )

        val contextPrivate = AiContextBuilder.buildCompactVehicleAndDriverSnapshot(
            vehicle = vehicle,
            profile = learned,
            liveSnapshot = null,
            aggregate = null,
            activeDtcs = emptyList(),
            recentMaintenances = emptyList(),
            memories = emptyList(),
            includeTelemetry = false,
            includeFullProfileHeader = true
        )
        assertTrue(contextPrivate.contains("privacidade"))
        assertTrue(contextPrivate.contains("Honda Civic"))
        assertFalse(contextPrivate.contains("TELEMETRIA ATUAL"))
        assertNotNull(repository.cloudSyncPort)
    }

    @Test
    fun `preferences repository tracks input output thought tokens and minute burst safely`() = runTest {
        val prefsRepo = com.example.data.prefs.UserPreferencesRepository(context)
        val baseNow = 2_000_000L
        prefsRepo.recordAiUsage(inputTokens = 120, outputTokens = 85, thoughtTokens = 15, nowMs = baseNow)
        prefsRepo.recordAiUsage(inputTokens = 90, outputTokens = 60, thoughtTokens = 10, nowMs = baseNow + 5_000L)

        val current = prefsRepo.preferencesFlow.first()
        assertEquals(2, current.dailyAiCallsUsed)
        assertEquals(210, current.dailyInputTokens)
        assertEquals(145, current.dailyOutputTokens)
        assertEquals(25, current.dailyThoughtTokens)
        assertEquals(380, current.dailyTotalTokens)
        assertEquals(2, current.minuteWindowCount)
        assertEquals(baseNow + 5_000L, current.lastAiRequestMs)
    }
}
