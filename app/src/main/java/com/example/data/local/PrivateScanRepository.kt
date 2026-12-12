package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.withTransaction
import com.example.util.DocumentScanImageProcessor
import com.example.util.NormalizedCropRect
import com.example.util.ScanFilterMode
import com.example.util.ScanTextExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class SavedScanOutcome(
    val documentId: String,
    val extractedText: String,
)

data class BatchScanSaveOutcome(
    val savedOutcomes: List<SavedScanOutcome>,
    val failedCount: Int = 0,
    val errorMessage: String? = null,
)

class PrivateScanRepository(
    private val context: Context,
    private val database: PrivateScanDatabase = PrivateScanDatabase.getInstance(context),
    private val dao: PrivateScanDao = database.privateScanDao(),
    private val fileStorage: PrivateScanFileStorage = PrivateScanFileStorage(context),
) {
    fun observeAllScans(): Flow<List<ScannedDocumentWithItems>> =
        dao.observeAllDocumentsWithItems()

    fun observeScanById(documentId: String): Flow<ScannedDocumentWithItems?> =
        dao.observeDocumentWithItems(documentId)

    fun createTempCameraCaptureUri(): Uri = fileStorage.createTempCameraCaptureUri()

    fun cleanupTempCapture(uri: Uri?) {
        fileStorage.cleanupTempCapture(uri)
    }

    fun resolvePrivateImageFile(imageFileName: String): File =
        fileStorage.resolvePrivateImageFile(imageFileName)

    suspend fun saveEditedScan(
        title: String,
        sourceBitmap: Bitmap,
        quarterTurns: Int,
        cropRect: NormalizedCropRect,
        filterMode: ScanFilterMode,
        initialAttachedItems: List<DraftAttachedScanItem> = emptyList(),
    ): SavedScanOutcome = withContext(Dispatchers.IO) {
        val processed = DocumentScanImageProcessor.processScanForSave(
            source = sourceBitmap,
            quarterTurns = quarterTurns,
            cropRect = cropRect,
            filterMode = filterMode,
            maxOutputDimPx = 1800,
        )
        var extractedText = ""
        val imageFileName = try {
            extractedText = runCatching {
                ScanTextExtractor.extractTextFromBitmap(processed)
            }.getOrDefault("")
            fileStorage.savePrivateScanBitmap(processed)
        } finally {
            if (processed !== sourceBitmap && !processed.isRecycled) {
                processed.recycle()
            }
        }

        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val cleanTitle = title.trim().ifBlank { "Private Scan" }
        val documentEntity = ScannedDocumentEntity(
            id = id,
            title = cleanTitle,
            imageFileName = imageFileName,
            filterMode = filterMode.code,
            extractedText = extractedText,
            createdAt = now,
            updatedAt = now,
        )
        val validItems = initialAttachedItems.mapIndexedNotNull { index, draft ->
            val cleanName = draft.itemName.trim()
            if (cleanName.isEmpty()) {
                null
            } else {
                AttachedScanItemEntity(
                    id = UUID.randomUUID().toString(),
                    documentId = id,
                    itemName = cleanName,
                    quantityValue = draft.quantityValue.trim(),
                    unitOfMeasure = draft.unitOfMeasure.trim(),
                    notes = draft.notes.trim(),
                    isChecked = draft.isChecked,
                    createdAt = now + index,
                    updatedAt = now + index,
                )
            }
        }
        try {
            database.withTransaction {
                dao.upsertDocument(documentEntity)
                if (validItems.isNotEmpty()) {
                    dao.upsertAttachedItems(validItems)
                }
            }
        } catch (t: Throwable) {
            withContext(NonCancellable) {
                fileStorage.deletePrivateImage(imageFileName)
            }
            throw t
        }
        SavedScanOutcome(
            documentId = id,
            extractedText = extractedText,
        )
    }

    suspend fun saveScannedPagesFromUris(
        pageUris: List<Uri>,
        baseTitle: String,
    ): BatchScanSaveOutcome = withContext(Dispatchers.IO) {
        if (pageUris.isEmpty()) {
            return@withContext BatchScanSaveOutcome(savedOutcomes = emptyList())
        }
        val cleanBaseTitle = baseTitle.trim().ifBlank { "Private Scan" }
        val tempFiles = mutableListOf<File>()
        try {
            // Copy every temporary scanner URI into app-private storage immediately before OCR/DB work.
            pageUris.forEach { uri ->
                tempFiles += fileStorage.copyUriToTempCaptureFile(uri)
            }
            val savedOutcomes = mutableListOf<SavedScanOutcome>()
            var failedCount = 0
            var firstError: String? = null
            tempFiles.forEachIndexed { index, tempFile ->
                val pageTitle = if (tempFiles.size == 1) {
                    cleanBaseTitle
                } else {
                    "$cleanBaseTitle (${index + 1}/${tempFiles.size})"
                }
                val decoded = runCatching {
                    DocumentScanImageProcessor.decodeOrientedBitmap(
                        context = context,
                        uri = Uri.fromFile(tempFile),
                        maxDimensionPx = 1800,
                    )
                }.getOrElse { err ->
                    failedCount += 1
                    if (firstError == null) firstError = err.localizedMessage ?: "Unable to read scanned page"
                    null
                }
                if (decoded != null) {
                    try {
                        savedOutcomes += saveEditedScan(
                            title = pageTitle,
                            sourceBitmap = decoded,
                            quarterTurns = 0,
                            cropRect = NormalizedCropRect.FULL,
                            filterMode = ScanFilterMode.ORIGINAL,
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failedCount += 1
                        if (firstError == null) firstError = e.localizedMessage ?: "Failed to store scanned page"
                    } finally {
                        if (!decoded.isRecycled) {
                            decoded.recycle()
                        }
                    }
                } else if (firstError == null) {
                    failedCount += 1
                    firstError = "Unable to decode scanned page ${index + 1}"
                }
            }
            BatchScanSaveOutcome(
                savedOutcomes = savedOutcomes,
                failedCount = failedCount,
                errorMessage = firstError,
            )
        } finally {
            tempFiles.forEach { it.delete() }
        }
    }

    suspend fun updateExtractedText(documentId: String, extractedText: String) {
        val normalized = ScanTextExtractor.normalizeExtractedText(extractedText)
        withContext(Dispatchers.IO) {
            dao.updateExtractedText(
                documentId = documentId,
                extractedText = normalized,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    suspend fun rescanTextFromSavedImage(documentId: String): String = withContext(Dispatchers.IO) {
        val fileName = dao.getImageFileName(documentId)
            ?: error("Private scan record not found")
        val imageFile = fileStorage.resolvePrivateImageFile(fileName)
        if (!imageFile.exists()) {
            error("Private image file unavailable")
        }
        val bitmap = DocumentScanImageProcessor.decodeFileBitmap(
            filePath = imageFile.absolutePath,
            maxDimensionPx = 1800,
        ) ?: error("Unable to read saved image")
        val extracted = try {
            ScanTextExtractor.extractTextFromBitmap(bitmap)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        dao.updateExtractedText(
            documentId = documentId,
            extractedText = extracted,
            updatedAt = System.currentTimeMillis(),
        )
        extracted
    }

    suspend fun renameScan(documentId: String, newTitle: String) {
        val clean = newTitle.trim()
        require(clean.isNotEmpty()) { "Scan title cannot be empty" }
        withContext(Dispatchers.IO) {
            dao.updateDocumentTitle(
                documentId = documentId,
                title = clean,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    suspend fun deleteScan(documentId: String) {
        withContext(Dispatchers.IO) {
            val fileName = database.withTransaction {
                val imageName = dao.getImageFileName(documentId)
                dao.deleteDocumentById(documentId)
                imageName
            }
            fileStorage.deletePrivateImage(fileName)
        }
    }

    suspend fun saveAttachedItem(
        documentId: String,
        existingItemId: String?,
        itemName: String,
        quantityValue: String,
        unitOfMeasure: String,
        notes: String,
        isChecked: Boolean,
        existingCreatedAt: Long? = null,
    ) {
        val cleanName = itemName.trim()
        require(cleanName.isNotEmpty()) { "Item name is required" }
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            database.withTransaction {
                dao.upsertAttachedItem(
                    AttachedScanItemEntity(
                        id = existingItemId ?: UUID.randomUUID().toString(),
                        documentId = documentId,
                        itemName = cleanName,
                        quantityValue = quantityValue.trim(),
                        unitOfMeasure = unitOfMeasure.trim(),
                        notes = notes.trim(),
                        isChecked = isChecked,
                        createdAt = existingCreatedAt ?: now,
                        updatedAt = now,
                    ),
                )
                dao.touchDocumentUpdatedAt(documentId = documentId, updatedAt = now)
            }
        }
    }

    suspend fun saveAttachedItemsBatch(
        documentId: String,
        drafts: List<DraftAttachedScanItem>,
    ): Int {
        val now = System.currentTimeMillis()
        val entities = drafts.mapIndexedNotNull { index, draft ->
            val cleanName = draft.itemName.trim()
            if (cleanName.isEmpty()) {
                null
            } else {
                AttachedScanItemEntity(
                    id = UUID.randomUUID().toString(),
                    documentId = documentId,
                    itemName = cleanName,
                    quantityValue = draft.quantityValue.trim(),
                    unitOfMeasure = draft.unitOfMeasure.trim(),
                    notes = draft.notes.trim(),
                    isChecked = draft.isChecked,
                    createdAt = now + index,
                    updatedAt = now + index,
                )
            }
        }
        if (entities.isEmpty()) return 0
        withContext(Dispatchers.IO) {
            database.withTransaction {
                dao.upsertAttachedItems(entities)
                dao.touchDocumentUpdatedAt(documentId = documentId, updatedAt = now)
            }
        }
        return entities.size
    }

    suspend fun toggleAttachedItemChecked(
        documentId: String,
        itemId: String,
        isChecked: Boolean,
    ) {
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            database.withTransaction {
                dao.updateAttachedItemChecked(
                    itemId = itemId,
                    isChecked = isChecked,
                    updatedAt = now,
                )
                dao.touchDocumentUpdatedAt(documentId = documentId, updatedAt = now)
            }
        }
    }

    suspend fun deleteAttachedItem(
        documentId: String,
        itemId: String,
    ) {
        withContext(Dispatchers.IO) {
            database.withTransaction {
                dao.deleteAttachedItemById(itemId)
                dao.touchDocumentUpdatedAt(
                    documentId = documentId,
                    updatedAt = System.currentTimeMillis(),
                )
            }
        }
    }
}
