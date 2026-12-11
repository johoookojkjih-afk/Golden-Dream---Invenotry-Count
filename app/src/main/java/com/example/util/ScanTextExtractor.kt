package com.example.util

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object ScanTextExtractor {

    /**
     * Runs on-device ML Kit text recognition completely offline on the cropped/filtered bitmap.
     * Returns cleaned multi-line text, or "" if no readable text is detected.
     */
    suspend fun extractTextFromBitmap(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext ""
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = awaitTextTask(recognizer.process(image))
            formatVisionText(result)
        } finally {
            runCatching { recognizer.close() }
        }
    }

    internal fun formatVisionText(visionText: Text): String {
        val blockTexts = visionText.textBlocks.mapNotNull { block ->
            val lines = block.lines
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
            if (lines.isEmpty()) null else lines.joinToString("\n")
        }
        val combined = if (blockTexts.isNotEmpty()) {
            blockTexts.joinToString("\n\n")
        } else {
            visionText.text
        }
        return normalizeExtractedText(combined)
    }

    fun normalizeExtractedText(raw: String): String {
        if (raw.isBlank()) return ""
        val cleanedLines = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { line -> line.trimEnd() }

        val result = mutableListOf<String>()
        var consecutiveBlank = 0
        for (line in cleanedLines) {
            if (line.isBlank()) {
                if (result.isNotEmpty() && consecutiveBlank == 0) {
                    result.add("")
                }
                consecutiveBlank++
            } else {
                consecutiveBlank = 0
                result.add(line)
            }
        }
        while (result.isNotEmpty() && result.last().isEmpty()) {
            result.removeAt(result.lastIndex)
        }
        return result.joinToString("\n")
    }

    fun countNonEmptyLines(text: String): Int {
        if (text.isBlank()) return 0
        return text.lineSequence().count { it.isNotBlank() }
    }

    fun extractMatchingSnippet(
        text: String,
        rawQuery: String,
        maxChars: Int = 84,
    ): String? {
        val query = rawQuery.trim()
        if (text.isBlank() || query.isEmpty()) return null
        val matchingLine = text
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && it.contains(query, ignoreCase = true) }
            ?: return null

        if (matchingLine.length <= maxChars) return matchingLine
        val idx = matchingLine.indexOf(query, ignoreCase = true).coerceAtLeast(0)
        val halfWindow = ((maxChars - query.length) / 2).coerceAtLeast(16)
        val start = (idx - halfWindow).coerceAtLeast(0)
        val end = (start + maxChars).coerceAtMost(matchingLine.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < matchingLine.length) "…" else ""
        return "$prefix${matchingLine.substring(start, end).trim()}$suffix"
    }

    private suspend fun awaitTextTask(
        task: com.google.android.gms.tasks.Task<Text>,
    ): Text = suspendCancellableCoroutine { continuation ->
        task
            .addOnSuccessListener { visionText ->
                if (continuation.isActive) {
                    continuation.resume(visionText)
                }
            }
            .addOnFailureListener { exception ->
                if (continuation.isActive) {
                    continuation.resumeWithException(exception)
                }
            }
            .addOnCanceledListener {
                if (continuation.isActive) {
                    continuation.cancel()
                }
            }
    }
}
