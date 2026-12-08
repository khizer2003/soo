package com.example.soowiged

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "coin_indicators",
    primaryKeys = ["symbol", "indicatorId"],
    foreignKeys = [
        ForeignKey(
            entity = IndicatorEntity::class,
            parentColumns = ["id"],
            childColumns = ["indicatorId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("indicatorId")]
)
data class CoinIndicatorEntity(
    val symbol: String,
    val indicatorId: Long,
    val enabled: Boolean = true
)