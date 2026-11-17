package com.patronhubdevs.filemanager.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        FavoriteEntity::class,
        BookmarkEntity::class,
        RecentFileEntity::class,
        OperationHistoryEntity::class,
        TrashEntity::class,
        NetworkProfileEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun recentFileDao(): RecentFileDao
    abstract fun operationHistoryDao(): OperationHistoryDao
    abstract fun trashDao(): TrashDao
    abstract fun networkProfileDao(): NetworkProfileDao

    companion object {
        const val NAME = "phd_file_manager.db"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    // No destructive-migration fallback: losing favorites/trash metadata silently would orphan
    // trashed payloads. Add explicit Migrations when bumping the version.
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()

    @Provides fun favoriteDao(db: AppDatabase) = db.favoriteDao()
    @Provides fun bookmarkDao(db: AppDatabase) = db.bookmarkDao()
    @Provides fun recentFileDao(db: AppDatabase) = db.recentFileDao()
    @Provides fun operationHistoryDao(db: AppDatabase) = db.operationHistoryDao()
    @Provides fun trashDao(db: AppDatabase) = db.trashDao()
    @Provides fun networkProfileDao(db: AppDatabase) = db.networkProfileDao()
}
