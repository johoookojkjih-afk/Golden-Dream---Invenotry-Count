package com.example.data.local

import android.content.Context
import java.io.File

internal data class CachedScanFileMeta(
    val path: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
)

/**
 * Pure LRU eviction planner so 50 MB cache bounds can be verified deterministically in JVM tests.
 */
internal fun selectFilesToEvictForLru(
    files: List<CachedScanFileMeta>,
    maxBytes: Long,
): List<String> {
    if (files.isEmpty()) return emptyList()
    val safeMaxBytes = maxBytes.coerceAtLeast(0L)
    var remainingBytes = files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    if (remainingBytes <= safeMaxBytes) return emptyList()

    val sortedOldestFirst = files.sortedWith(
        compareBy<CachedScanFileMeta> { it.lastModifiedMs }
            .thenBy { it.path },
    )
    val toEvict = ArrayList<String>()
    for (entry in sortedOldestFirst) {
        if (remainingBytes <= safeMaxBytes) break
        toEvict += entry.path
        remainingBytes -= entry.sizeBytes.coerceAtLeast(0L)
    }
    return toEvict
}

/**
 * Disk LRU cache for shared Team Chat scan pages stored under `cacheDir/chat_scan_cache`.
 * Enforces an approximate 50 MB cap and wipes workspace-scoped folders on block, removal, or leave.
 */
class ChatScanCacheManager(
    private val cacheRootDir: File,
    private val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
) {
    constructor(
        context: Context,
        maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
    ) : this(
        cacheRootDir = File(context.cacheDir, CACHE_DIR_NAME),
        maxCacheBytes = maxCacheBytes,
    )

    private val lock = Any()

    fun getCachedPageFile(
        workspaceId: String,
        messageId: String,
        pageIndex: Int,
    ): File? {
        if (workspaceId.isBlank() || messageId.isBlank() || pageIndex < 0) return null
        return synchronized(lock) {
            val file = pageFile(workspaceId, messageId, pageIndex)
            if (file.exists() && file.isFile && file.length() > 0L) {
                file.setLastModified(System.currentTimeMillis())
                file
            } else {
                null
            }
        }
    }

    fun writeCachedPage(
        workspaceId: String,
        messageId: String,
        pageIndex: Int,
        bytes: ByteArray,
    ): File {
        require(workspaceId.isNotBlank()) { "workspaceId must not be blank" }
        require(messageId.isNotBlank()) { "messageId must not be blank" }
        require(pageIndex >= 0) { "pageIndex must be non-negative" }
        require(bytes.isNotEmpty()) { "Scan page bytes must not be empty" }

        return synchronized(lock) {
            val wsDir = workspaceDir(workspaceId)
            if (!wsDir.exists()) {
                wsDir.mkdirs()
            }
            val target = pageFile(workspaceId, messageId, pageIndex)
            val tmp = File(wsDir, "${target.name}.tmp")
            try {
                tmp.writeBytes(bytes)
                if (target.exists() && !target.delete()) {
                    target.writeBytes(bytes)
                    tmp.delete()
                } else if (!tmp.renameTo(target)) {
                    target.writeBytes(bytes)
                    tmp.delete()
                }
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
            target.setLastModified(System.currentTimeMillis())
            evictIfNeededLocked(protectedPath = target.absolutePath)
            target
        }
    }

    fun clearWorkspace(workspaceId: String) {
        if (workspaceId.isBlank()) return
        synchronized(lock) {
            val dir = workspaceDir(workspaceId)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }

    fun clearMessage(workspaceId: String, messageId: String) {
        if (workspaceId.isBlank() || messageId.isBlank()) return
        synchronized(lock) {
            val dir = workspaceDir(workspaceId)
            if (!dir.exists() || !dir.isDirectory) return
            val prefix = "${sanitizeKey(messageId)}_p"
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.startsWith(prefix)) {
                    file.delete()
                }
            }
            if (dir.listFiles()?.isEmpty() == true) {
                dir.delete()
            }
        }
    }

    fun pruneMissingMessages(
        workspaceId: String,
        activeSharedScanMessageIds: Set<String>,
    ) {
        if (workspaceId.isBlank()) return
        synchronized(lock) {
            val dir = workspaceDir(workspaceId)
            if (!dir.exists() || !dir.isDirectory) return
            val activePrefixes = activeSharedScanMessageIds
                .filter { it.isNotBlank() }
                .map { "${sanitizeKey(it)}_p" }
                .toSet()
            dir.listFiles()?.forEach { file ->
                if (file.isFile && !file.name.endsWith(".tmp")) {
                    val keep = activePrefixes.any { prefix -> file.name.startsWith(prefix) }
                    if (!keep) {
                        file.delete()
                    }
                }
            }
            if (dir.listFiles()?.isEmpty() == true) {
                dir.delete()
            }
        }
    }

    fun clearAllExcept(allowedWorkspaceIds: Set<String>) {
        synchronized(lock) {
            if (!cacheRootDir.exists()) return
            val allowedDirNames = allowedWorkspaceIds
                .filter { it.isNotBlank() }
                .map { sanitizeKey(it) }
                .toSet()
            val children = cacheRootDir.listFiles() ?: return
            for (child in children) {
                if (child.isDirectory) {
                    if (child.name !in allowedDirNames) {
                        child.deleteRecursively()
                    }
                } else {
                    child.delete()
                }
            }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            if (cacheRootDir.exists()) {
                cacheRootDir.deleteRecursively()
            }
        }
    }

    private fun workspaceDir(workspaceId: String): File =
        File(cacheRootDir, sanitizeKey(workspaceId))

    private fun pageFile(
        workspaceId: String,
        messageId: String,
        pageIndex: Int,
    ): File = File(
        workspaceDir(workspaceId),
        "${sanitizeKey(messageId)}_p${pageIndex}.jpg",
    )

    private fun evictIfNeededLocked(protectedPath: String) {
        if (!cacheRootDir.exists()) return
        val allFiles = cacheRootDir.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .toList()
        val protectedFile = allFiles.firstOrNull { it.absolutePath == protectedPath }
        val protectedSize = protectedFile?.length() ?: 0L
        val candidates = allFiles
            .filter { it.absolutePath != protectedPath }
            .map { file ->
                CachedScanFileMeta(
                    path = file.absolutePath,
                    sizeBytes = file.length(),
                    lastModifiedMs = file.lastModified(),
                )
            }
        val remainingBudget = (maxCacheBytes - protectedSize).coerceAtLeast(0L)
        val evictPaths = selectFilesToEvictForLru(candidates, remainingBudget)
        for (path in evictPaths) {
            File(path).delete()
        }
        // Clean up empty workspace folders after eviction
        cacheRootDir.listFiles()?.forEach { child ->
            if (child.isDirectory && (child.listFiles()?.isEmpty() == true)) {
                child.delete()
            }
        }
    }

    private fun sanitizeKey(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
        return cleaned.ifBlank { "default" }
    }

    companion object {
        const val CACHE_DIR_NAME = "chat_scan_cache"
        const val DEFAULT_MAX_CACHE_BYTES = 50L * 1024L * 1024L
    }
}
