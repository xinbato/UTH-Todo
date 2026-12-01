package com.example.uthtodo.data.repository

import android.content.Context
import com.example.uthtodo.data.local.AppDatabase
import com.example.uthtodo.data.local.SyncStatus
import com.example.uthtodo.data.local.TaskDao
import com.example.uthtodo.data.local.TaskEntity
import com.example.uthtodo.data.local.toEntity
import com.example.uthtodo.data.model.Subtask
import com.example.uthtodo.data.model.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * Interface contract for Task data operations.
 */
interface TaskRepository {
    fun getTasksFlow(userId: String): Flow<List<Task>>
    suspend fun addTask(task: Task): Result<String>
    suspend fun updateTaskStatus(taskId: String, isCompleted: Boolean): Result<Unit>
    suspend fun deleteTask(taskId: String): Result<Unit>
    suspend fun updateSubtasks(taskId: String, subtasks: List<Subtask>): Result<Unit>
}

/**
 * Offline-first TaskRepository backed by Room and synchronized with Cloud Firestore.
 */
class RoomTaskRepositoryImpl(
    private val taskDao: TaskDao,
    private val firestore: FirebaseFirestore? = null,
    private val firebaseAuth: FirebaseAuth? = null,
    private val context: Context? = null,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : TaskRepository {

    private val syncMutex = Mutex()
    private val tasksCollection get() = firestore?.collection("tasks")

    override fun getTasksFlow(userId: String): Flow<List<Task>> {
        val localFlow = taskDao.observeTasks(userId).map { rows -> rows.map { it.toDomain() } }
        val query = tasksCollection?.whereEqualTo("userId", userId)
        return FirestoreSyncSupport.offlineFirstFlow(
            localFlow = localFlow,
            userId = userId,
            context = context,
            firebaseAuth = firebaseAuth,
            query = query,
            onRemoteSnapshot = { snapshot ->
                val remoteEntities = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(Task::class.java)?.toEntity(
                        id = doc.id,
                        syncStatus = SyncStatus.SYNCED
                    )
                }
                taskDao.reconcileRemote(
                    userId = userId,
                    remoteEntities = remoteEntities,
                    allowDeleteMissing = !snapshot.metadata.isFromCache
                )
            },
            onSyncPending = { syncPending(userId) }
        )
    }

    override suspend fun addTask(task: Task): Result<String> = runCatching {
        val id = task.id.ifBlank { UUID.randomUUID().toString() }
        val now = System.currentTimeMillis()
        val entity = task.toEntity(id = id, syncStatus = SyncStatus.PENDING_UPSERT, updatedAt = now)
        taskDao.upsert(entity)
        triggerSync(entity.userId)
        id
    }

    override suspend fun updateTaskStatus(taskId: String, isCompleted: Boolean): Result<Unit> = runCatching {
        taskDao.updateCompletion(taskId, isCompleted, System.currentTimeMillis())
        triggerSyncForCurrentUser()
    }

    override suspend fun deleteTask(taskId: String): Result<Unit> = runCatching {
        taskDao.markPendingDelete(taskId, System.currentTimeMillis())
        triggerSyncForCurrentUser()
    }

    override suspend fun updateSubtasks(taskId: String, subtasks: List<Subtask>): Result<Unit> = runCatching {
        taskDao.updateSubtasks(taskId, subtasks, System.currentTimeMillis())
        triggerSyncForCurrentUser()
    }

    suspend fun syncPending(userId: String) {
        val collection = tasksCollection ?: return
        FirestoreSyncSupport.syncPendingItems<TaskEntity>(
            mutex = syncMutex,
            userId = userId,
            context = context,
            firebaseAuth = firebaseAuth,
            fetchPending = { taskDao.getPendingByUser(it) },
            isPendingDelete = { it.syncStatus == SyncStatus.PENDING_DELETE },
            pushUpsert = { entity ->
                FirestoreSyncSupport.upsertDocument(
                    docRef = collection.document(entity.id),
                    mutableFields = entity.toFirestoreUpdateMap(),
                    fullDocument = entity.toDomain()
                )
            },
            markSynced = { taskDao.markSyncedIfUnchanged(it.id, it.updatedAt) },
            pushDelete = { FirestoreSyncSupport.deleteDocument(collection.document(it.id)) },
            purgeDeleted = { taskDao.deleteIfPendingDelete(it.id) }
        )
    }

    private fun triggerSync(userId: String) {
        if (tasksCollection != null && firebaseAuth?.currentUser?.uid == userId) {
            syncScope.launch { syncPending(userId) }
        }
    }

    private fun triggerSyncForCurrentUser() {
        firebaseAuth?.currentUser?.uid?.let { triggerSync(it) }
    }

    companion object {
        fun create(context: Context): RoomTaskRepositoryImpl {
            val appContext = context.applicationContext
            return RoomTaskRepositoryImpl(
                taskDao = AppDatabase.getInstance(appContext).taskDao(),
                firestore = FirebaseFirestore.getInstance(),
                firebaseAuth = FirebaseAuth.getInstance(),
                context = appContext
            )
        }
    }
}
