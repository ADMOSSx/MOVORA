package com.admoss.movora.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.admoss.movora.data.dao.CollectionDao
import com.admoss.movora.data.dao.FavoriteDao
import com.admoss.movora.data.dao.HashCacheDao
import com.admoss.movora.data.dao.MediaDao
import com.admoss.movora.data.dao.ProgressDao
import com.admoss.movora.data.dao.SeriesDao
import com.admoss.movora.data.dao.TransferDao
import com.admoss.movora.data.entities.CollectionEntity
import com.admoss.movora.data.entities.CollectionItemEntity
import com.admoss.movora.data.entities.FavoriteEntity
import com.admoss.movora.data.entities.FileHashCacheEntity
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.PlaybackProgressEntity
import com.admoss.movora.data.entities.SeasonEntity
import com.admoss.movora.data.entities.SeriesEntity
import com.admoss.movora.data.entities.SubtitleTrackEntity
import com.admoss.movora.data.entities.TransferFileEntity
import com.admoss.movora.data.entities.TransferSessionEntity

@Database(
    entities = [
        SeriesEntity::class, SeasonEntity::class, MediaItemEntity::class, SubtitleTrackEntity::class,
        CollectionEntity::class, CollectionItemEntity::class, PlaybackProgressEntity::class, FavoriteEntity::class,
        FileHashCacheEntity::class, TransferSessionEntity::class, TransferFileEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class MovoraDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun seriesDao(): SeriesDao
    abstract fun collectionDao(): CollectionDao
    abstract fun progressDao(): ProgressDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun hashCacheDao(): HashCacheDao
    abstract fun transferDao(): TransferDao

    companion object {
        fun create(context: Context): MovoraDatabase =
            Room.databaseBuilder(context.applicationContext, MovoraDatabase::class.java, "movora.db").build()
    }
}
