package com.example.uthtodo.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.uthtodo.data.model.Subtask
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE userId = :userId AND syncStatus != ${SyncStatus.PENDING_DELETE} ORDER BY createdAt DESC, updatedAt DESC")
    fun observeTasks(userId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE userId = :userId")
    suspend fun getAllByUserOnce(userId: String): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE userId = :userId AND syncStatus != ${SyncStatus.SYNCED}")
    suspend fun getPendingByUser(userId: String): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TaskEntity>)

    @Query("UPDATE tasks SET isCompleted = :isCompleted, syncStatus = ${SyncStatus.PENDING_UPSERT}, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCompletion(id: String, isCompleted: Boolean, updatedAt: Long)

    @Query("UPDATE tasks SET subtasks = :subtasks, syncStatus = ${SyncStatus.PENDING_UPSERT}, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSubtasks(id: String, subtasks: List<Subtask>, updatedAt: Long)

    @Query("UPDATE tasks SET syncStatus = ${SyncStatus.PENDING_DELETE}, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markPendingDelete(id: String, updatedAt: Long)

    @Query("UPDATE tasks SET syncStatus = ${SyncStatus.SYNCED} WHERE id = :id AND syncStatus = ${SyncStatus.PENDING_UPSERT} AND updatedAt = :expectedUpdatedAt")
    suspend fun markSyncedIfUnchanged(id: String, expectedUpdatedAt: Long)

    @Query("DELETE FROM tasks WHERE id = :id AND syncStatus = ${SyncStatus.PENDING_DELETE}")
    suspend fun deleteIfPendingDelete(id: String)

    @Query("DELETE FROM tasks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Transaction
    suspend fun reconcileRemote(
        userId: String,
        remoteEntities: List<TaskEntity>,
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
