package com.muaraai.sonora.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        PlaybackHistoryEntity::class,
        ListeningEventEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class SonoraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao
    abstract fun listeningEventDao(): ListeningEventDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN isLiked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN likedAt INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN hasCustomMetadata INTEGER NOT NULL DEFAULT 0")
            }
        }

        private const val DB_NAME = "sonora.db"
        private const val DB_VERSION = 3

        fun build(context: Context): SonoraDatabase {
            val appContext = context.applicationContext
            guardAgainstDowngrade(appContext)
            return Room.databaseBuilder(
                appContext,
                SonoraDatabase::class.java,
                DB_NAME
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
        }

        private fun guardAgainstDowngrade(context: Context) {
            val dbFile = context.getDatabasePath(DB_NAME)
            if (!dbFile.exists()) return
            val existingVersion = runCatching {
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    db.version
                }
            }.getOrNull() ?: return
            if (existingVersion > DB_VERSION) {
                val backup = File(dbFile.parentFile, "$DB_NAME.downgrade_v${existingVersion}_${System.currentTimeMillis()}")
                dbFile.renameTo(backup)
                File(dbFile.parentFile, "$DB_NAME-wal").delete()
                File(dbFile.parentFile, "$DB_NAME-shm").delete()
            }
        }
    }
}
