package com.focustelehealth.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [MeasurementEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {

    abstract fun measurementDao(): MeasurementDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * Non-destructive migration from schema v1 (which included `manualSpo2Pct`) to v2,
         * preserving all recorded pulse, HRV, breathing rate, confidence, and note history.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `measurements_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `pulseBpm` INTEGER,
                        `hrvRmssdMs` INTEGER,
                        `breathingRateBpm` INTEGER,
                        `confidencePct` INTEGER,
                        `timestamp` INTEGER NOT NULL,
                        `isDemoData` INTEGER NOT NULL,
                        `note` TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `measurements_new` (
                        `id`, `pulseBpm`, `hrvRmssdMs`, `breathingRateBpm`,
                        `confidencePct`, `timestamp`, `isDemoData`, `note`
                    )
                    SELECT
                        `id`, `pulseBpm`, `hrvRmssdMs`, `breathingRateBpm`,
                        `confidencePct`, `timestamp`, `isDemoData`, `note`
                    FROM `measurements`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `measurements`")
                db.execSQL("ALTER TABLE `measurements_new` RENAME TO `measurements`")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "focus_telehealth_db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
