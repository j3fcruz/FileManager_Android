package com.patronhubdevs.filemanager.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE uri = :uri)")
    fun observeIsFavorite(uri: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query("UPDATE favorites SET uri = :newUri, name = :newName WHERE uri = :oldUri")
    suspend fun rekey(oldUri: String, newUri: String, newName: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY label COLLATE NOCASE")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE uri = :uri")
    suspend fun delete(uri: String)
}

@Dao
interface RecentFileDao {
    @Query("SELECT * FROM recent_files ORDER BY openedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<RecentFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecentFileEntity)

    @Query("DELETE FROM recent_files WHERE uri = :uri")
    suspend fun delete(uri: String)

    /** Keeps only the newest [keep] rows so the table cannot grow unbounded. */
    @Query(
        "DELETE FROM recent_files WHERE uri NOT IN " +
            "(SELECT uri FROM recent_files ORDER BY openedAt DESC LIMIT :keep)"
    )
    suspend fun trimTo(keep: Int)

    @Query("DELETE FROM recent_files")
    suspend fun clear()
}

@Dao
interface OperationHistoryDao {
    @Query("SELECT * FROM operation_history ORDER BY finishedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<OperationHistoryEntity>>

    @Insert
    suspend fun insert(entity: OperationHistoryEntity): Long

    @Query(
        "DELETE FROM operation_history WHERE id NOT IN " +
            "(SELECT id FROM operation_history ORDER BY finishedAt DESC LIMIT :keep)"
    )
    suspend fun trimTo(keep: Int)

    @Query("DELETE FROM operation_history")
    suspend fun clear()
}

@Dao
interface TrashDao {
    @Query("SELECT * FROM trash ORDER BY deletedAt DESC")
    fun observeAll(): Flow<List<TrashEntity>>

    @Query("SELECT COUNT(*) FROM trash")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM trash WHERE id = :id")
    suspend fun get(id: String): TrashEntity?

    @Query("SELECT * FROM trash")
    suspend fun getAll(): List<TrashEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TrashEntity)

    @Query("DELETE FROM trash WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM trash")
    suspend fun clear()
}

@Dao
interface NetworkProfileDao {
    @Query("SELECT * FROM network_profiles ORDER BY label COLLATE NOCASE")
    fun observeAll(): Flow<List<NetworkProfileEntity>>

    @Query("SELECT * FROM network_profiles WHERE id = :id")
    suspend fun get(id: String): NetworkProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NetworkProfileEntity)

    @Query("DELETE FROM network_profiles WHERE id = :id")
    suspend fun delete(id: String)
}
