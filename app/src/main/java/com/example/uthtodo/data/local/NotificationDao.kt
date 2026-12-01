package com.example.uthtodo.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications WHERE userId = :userId AND syncStatus != ${SyncStatus.PENDING_DELETE} ORDER BY createdAt DESC, updatedAt DESC")
    fun observeNotifications(userId: String): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE userId = :userId")
    suspend fun getAllByUserOnce(userId: String): List<NotificationEntity>

    @Query("SELECT * FROM notifications WHERE userId = :userId AND syncStatus != ${SyncStatus.SYNCED}")
    suspend fun getPendingByUser(userId: String): List<NotificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NotificationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<NotificationEntity>)

    @Query("UPDATE notifications SET isRead = 1, syncStatus = ${SyncStatus.PENDING_UPSERT}, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markAsRead(id: String, updatedAt: Long)

    @Query("UPDATE notifications SET isRead = 1, syncStatus = ${SyncStatus.PENDING_UPSERT}, updatedAt = :updatedAt WHERE userId = :userId AND isRead = 0 AND syncStatus != ${SyncStatus.PENDING_DELETE}")
    suspend fun markAllAsRead(userId: String, updatedAt: Long)

    @Query("UPDATE notifications SET syncStatus = ${SyncStatus.PENDING_DELETE}, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markPendingDelete(id: String, updatedAt: Long)

    @Query("UPDATE notifications SET syncStatus = ${SyncStatus.SYNCED} WHERE id = :id AND syncStatus = ${SyncStatus.PENDING_UPSERT} AND updatedAt = :expectedUpdatedAt")
    suspend fun markSyncedIfUnchanged(id: String, expectedUpdatedAt: Long)

    @Query("DELETE FROM notifications WHERE id = :id AND syncStatus = ${SyncStatus.PENDING_DELETE}")
    suspend fun deleteIfPendingDelete(id: String)

    @Query("DELETE FROM notifications WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Transaction
    suspend fun reconcileRemote(
        userId: String,
        remoteEntities: List<NotificationEntity>,
        allowDeleteMissing: Boolean
    ) {
        val localRows = getAllByUserOnce(userId)
        val pendingIds = localRows.filter { it.syncStatus != SyncStatus.SYNCED }.mapTo(HashSet()) { it.id }

        if (allowDeleteMissing) {
            val remoteIds = remoteEntities.mapTo(HashSet()) { it.id }
            val staleIds = localRows
                .filter { it.syncStatus == SyncStatus.SYNCED && it.id !in remoteIds }
                .map { it.id }
            staleIds.chunked(500).forEach { deleteByIds(it) }
        }

        val toUpsert = remoteEntities.filter { it.id !in pendingIds }
        if (toUpsert.isNotEmpty()) {
            upsertAll(toUpsert)
        }
    }
}
