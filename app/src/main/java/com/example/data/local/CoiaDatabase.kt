package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VehicleEntity::class,
        DriverProfileEntity::class,
        TelemetryReadingEntity::class,
        TripEntity::class,
        DiagnosticRecordEntity::class,
        AlertEntity::class,
        MaintenanceEntity::class,
        CopilotMessageEntity::class,
        CompactMemoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CoiaDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun driverProfileDao(): DriverProfileDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun tripDao(): TripDao
    abstract fun diagnosticDao(): DiagnosticDao
    abstract fun alertDao(): AlertDao
    abstract fun maintenanceDao(): MaintenanceDao
    abstract fun copilotDao(): CopilotDao
    abstract fun compactMemoryDao(): CompactMemoryDao

    companion object {
        @Volatile
        private var INSTANCE: CoiaDatabase? = null

        fun getInstance(context: Context): CoiaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CoiaDatabase::class.java,
                    "coia_local_db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
