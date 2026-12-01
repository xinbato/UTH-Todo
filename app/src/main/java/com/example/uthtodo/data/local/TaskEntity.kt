package com.example.uthtodo.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.uthtodo.data.model.Subtask
import com.example.uthtodo.data.model.Task
import java.util.Date

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val title: String,
    val note: String,
    val category: String,
    val priority: String,
    val timeText: String,
    val dueDate: Date?,
    val hasReminder: Boolean,
    val isCompleted: Boolean,
    val subtasks: List<Subtask>,
    val createdAt: Date?,
    val syncStatus: Int = SyncStatus.SYNCED,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Task = Task(
        id = id,
        userId = userId,
        title = title,
        note = note,
        category = category,
        priority = priority,
        timeText = timeText,
        dueDate = dueDate,
        hasReminder = hasReminder,
        isCompleted = isCompleted,
        subtasks = subtasks,
        createdAt = createdAt
    )

    fun toFirestoreUpdateMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "title" to title,
        "note" to note,
        "category" to category,
        "priority" to priority,
        "timeText" to timeText,
        "dueDate" to dueDate,
        "hasReminder" to hasReminder,
        "isCompleted" to isCompleted,
        "subtasks" to subtasks
    )
}

fun Task.toEntity(
    id: String = this.id,
    syncStatus: Int,
    updatedAt: Long = System.currentTimeMillis()
): TaskEntity = TaskEntity(
    id = id,
    userId = userId,
    title = title,
    note = note,
    category = category,
    priority = priority,
    timeText = timeText,
    dueDate = dueDate,
    hasReminder = hasReminder,
    isCompleted = isCompleted,
    subtasks = subtasks,
    createdAt = createdAt ?: Date(updatedAt),
    syncStatus = syncStatus,
    updatedAt = updatedAt
)
