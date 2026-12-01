package com.example.uthtodo

import com.example.uthtodo.data.local.NotificationDao
import com.example.uthtodo.data.local.NotificationEntity
import com.example.uthtodo.data.local.RoomTypeConverters
import com.example.uthtodo.data.local.SyncStatus
import com.example.uthtodo.data.local.TaskDao
import com.example.uthtodo.data.local.TaskEntity
import com.example.uthtodo.data.model.AppNotification
import com.example.uthtodo.data.model.Subtask
import com.example.uthtodo.data.model.Task
import com.example.uthtodo.data.repository.RoomNotificationRepositoryImpl
import com.example.uthtodo.data.repository.RoomTaskRepositoryImpl
import java.util.Date
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineStorageRoomUnitTest {

    private class FakeTaskDao : TaskDao {
        private val rows = linkedMapOf<String, TaskEntity>()
        private val state = MutableStateFlow<List<TaskEntity>>(emptyList())

        private fun emitSnapshot() {
            state.value = rows.values
                .sortedWith(compareByDescending<TaskEntity> { it.createdAt?.time ?: 0L }.thenByDescending { it.updatedAt })
        }

        override fun observeTasks(userId: String): Flow<List<TaskEntity>> =
            state.map { list -> list.filter { it.userId == userId && it.syncStatus != SyncStatus.PENDING_DELETE } }

        override suspend fun getAllByUserOnce(userId: String): List<TaskEntity> =
            rows.values.filter { it.userId == userId }

        override suspend fun getPendingByUser(userId: String): List<TaskEntity> =
            rows.values.filter { it.userId == userId && it.syncStatus != SyncStatus.SYNCED }

        override suspend fun upsert(entity: TaskEntity) {
            rows[entity.id] = entity
            emitSnapshot()
        }

        override suspend fun upsertAll(entities: List<TaskEntity>) {
            entities.forEach { rows[it.id] = it }
            emitSnapshot()
        }

        override suspend fun updateCompletion(id: String, isCompleted: Boolean, updatedAt: Long) {
            rows[id]?.let {
                rows[id] = it.copy(isCompleted = isCompleted, syncStatus = SyncStatus.PENDING_UPSERT, updatedAt = updatedAt)
                emitSnapshot()
            }
        }

        override suspend fun updateSubtasks(id: String, subtasks: List<Subtask>, updatedAt: Long) {
            rows[id]?.let {
                rows[id] = it.copy(subtasks = subtasks, syncStatus = SyncStatus.PENDING_UPSERT, updatedAt = updatedAt)
                emitSnapshot()
            }
        }

        override suspend fun markPendingDelete(id: String, updatedAt: Long) {
            rows[id]?.let {
                rows[id] = it.copy(syncStatus = SyncStatus.PENDING_DELETE, updatedAt = updatedAt)
                emitSnapshot()
            }
        }

        override suspend fun markSyncedIfUnchanged(id: String, expectedUpdatedAt: Long) {
            rows[id]?.let {
                if (it.syncStatus == SyncStatus.PENDING_UPSERT && it.updatedAt == expectedUpdatedAt) {
                    rows[id] = it.copy(syncStatus = SyncStatus.SYNCED)
                    emitSnapshot()
                }
            }
        }

        override suspend fun deleteIfPendingDelete(id: String) {
            if (rows[id]?.syncStatus == SyncStatus.PENDING_DELETE) {
                rows.remove(id)
                emitSnapshot()
            }
        }

        override suspend fun deleteByIds(ids: List<String>) {
            ids.forEach { rows.remove(it) }
            emitSnapshot()
        }
    }

    private class FakeNotificationDao : NotificationDao {
        private val rows = linkedMapOf<String, NotificationEntity>()
        private val state = MutableStateFlow<List<NotificationEntity>>(emptyList())

        private fun emitSnapshot() {
            state.value = rows.values
                .sortedWith(compareByDescending<NotificationEntity> { it.createdAt?.time ?: 0L }.thenByDescending { it.updatedAt })
        }

        override fun observeNotifications(userId: String): Flow<List<NotificationEntity>> =
            state.map { list -> list.filter { it.userId == userId && it.syncStatus != SyncStatus.PENDING_DELETE } }

        override suspend fun getAllByUserOnce(userId: String): List<NotificationEntity> =
            rows.values.filter { it.userId == userId }

        override suspend fun getPendingByUser(userId: String): List<NotificationEntity> =
            rows.values.filter { it.userId == userId && it.syncStatus != SyncStatus.SYNCED }

        override suspend fun upsert(entity: NotificationEntity) {
            rows[entity.id] = entity
            emitSnapshot()
        }

        override suspend fun upsertAll(entities: List<NotificationEntity>) {
            entities.forEach { rows[it.id] = it }
            emitSnapshot()
        }

        override suspend fun markAsRead(id: String, updatedAt: Long) {
            rows[id]?.let {
                rows[id] = it.copy(isRead = true, syncStatus = SyncStatus.PENDING_UPSERT, updatedAt = updatedAt)
                emitSnapshot()
            }
        }

        override suspend fun markAllAsRead(userId: String, updatedAt: Long) {
            rows.values.filter { it.userId == userId && !it.isRead && it.syncStatus != SyncStatus.PENDING_DELETE }
                .forEach { rows[it.id] = it.copy(isRead = true, syncStatus = SyncStatus.PENDING_UPSERT, updatedAt = updatedAt) }
            emitSnapshot()
        }

        override suspend fun markPendingDelete(id: String, updatedAt: Long) {
            rows[id]?.let {
                rows[id] = it.copy(syncStatus = SyncStatus.PENDING_DELETE, updatedAt = updatedAt)
                emitSnapshot()
            }
        }

        override suspend fun markSyncedIfUnchanged(id: String, expectedUpdatedAt: Long) {
            rows[id]?.let {
                if (it.syncStatus == SyncStatus.PENDING_UPSERT && it.updatedAt == expectedUpdatedAt) {
                    rows[id] = it.copy(syncStatus = SyncStatus.SYNCED)
                    emitSnapshot()
                }
            }
        }

        override suspend fun deleteIfPendingDelete(id: String) {
            if (rows[id]?.syncStatus == SyncStatus.PENDING_DELETE) {
                rows.remove(id)
                emitSnapshot()
            }
        }

        override suspend fun deleteByIds(ids: List<String>) {
            ids.forEach { rows.remove(it) }
            emitSnapshot()
        }
    }

    @Test
    fun typeConverters_roundTripDatesAndSpecialSubtasks() {
        val converters = RoomTypeConverters()
        val now = Date(1_760_000_000_000L)
        assertEquals(1_760_000_000_000L, converters.fromDate(now))
        assertEquals(now, converters.toDate(1_760_000_000_000L))
        assertNull(converters.fromDate(null))
        assertNull(converters.toDate(null))

        assertEquals(emptyList<Subtask>(), converters.toSubtasks(converters.fromSubtasks(emptyList())))

        val subtasks = listOf(
            Subtask(id = "s1|a", title = "Ôn tập | chương 1\nDòng 2", isCompleted = true),
            Subtask(id = "s2", title = " ", isCompleted = false)
        )
        val encoded = converters.fromSubtasks(subtasks)
        assertEquals(subtasks, converters.toSubtasks(encoded))
    }

    @Test
    fun roomTaskRepository_offlineCrudAndReconcilePreservePendingChanges() = runBlocking {
        val dao = FakeTaskDao()
        val repo = RoomTaskRepositoryImpl(taskDao = dao)

        val addResult = repo.addTask(
            Task(userId = "guest_user", title = "Task offline", category = "Học tập")
        )
        assertTrue(addResult.isSuccess)
        val offlineId = addResult.getOrThrow()
        assertTrue(offlineId.isNotBlank())

        assertTrue(repo.updateTaskStatus(offlineId, true).isSuccess)
        val subtasks = listOf(Subtask(id = "sub-1", title = "Bước 1", isCompleted = true))
        assertTrue(repo.updateSubtasks(offlineId, subtasks).isSuccess)

        val tasksAfterEdits = repo.getTasksFlow("guest_user").first()
        assertEquals(1, tasksAfterEdits.size)
        assertTrue(tasksAfterEdits[0].isCompleted)
        assertEquals(subtasks, tasksAfterEdits[0].subtasks)

        // Seed a synced task and mark it pending delete offline
        dao.upsert(TaskEntity("synced-del", "guest_user", "Old", "", "Học tập", "Vừa", "", null, false, false, emptyList(), Date(), SyncStatus.SYNCED))
        dao.upsert(TaskEntity("synced-stale", "guest_user", "Deleted on server", "", "Học tập", "Vừa", "", null, false, false, emptyList(), Date(), SyncStatus.SYNCED))
        assertTrue(repo.deleteTask("synced-del").isSuccess)

        // Cached snapshot (allowDeleteMissing = false) must not wipe synced-stale
        dao.reconcileRemote(
            userId = "guest_user",
            remoteEntities = listOf(TaskEntity("synced-del", "guest_user", "Old", "", "Học tập", "Vừa", "", null, false, false, emptyList(), Date(), SyncStatus.SYNCED)),
            allowDeleteMissing = false
        )
        assertEquals(2, repo.getTasksFlow("guest_user").first().size)

        // Authoritative server snapshot removes synced-stale, adds server-new, keeps pending offlineId and keeps synced-del hidden
        dao.reconcileRemote(
            userId = "guest_user",
            remoteEntities = listOf(
                TaskEntity("synced-del", "guest_user", "Old", "", "Học tập", "Vừa", "", null, false, false, emptyList(), Date(), SyncStatus.SYNCED),
                TaskEntity("server-new", "guest_user", "From server", "", "Cuộc sống", "Cao", "", null, false, false, emptyList(), Date(), SyncStatus.SYNCED)
            ),
            allowDeleteMissing = true
        )
        val reconciled = repo.getTasksFlow("guest_user").first()
        assertEquals(setOf(offlineId, "server-new"), reconciled.map { it.id }.toSet())
    }

    @Test
    fun roomNotificationRepository_offlineAddMarkAllReadAndDelete() = runBlocking {
        val dao = FakeNotificationDao()
        val repo = RoomNotificationRepositoryImpl(notificationDao = dao)

        val id1 = repo.addNotification(AppNotification(userId = "u1", title = "N1", message = "M1", isRead = false)).getOrThrow()
        val id2 = repo.addNotification(AppNotification(userId = "u1", title = "N2", message = "M2", isRead = false)).getOrThrow()

        assertTrue(repo.markAllAsRead("u1").isSuccess)
        val afterMarkAll = repo.getNotificationsFlow("u1").first()
        assertEquals(2, afterMarkAll.size)
        assertTrue(afterMarkAll.all { it.isRead })

        assertTrue(repo.deleteNotification(id1).isSuccess)
        val afterDelete = repo.getNotificationsFlow("u1").first()
        assertEquals(listOf(id2), afterDelete.map { it.id })
        assertFalse(afterDelete.isEmpty())
    }
}
