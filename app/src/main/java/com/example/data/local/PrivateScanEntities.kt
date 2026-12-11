package com.example.data.local

import androidx.annotation.Keep
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Keep
@Entity(tableName = "scanned_documents")
data class ScannedDocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val imageFileName: String,
    val filterMode: String,
    val extractedText: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

@Keep
@Entity(
    tableName = "attached_scan_items",
    foreignKeys = [
        ForeignKey(
            entity = ScannedDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["documentId"])],
)
data class AttachedScanItemEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val itemName: String,
    val quantityValue: String,
    val unitOfMeasure: String = "",
    val notes: String,
    val isChecked: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

data class DraftAttachedScanItem(
    val tempId: String,
    val sku: String = "",
    val itemName: String,
    val quantityValue: String = "1",
    val unitOfMeasure: String = "",
    val notes: String = "",
    val isChecked: Boolean = false,
)

@Keep
data class ScannedDocumentWithItems(
    @Embedded val document: ScannedDocumentEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "documentId",
    )
    val attachedItems: List<AttachedScanItemEntity>,
)
