package com.example.uthtodo.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.uthtodo.data.model.AppNotification
import java.util.Date

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val taskId: String?,
    val title: String,
    val message: String,
    val type: String,
    val isRead: Boolean,
    val createdAt: Date?,
    val syncStatus: Int = SyncStatus.SYNCED,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): AppNotification = AppNotification(
        id = id,
        userId = userId,
        taskId = taskId,
        title = title,
        message = message,
        type = type,
        isRead = isRead,
        createdAt = createdAt
    )

    fun toFirestoreUpdateMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "taskId" to taskId,
        "title" to title,
        "message" to message,
        "type" to type,
        "isRead" to isRead
    )
}

fun AppNotification.toEntity(
    id: String = this.id,
    syncStatus: Int,
    updatedAt: Long = System.currentTimeMillis()
): NotificationEntity = NotificationEntity(
    id = id,
    userId = userId,
    taskId = taskId,
    title = title,
    message = message,
    type = type,
    isRead = isRead,
    createdAt = createdAt ?: Date(updatedAt),
    syncStatus = syncStatus,
    updatedAt = updatedAt
)
