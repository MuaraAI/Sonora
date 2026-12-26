package com.muaraai.sonora.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        PlaybackHistoryEntity::class,
        ListeningEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SonoraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao
    abstract fun listeningEventDao(): ListeningEventDao

    companion object {
        fun build(context: Context): SonoraDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                SonoraDatabase::class.java,
                "sonora.db"
            ).build()
    }
}
