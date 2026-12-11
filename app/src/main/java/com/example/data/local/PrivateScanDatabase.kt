package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ScannedDocumentEntity::class,
        AttachedScanItemEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class PrivateScanDatabase : RoomDatabase() {
    abstract fun privateScanDao(): PrivateScanDao

    companion object {
        const val DATABASE_NAME = "private_scans.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE scanned_documents ADD COLUMN extractedText TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE attached_scan_items ADD COLUMN unitOfMeasure TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        @Volatile
        private var instance: PrivateScanDatabase? = null

        fun getInstance(context: Context): PrivateScanDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PrivateScanDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}
