package com.remio.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tasks",
    indices = [Index(value = ["userId"])]
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val userId: Long,
    val title: String,
    val schedule: String,
    val completed: Boolean,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)
