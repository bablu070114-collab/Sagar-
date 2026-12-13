package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val personaId: String,
    val previewText: String,
    val createdAt: Long,
    val updatedAt: Long
)
