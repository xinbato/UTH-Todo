package com.example.uthtodo.data.repository

import android.content.Context
import com.example.uthtodo.data.local.AppDatabase
import com.example.uthtodo.data.local.NotificationDao
import com.example.uthtodo.data.local.NotificationEntity
import com.example.uthtodo.data.local.SyncStatus
import com.example.uthtodo.data.local.toEntity
import com.example.uthtodo.data.model.AppNotification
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
 * Interface contract for Notification operations.
 */
interface NotificationRepository {
    fun getNotificationsFlow(userId: String): Flow<List<AppNotification>>
    suspend fun addNotification(notification: AppNotification): Result<String>
    suspend fun markAsRead(notificationId: String): Result<Unit>
    suspend fun markAllAsRead(userId: String): Result<Unit>
    suspend fun deleteNotification(notificationId: String): Result<Unit>
}

/**
 * Offline-first NotificationRepository backed by Room and synchronized with Cloud Firestore.
 */
class RoomNotificationRepositoryImpl(
    private val notificationDao: NotificationDao,
    private val firestore: FirebaseFirestore? = null,
    private val firebaseAuth: FirebaseAuth? = null,
    private val context: Context? = null,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : NotificationRepository {

    private val syncMutex = Mutex()
    private val notificationsCollection get() = firestore?.collection("notifications")

    override fun getNotificationsFlow(userId: String): Flow<List<AppNotification>> {
        val localFlow = notificationDao.observeNotifications(userId).map { rows -> rows.map { it.toDomain() } }
        val query = notificationsCollection?.whereEqualTo("userId", userId)
        return FirestoreSyncSupport.offlineFirstFlow(
            localFlow = localFlow,
            userId = userId,
            context = context,
            firebaseAuth = firebaseAuth,
            query = query,
            onRemoteSnapshot = { snapshot ->
                val remoteEntities = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(AppNotification::class.java)?.toEntity(
                        id = doc.id,
                        syncStatus = SyncStatus.SYNCED
                    )
                }
                notificationDao.reconcileRemote(
                    userId = userId,
                    remoteEntities = remoteEntities,
                    allowDeleteMissing = !snapshot.metadata.isFromCache
                )
            },
            onSyncPending = { syncPending(userId) }
        )
    }

    override suspend fun addNotification(notification: AppNotification): Result<String> = runCatching {
        val id = notification.id.ifBlank { UUID.randomUUID().toString() }
        val now = System.currentTimeMillis()
        val entity = notification.toEntity(id = id, syncStatus = SyncStatus.PENDING_UPSERT, updatedAt = now)
        notificationDao.upsert(entity)
        triggerSync(entity.userId)
        id
    }

    override suspend fun markAsRead(notificationId: String): Result<Unit> = runCatching {
        notificationDao.markAsRead(notificationId, System.currentTimeMillis())
        triggerSyncForCurrentUser()
    }

    override suspend fun markAllAsRead(userId: String): Result<Unit> = runCatching {
        notificationDao.markAllAsRead(userId, System.currentTimeMillis())
        triggerSync(userId)
    }

    override suspend fun deleteNotification(notificationId: String): Result<Unit> = runCatching {
        notificationDao.markPendingDelete(notificationId, System.currentTimeMillis())
        triggerSyncForCurrentUser()
    }

    suspend fun syncPending(userId: String) {
        val collection = notificationsCollection ?: return
        FirestoreSyncSupport.syncPendingItems<NotificationEntity>(
            mutex = syncMutex,
            userId = userId,
            context = context,
            firebaseAuth = firebaseAuth,
            fetchPending = { notificationDao.getPendingByUser(it) },
            isPendingDelete = { it.syncStatus == SyncStatus.PENDING_DELETE },
            pushUpsert = { entity ->
                FirestoreSyncSupport.upsertDocument(
                    docRef = collection.document(entity.id),
                    mutableFields = entity.toFirestoreUpdateMap(),
                    fullDocument = entity.toDomain()
                )
            },
            markSynced = { notificationDao.markSyncedIfUnchanged(it.id, it.updatedAt) },
            pushDelete = { FirestoreSyncSupport.deleteDocument(collection.document(it.id)) },
            purgeDeleted = { notificationDao.deleteIfPendingDelete(it.id) }
        )
    }

    private fun triggerSync(userId: String) {
        if (notificationsCollection != null && firebaseAuth?.currentUser?.uid == userId) {
            syncScope.launch { syncPending(userId) }
        }
    }

    private fun triggerSyncForCurrentUser() {
        firebaseAuth?.currentUser?.uid?.let { triggerSync(it) }
    }

    companion object {
        fun create(context: Context): RoomNotificationRepositoryImpl {
            val appContext = context.applicationContext
            return RoomNotificationRepositoryImpl(
                notificationDao = AppDatabase.getInstance(appContext).notificationDao(),
                firestore = FirebaseFirestore.getInstance(),
                firebaseAuth = FirebaseAuth.getInstance(),
                context = appContext
            )
        }
    }
}
