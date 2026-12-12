package com.example.data.local

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ChatScanCacheManagerTest {

    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("chat_scan_cache_test").toFile()
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun `selectFilesToEvictForLru removes oldest files first until total size fits under budget`() {
        val candidates = listOf(
            CachedScanFileMeta(path = "/cache/b.jpg", sizeBytes = 250L, lastModifiedMs = 200L),
            CachedScanFileMeta(path = "/cache/a.jpg", sizeBytes = 200L, lastModifiedMs = 100L),
            CachedScanFileMeta(path = "/cache/c.jpg", sizeBytes = 300L, lastModifiedMs = 300L),
        )

        val evicted = selectFilesToEvictForLru(candidates, maxBytes = 400L)

        assertEquals(listOf("/cache/a.jpg", "/cache/b.jpg"), evicted)
    }

    @Test
    fun `writeCachedPage enforces LRU cap while keeping most recently written and touched files`() {
        val manager = ChatScanCacheManager(cacheRootDir = tempRoot, maxCacheBytes = 250L)

        val f0 = manager.writeCachedPage("ws1", "msg1", 0, ByteArray(100) { 1 })
        f0.setLastModified(1_000L)

        val f1 = manager.writeCachedPage("ws1", "msg1", 1, ByteArray(100) { 2 })
        f1.setLastModified(2_000L)

        // Writing 100 more bytes brings total to 300 (>250) -> oldest (p0) must be evicted.
        val f2 = manager.writeCachedPage("ws1", "msg2", 0, ByteArray(100) { 3 })

        assertFalse(f0.exists())
        assertTrue(f1.exists())
        assertTrue(f2.exists())
        assertNotNull(manager.getCachedPageFile("ws1", "msg1", 1))
        assertNull(manager.getCachedPageFile("ws1", "msg1", 0))
    }

    @Test
    fun `clearWorkspace and clearAllExcept wipe removed blocked or left workspace caches`() {
        val manager = ChatScanCacheManager(cacheRootDir = tempRoot, maxCacheBytes = 1024L * 1024L)
        manager.writeCachedPage("ws_active", "m1", 0, byteArrayOf(1, 2, 3))
        manager.writeCachedPage("ws_blocked", "m2", 0, byteArrayOf(4, 5, 6))
        manager.writeCachedPage("ws_left", "m3", 0, byteArrayOf(7, 8, 9))

        manager.clearWorkspace("ws_left")
        assertNull(manager.getCachedPageFile("ws_left", "m3", 0))
        assertNotNull(manager.getCachedPageFile("ws_active", "m1", 0))
        assertNotNull(manager.getCachedPageFile("ws_blocked", "m2", 0))

        manager.clearAllExcept(setOf("ws_active"))
        assertNotNull(manager.getCachedPageFile("ws_active", "m1", 0))
        assertNull(manager.getCachedPageFile("ws_blocked", "m2", 0))
    }

    @Test
    fun `clearMessage and pruneMissingMessages remove cached scan pages for deleted or expired messages`() {
        val manager = ChatScanCacheManager(cacheRootDir = tempRoot, maxCacheBytes = 1024L * 1024L)
        manager.writeCachedPage("ws1", "msg_keep", 0, byteArrayOf(1, 2))
        manager.writeCachedPage("ws1", "msg_deleted", 0, byteArrayOf(3, 4))
        manager.writeCachedPage("ws1", "msg_deleted", 1, byteArrayOf(5, 6))
        manager.writeCachedPage("ws1", "msg_expired", 0, byteArrayOf(7, 8))

        manager.clearMessage("ws1", "msg_deleted")
        assertNull(manager.getCachedPageFile("ws1", "msg_deleted", 0))
        assertNull(manager.getCachedPageFile("ws1", "msg_deleted", 1))
        assertNotNull(manager.getCachedPageFile("ws1", "msg_keep", 0))

        manager.pruneMissingMessages("ws1", setOf("msg_keep"))
        assertNull(manager.getCachedPageFile("ws1", "msg_expired", 0))
        assertNotNull(manager.getCachedPageFile("ws1", "msg_keep", 0))
    }
}
