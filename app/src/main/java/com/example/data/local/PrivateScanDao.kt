package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PrivateScanDao {
    @Transaction
    @Query("SELECT * FROM scanned_documents ORDER BY updatedAt DESC, createdAt DESC")
    fun observeAllDocumentsWithItems(): Flow<List<ScannedDocumentWithItems>>

    @Transaction
    @Query("SELECT * FROM scanned_documents WHERE id = :documentId LIMIT 1")
    fun observeDocumentWithItems(documentId: String): Flow<ScannedDocumentWithItems?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(document: ScannedDocumentEntity)

    @Query("UPDATE scanned_documents SET title = :title, updatedAt = :updatedAt WHERE id = :documentId")
    suspend fun updateDocumentTitle(documentId: String, title: String, updatedAt: Long)

    @Query("UPDATE scanned_documents SET extractedText = :extractedText, updatedAt = :updatedAt WHERE id = :documentId")
    suspend fun updateExtractedText(documentId: String, extractedText: String, updatedAt: Long)

    @Query("UPDATE scanned_documents SET updatedAt = :updatedAt WHERE id = :documentId")
    suspend fun touchDocumentUpdatedAt(documentId: String, updatedAt: Long)

    @Query("SELECT imageFileName FROM scanned_documents WHERE id = :documentId LIMIT 1")
    suspend fun getImageFileName(documentId: String): String?

    @Query("DELETE FROM scanned_documents WHERE id = :documentId")
    suspend fun deleteDocumentById(documentId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachedItem(item: AttachedScanItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachedItems(items: List<AttachedScanItemEntity>)

    @Query("UPDATE attached_scan_items SET isChecked = :isChecked, updatedAt = :updatedAt WHERE id = :itemId")
    suspend fun updateAttachedItemChecked(itemId: String, isChecked: Boolean, updatedAt: Long)

    @Query("DELETE FROM attached_scan_items WHERE id = :itemId")
    suspend fun deleteAttachedItemById(itemId: String)
}
