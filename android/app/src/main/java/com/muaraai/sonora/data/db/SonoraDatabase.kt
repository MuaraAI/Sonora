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
        ListeningEventEntity::class,
        CachedLyricsEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class SonoraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao
    abstract fun listeningEventDao(): ListeningEventDao
    abstract fun lyricsDao(): LyricsDao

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

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlist_tracks ADD COLUMN repeatCount INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS cached_lyrics (" +
                        "trackId TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "isSynced INTEGER NOT NULL, " +
                        "linesJson TEXT NOT NULL, " +
                        "cachedAt INTEGER NOT NULL)"
                )
            }
        }

        private const val DB_NAME = "sonora.db"
        private const val DB_VERSION = 4

        fun build(context: Context): SonoraDatabase {
            val appContext = context.applicationContext
            guardAgainstDowngrade(appContext)
            return Room.databaseBuilder(
                appContext,
                SonoraDatabase::class.java,
                DB_NAME
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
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
                if (dbFile.renameTo(backup)) {
                    val wal = File(dbFile.parentFile, "$DB_NAME-wal")
                    if (wal.exists()) wal.renameTo(File(dbFile.parentFile, "${backup.name}-wal"))
                    val shm = File(dbFile.parentFile, "$DB_NAME-shm")
                    if (shm.exists()) shm.renameTo(File(dbFile.parentFile, "${backup.name}-shm"))
                }
            }
        }
    }
}
