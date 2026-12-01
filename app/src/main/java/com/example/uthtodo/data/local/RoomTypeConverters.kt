package com.example.uthtodo.data.local

import androidx.room.TypeConverter
import com.example.uthtodo.data.model.Subtask
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Date

object SyncStatus {
    const val SYNCED = 0
    const val PENDING_UPSERT = 1
    const val PENDING_DELETE = 2
}

/**
 * Room type converters for Date timestamps and embedded Subtask lists.
 */
class RoomTypeConverters {
    @TypeConverter
    fun fromDate(date: Date?): Long? = date?.time

    @TypeConverter
    fun toDate(millis: Long?): Date? = millis?.let(::Date)

    @TypeConverter
    fun fromSubtasks(subtasks: List<Subtask>): String =
        subtasks.joinToString("\n") { sub ->
            "${encode(sub.id)}|${if (sub.isCompleted) 1 else 0}|${encode(sub.title)}"
        }

    @TypeConverter
    fun toSubtasks(raw: String): List<Subtask> {
        if (raw.isEmpty()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("|", limit = 3)
            if (parts.size < 3) return@mapNotNull null
            Subtask(
                id = decode(parts[0]),
                isCompleted = parts[1] == "1",
                title = decode(parts[2])
            )
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decode(value: String): String = URLDecoder.decode(value, "UTF-8")
}
