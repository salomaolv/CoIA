package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles ORDER BY updatedAt DESC")
    fun observeAllVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles WHERE id = :vehicleId LIMIT 1")
    fun observeVehicle(vehicleId: Long): Flow<VehicleEntity?>

    @Query("SELECT * FROM vehicles WHERE id = :vehicleId LIMIT 1")
    suspend fun getVehicleById(vehicleId: Long): VehicleEntity?

    @Query("SELECT * FROM vehicles ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestVehicle(): VehicleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVehicle(vehicle: VehicleEntity): Long

    @Update
    suspend fun updateVehicle(vehicle: VehicleEntity)

    @Query("DELETE FROM vehicles WHERE id = :vehicleId")
    suspend fun deleteVehicle(vehicleId: Long)
}

@Dao
interface DriverProfileDao {
    @Query("SELECT * FROM driver_profiles WHERE id = 1 LIMIT 1")
    fun observeDriverProfile(): Flow<DriverProfileEntity?>

    @Query("SELECT * FROM driver_profiles WHERE id = 1 LIMIT 1")
    suspend fun getDriverProfile(): DriverProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDriverProfile(profile: DriverProfileEntity)

    @Query("DELETE FROM driver_profiles")
    suspend fun clearDriverProfile()
}

@Dao
interface TelemetryDao {
    @Query("SELECT * FROM telemetry_readings WHERE vehicleId = :vehicleId ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentReadings(vehicleId: Long, limit: Int = 60): Flow<List<TelemetryReadingEntity>>

    @Query("SELECT * FROM telemetry_readings WHERE vehicleId = :vehicleId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentReadings(vehicleId: Long, limit: Int = 30): List<TelemetryReadingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReading(reading: TelemetryReadingEntity): Long

    @Query("DELETE FROM telemetry_readings WHERE vehicleId = :vehicleId AND timestamp < :olderThanMs")
    suspend fun pruneOldReadings(vehicleId: Long, olderThanMs: Long)

    @Query("DELETE FROM telemetry_readings WHERE vehicleId = :vehicleId")
    suspend fun clearVehicleReadings(vehicleId: Long)
}

@Dao
interface TripDao {
    @Query("SELECT * FROM trips WHERE vehicleId = :vehicleId ORDER BY startTime DESC")
    fun observeTrips(vehicleId: Long): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE vehicleId = :vehicleId ORDER BY startTime DESC LIMIT :limit")
    suspend fun getRecentTrips(vehicleId: Long, limit: Int = 10): List<TripEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrip(trip: TripEntity): Long
}

@Dao
interface DiagnosticDao {
    @Query("SELECT * FROM diagnostic_records WHERE vehicleId = :vehicleId ORDER BY detectedAt DESC")
    fun observeDiagnostics(vehicleId: Long): Flow<List<DiagnosticRecordEntity>>

    @Query("SELECT * FROM diagnostic_records WHERE vehicleId = :vehicleId AND status = 'ACTIVE' ORDER BY detectedAt DESC")
    suspend fun getActiveDiagnostics(vehicleId: Long): List<DiagnosticRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDiagnostic(record: DiagnosticRecordEntity): Long

    @Query("UPDATE diagnostic_records SET status = :status, resolvedAt = :resolvedAt WHERE id = :id")
    suspend fun updateDiagnosticStatus(id: Long, status: String, resolvedAt: Long?)
}

@Dao
interface AlertDao {
    @Query("SELECT * FROM alerts WHERE vehicleId = :vehicleId ORDER BY createdAt DESC LIMIT 50")
    fun observeAlerts(vehicleId: Long): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts WHERE vehicleId = :vehicleId AND isAcknowledged = 0 ORDER BY createdAt DESC LIMIT 10")
    suspend fun getUnacknowledgedAlerts(vehicleId: Long): List<AlertEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlert(alert: AlertEntity): Long

    @Query("UPDATE alerts SET isAcknowledged = 1 WHERE id = :alertId")
    suspend fun acknowledgeAlert(alertId: Long)
}

@Dao
interface MaintenanceDao {
    @Query("SELECT * FROM maintenances WHERE vehicleId = :vehicleId ORDER BY performedAt DESC")
    fun observeMaintenances(vehicleId: Long): Flow<List<MaintenanceEntity>>

    @Query("SELECT * FROM maintenances WHERE vehicleId = :vehicleId ORDER BY performedAt DESC LIMIT 5")
    suspend fun getRecentMaintenances(vehicleId: Long): List<MaintenanceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMaintenance(maintenance: MaintenanceEntity): Long

    @Query("DELETE FROM maintenances WHERE id = :id")
    suspend fun deleteMaintenance(id: Long)
}

@Dao
interface CopilotDao {
    @Query("SELECT * FROM copilot_messages WHERE vehicleId = :vehicleId ORDER BY timestamp ASC")
    fun observeMessages(vehicleId: Long): Flow<List<CopilotMessageEntity>>

    @Query("SELECT * FROM copilot_messages WHERE vehicleId = :vehicleId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(vehicleId: Long, limit: Int = 10): List<CopilotMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: CopilotMessageEntity): Long

    @Query("DELETE FROM copilot_messages WHERE vehicleId = :vehicleId")
    suspend fun clearConversation(vehicleId: Long)
}

@Dao
interface CompactMemoryDao {
    @Query("SELECT * FROM compact_memories WHERE vehicleId = :vehicleId ORDER BY updatedAt DESC")
    fun observeMemories(vehicleId: Long): Flow<List<CompactMemoryEntity>>

    @Query("SELECT * FROM compact_memories WHERE vehicleId = :vehicleId AND memoryKey = :key LIMIT 1")
    suspend fun getMemoryByKey(vehicleId: Long, key: String): CompactMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(memory: CompactMemoryEntity)

    @Query("DELETE FROM compact_memories WHERE vehicleId = :vehicleId")
    suspend fun clearMemories(vehicleId: Long)
}
