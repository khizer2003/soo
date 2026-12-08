package com.example.soowiged

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "indicators")
data class IndicatorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val code: String,
    val isBuiltIn: Boolean = false,
    val displayOrder: Int = 0,
    val settingsJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)