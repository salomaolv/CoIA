package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class KnowledgeLevel(val labelPt: String) {
    BEGINNER("Iniciante — quero explicações simples"),
    INTERMEDIATE("Intermediário — conheço o básico"),
    ENTHUSIAST("Entusiasta — gosto de detalhes técnicos")
}

enum class UsagePurpose(val labelPt: String) {
    DAILY_COMMUTE("Uso diário urbano"),
    FAMILY("Viagens e rotina em família"),
    WORK_DELIVERY("Trabalho ou deslocamento frequente"),
    ROAD_TRIPS("Estrada e viagens longas"),
    LEISURE("Passeio e fins de semana")
}

enum class DrivingFrequency(val labelPt: String) {
    OCCASIONAL("Poucas vezes por semana"),
    WEEKLY("3 a 5 dias por semana"),
    DAILY("Todos os dias"),
    INTENSIVE("Uso intenso (várias horas/dia)")
}

enum class ExplanationStyle(val labelPt: String) {
    SIMPLE("Simples e direto ao ponto"),
    BALANCED("Equilibrado (resumo + contexto)"),
    TECHNICAL("Técnico e detalhado")
}

enum class SeverityLevel(val labelPt: String) {
    INFO("Informativo"),
    PREVENTIVE("Preventivo"),
    ATTENTION("Atenção"),
    CRITICAL("Crítico")
}

enum class DiagnosticStatus(val labelPt: String) {
    ACTIVE("Ativo"),
    MONITORING("Em observação"),
    RESOLVED("Resolvido")
}

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val nickname: String,
    val brand: String,
    val model: String,
    val year: Int,
    val engineSpec: String,
    val fuelType: String,
    val odometerKm: Int,
    val vin: String = "",
    val modificationsNotes: String = "",
    val supportedPidsCsv: String = "",
    val protocolHint: String = "Automático (OBD-II)",
    val baselineCoolantC: Float = 90f,
    val baselineIdleRpm: Int = 780,
    val baselineBatteryV: Float = 13.8f,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "driver_profiles")
data class DriverProfileEntity(
    @PrimaryKey val id: Long = 1L,
    val name: String = "Motorista",
    val knowledgeLevel: String = KnowledgeLevel.BEGINNER.name,
    val usagePurpose: String = UsagePurpose.DAILY_COMMUTE.name,
    val drivingFrequency: String = DrivingFrequency.DAILY.name,
    val explanationStyle: String = ExplanationStyle.SIMPLE.name,
    val interestsCsv: String = "Manutenção preventiva,Economia de combustível",
    val learnedAvgTripMinutes: Int = 0,
    val learnedTypicalRpmBand: String = "Sem dados suficientes",
    val learnedDrivingProfileNote: String = "Aprendizado progressivo ativo localmente.",
    val learnedTripsCount: Int = 0,
    val onboardingCompleted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "telemetry_readings",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vehicleId"), Index("timestamp")]
)
data class TelemetryReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleId: Long,
    val tripId: Long? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val rpm: Int?,
    val speedKmh: Int?,
    val coolantTempC: Int?,
    val engineLoadPct: Int?,
    val throttlePosPct: Int?,
    val intakePressureKpa: Int?,
    val batteryVoltage: Float?,
    val shortTermFuelTrimPct: Float?,
    val isSimulated: Boolean,
    val sourceProtocol: String
)

@Entity(
    tableName = "trips",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vehicleId"), Index("startTime")]
)
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleId: Long,
    val startTime: Long,
    val endTime: Long,
    val distanceKm: Float,
    val durationMinutes: Int,
    val avgSpeedKmh: Int,
    val maxRpm: Int,
    val avgRpm: Int,
    val avgCoolantC: Int,
    val estimatedFuelLiters: Float,
    val estimatedConsumptionKmL: Float,
    val isSimulated: Boolean,
    val summaryNote: String
)

@Entity(
    tableName = "diagnostic_records",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vehicleId"), Index("detectedAt")]
)
data class DiagnosticRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleId: Long,
    val dtcCode: String,
    val title: String,
    val description: String,
    val possibleCauses: String,
    val severity: String = SeverityLevel.ATTENTION.name,
    val recommendedSteps: String,
    val limitationsNote: String,
    val status: String = DiagnosticStatus.ACTIVE.name,
    val isSimulated: Boolean,
    val detectedAt: Long = System.currentTimeMillis(),
    val resolvedAt: Long? = null
)

@Entity(
    tableName = "alerts",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vehicleId"), Index("createdAt")]
)
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleId: Long,
    val title: String,
    val message: String,
    val severity: String = SeverityLevel.PREVENTIVE.name,
    val category: String,
    val isAcknowledged: Boolean = false,
    val isSimulated: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "maintenances",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vehicleId"), Index("performedAt")]
)
data class MaintenanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleId: Long,
    val serviceType: String,
    val description: String,
    val odometerKm: Int,
    val costBrl: Double? = null,
    val performedAt: Long = System.currentTimeMillis(),
    val nextDueKm: Int? = null
)

@Entity(
    tableName = "copilot_messages",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vehicleId"), Index("timestamp")]
)
data class CopilotMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleId: Long,
    val role: String, // "user" or "model"
    val content: String,
    val contextTag: String = "",
    val isOfflineFallback: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "compact_memories",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vehicleId")]
)
data class CompactMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleId: Long,
    val memoryKey: String,
    val summaryText: String,
    val updatedAt: Long = System.currentTimeMillis()
)
