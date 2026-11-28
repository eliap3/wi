package com.wifilogger.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [NetworkEntity::class, ObservationEntity::class, SsidRuleEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun networkDao(): NetworkDao
    abstract fun observationDao(): ObservationDao
    abstract fun ssidRuleDao(): SsidRuleDao

    companion object {
        private const val DB_NAME = "wifilogger.db"

        /** v2: colonne per la stima dei ponti radio. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE networks ADD COLUMN linkScore INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE networks ADD COLUMN linkReason TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_networks_linkScore` ON `networks` (`linkScore`)")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
