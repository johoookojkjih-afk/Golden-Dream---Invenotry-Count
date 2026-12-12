package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Manages strictly app-private local image files under [Context.getNoBackupFilesDir]
 * so scanned documents are never exposed to the public photo gallery or Android cloud backup.
 */
class PrivateScanFileStorage(context: Context) {
    private val appContext = context.applicationContext

    private val privateScansDir: File
        get() = File(appContext.noBackupFilesDir, PRIVATE_SCANS_FOLDER).apply {
            if (!exists()) mkdirs()
        }

    private val tempCaptureDir: File
        get() = File(appContext.cacheDir, TEMP_CAPTURE_FOLDER).apply {
            if (!exists()) mkdirs()
        }

    fun createTempCameraCaptureUri(): Uri {
        val tempFile = File(tempCaptureDir, "capture_${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            tempFile,
        )
    }

    fun cleanupTempCapture(uri: Uri?) {
        if (uri == null) return
        val fileName = uri.lastPathSegment?.let { File(it).name } ?: return
        val candidate = File(tempCaptureDir, fileName)
        if (candidate.exists()) {
            candidate.delete()
        }
    }

    fun copyUriToTempCaptureFile(sourceUri: Uri): File {
        val tempFile = File(tempCaptureDir, "mlkit_scan_${UUID.randomUUID()}.jpg")
        try {
            val input = appContext.contentResolver.openInputStream(sourceUri)
                ?: throw java.io.IOException("Unable to read scanned image")
            input.use { inStream ->
                FileOutputStream(tempFile).use { outStream ->
                    val copied = inStream.copyTo(outStream)
                    outStream.flush()
                    if (copied <= 0L) {
                        throw java.io.IOException("Scanned image was empty")
                    }
                }
            }
            return tempFile
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    fun savePrivateScanBitmap(bitmap: Bitmap): String {
        val fileName = "scan_${UUID.randomUUID()}.jpg"
        val targetFile = File(privateScansDir, fileName)
        val tempFile = File(privateScansDir, "$fileName.tmp")
        try {
            FileOutputStream(tempFile).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                check(ok) { "Failed to encode private scan image" }
                out.flush()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            targetFile.delete()
            throw t
        }
        return fileName
    }

    fun resolvePrivateImageFile(imageFileName: String): File {
        val safeName = File(imageFileName).name
        return File(privateScansDir, safeName)
    }

    fun deletePrivateImage(imageFileName: String?) {
        if (imageFileName.isNullOrBlank()) return
        val file = resolvePrivateImageFile(imageFileName)
        if (file.exists()) {
            file.delete()
        }
    }

    companion object {
        private const val PRIVATE_SCANS_FOLDER = "private_scans"
        private const val TEMP_CAPTURE_FOLDER = "camera_capture"
    }
}
