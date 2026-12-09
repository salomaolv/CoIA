package com.example.data.repository

import com.example.data.local.AlertEntity
import com.example.data.local.CoiaDatabase
import com.example.data.local.CompactMemoryEntity
import com.example.data.local.CopilotMessageEntity
import com.example.data.local.DiagnosticRecordEntity
import com.example.data.local.DiagnosticStatus
import com.example.data.local.DriverProfileEntity
import com.example.data.local.MaintenanceEntity
import com.example.data.local.TelemetryReadingEntity
import com.example.data.local.TripEntity
import com.example.data.local.VehicleEntity
import kotlinx.coroutines.flow.Flow

/**
 * Porta preparada para futura sincronização opcional em nuvem (ex.: Firebase Auth + Firestore),
 * mantendo o armazenamento local em Room como fonte primária e funcionamento sem conta obrigatória.
 */
interface CloudSyncPort {
    val isAvailableInCurrentBuild: Boolean
    suspend fun requestOptionalSync(vehicleId: Long): Result<String>
}

class LocalOnlyCloudSyncPlaceholder : CloudSyncPort {
    override val isAvailableInCurrentBuild: Boolean = false

    override suspend fun requestOptionalSync(vehicleId: Long): Result<String> {
        return Result.failure(
            IllegalStateException("Sincronização em nuvem é opcional e será habilitada em etapa futura. Seus dados seguem salvos localmente.")
        )
    }
}

class CoiaRepository(
    private val db: CoiaDatabase,
    val cloudSyncPort: CloudSyncPort = LocalOnlyCloudSyncPlaceholder()
) {
    fun observeVehicles(): Flow<List<VehicleEntity>> = db.vehicleDao().observeAllVehicles()

    fun observeVehicle(vehicleId: Long): Flow<VehicleEntity?> = db.vehicleDao().observeVehicle(vehicleId)

    suspend fun getVehicleById(vehicleId: Long): VehicleEntity? = db.vehicleDao().getVehicleById(vehicleId)

    suspend fun getLatestVehicle(): VehicleEntity? = db.vehicleDao().getLatestVehicle()

    suspend fun saveVehicle(vehicle: VehicleEntity): Long {
        val updated = vehicle.copy(updatedAt = System.currentTimeMillis())
        return if (vehicle.id == 0L) {
            db.vehicleDao().insertVehicle(updated)
        } else {
            db.vehicleDao().updateVehicle(updated)
            vehicle.id
        }
    }

    suspend fun deleteVehicle(vehicleId: Long) = db.vehicleDao().deleteVehicle(vehicleId)

    fun observeDriverProfile(): Flow<DriverProfileEntity?> = db.driverProfileDao().observeDriverProfile()

    suspend fun getDriverProfile(): DriverProfileEntity? = db.driverProfileDao().getDriverProfile()

    suspend fun saveDriverProfile(profile: DriverProfileEntity) {
        db.driverProfileDao().upsertDriverProfile(profile.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun resetDriverProfile() {
        db.driverProfileDao().clearDriverProfile()
    }

    fun observeRecentReadings(vehicleId: Long, limit: Int = 60): Flow<List<TelemetryReadingEntity>> =
        db.telemetryDao().observeRecentReadings(vehicleId, limit)

    suspend fun getRecentReadings(vehicleId: Long, limit: Int = 30): List<TelemetryReadingEntity> =
        db.telemetryDao().getRecentReadings(vehicleId, limit)

    suspend fun saveTelemetryReading(reading: TelemetryReadingEntity) {
        db.telemetryDao().insertReading(reading)
        // Prune local buffer older than 7 days to keep storage lean
        val sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        db.telemetryDao().pruneOldReadings(reading.vehicleId, sevenDaysAgo)
    }

    suspend fun clearTelemetryReadings(vehicleId: Long) {
        db.telemetryDao().clearVehicleReadings(vehicleId)
    }

    fun observeTrips(vehicleId: Long): Flow<List<TripEntity>> = db.tripDao().observeTrips(vehicleId)

    suspend fun getRecentTrips(vehicleId: Long, limit: Int = 10): List<TripEntity> =
        db.tripDao().getRecentTrips(vehicleId, limit)

    suspend fun saveTrip(trip: TripEntity): Long = db.tripDao().insertTrip(trip)

    fun observeDiagnostics(vehicleId: Long): Flow<List<DiagnosticRecordEntity>> =
        db.diagnosticDao().observeDiagnostics(vehicleId)

    suspend fun getActiveDiagnostics(vehicleId: Long): List<DiagnosticRecordEntity> =
        db.diagnosticDao().getActiveDiagnostics(vehicleId)

    suspend fun saveDiagnostic(record: DiagnosticRecordEntity): Long =
        db.diagnosticDao().insertDiagnostic(record)

    suspend fun markDiagnosticResolved(id: Long) {
        db.diagnosticDao().updateDiagnosticStatus(
            id = id,
            status = DiagnosticStatus.RESOLVED.name,
            resolvedAt = System.currentTimeMillis()
        )
    }

    fun observeAlerts(vehicleId: Long): Flow<List<AlertEntity>> = db.alertDao().observeAlerts(vehicleId)

    suspend fun getUnacknowledgedAlerts(vehicleId: Long): List<AlertEntity> =
        db.alertDao().getUnacknowledgedAlerts(vehicleId)

    suspend fun saveAlert(alert: AlertEntity): Long = db.alertDao().insertAlert(alert)

    suspend fun acknowledgeAlert(alertId: Long) = db.alertDao().acknowledgeAlert(alertId)

    fun observeMaintenances(vehicleId: Long): Flow<List<MaintenanceEntity>> =
        db.maintenanceDao().observeMaintenances(vehicleId)

    suspend fun getRecentMaintenances(vehicleId: Long): List<MaintenanceEntity> =
        db.maintenanceDao().getRecentMaintenances(vehicleId)

    suspend fun saveMaintenance(maintenance: MaintenanceEntity): Long =
        db.maintenanceDao().insertMaintenance(maintenance)

    suspend fun deleteMaintenance(id: Long) = db.maintenanceDao().deleteMaintenance(id)

    fun observeCopilotMessages(vehicleId: Long): Flow<List<CopilotMessageEntity>> =
        db.copilotDao().observeMessages(vehicleId)

    suspend fun getRecentCopilotMessages(vehicleId: Long, limit: Int = 8): List<CopilotMessageEntity> =
        db.copilotDao().getRecentMessages(vehicleId, limit)

    suspend fun saveCopilotMessage(message: CopilotMessageEntity): Long =
        db.copilotDao().insertMessage(message)

    suspend fun clearCopilotConversation(vehicleId: Long) =
        db.copilotDao().clearConversation(vehicleId)

    fun observeCompactMemories(vehicleId: Long): Flow<List<CompactMemoryEntity>> =
        db.compactMemoryDao().observeMemories(vehicleId)

    suspend fun upsertCompactMemory(vehicleId: Long, key: String, summaryText: String) {
        val existing = db.compactMemoryDao().getMemoryByKey(vehicleId, key)
        db.compactMemoryDao().upsertMemory(
            CompactMemoryEntity(
                id = existing?.id ?: 0L,
                vehicleId = vehicleId,
                memoryKey = key,
                summaryText = summaryText.take(360),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearCompactMemories(vehicleId: Long) =
        db.compactMemoryDao().clearMemories(vehicleId)
}
