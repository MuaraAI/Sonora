package com.muaraai.sonora.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class DownloadFileLifecycleTest {

    @Test
    fun finalizeAtomic_renamesValidPartToTarget() {
        val dir = Files.createTempDirectory("sonora_dl_test").toFile()
        try {
            val target = DownloadFileHelper.targetFile(dir, "yt:dQw4w9WgXcQ", "m4a")
            val part = DownloadFileHelper.partFile(target)
            part.writeBytes(byteArrayOf(1, 2, 3, 4))

            assertTrue(DownloadFileHelper.finalizeAtomic(part, target))
            assertTrue(target.exists())
            assertFalse(part.exists())
            assertEquals(4L, target.length())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun finalizeAtomic_deletesEmptyPartAndReturnsFalse() {
        val dir = Files.createTempDirectory("sonora_dl_empty").toFile()
        try {
            val target = DownloadFileHelper.targetFile(dir, "abc123", "opus")
            val part = DownloadFileHelper.partFile(target)
            part.writeBytes(byteArrayOf())

            assertFalse(DownloadFileHelper.finalizeAtomic(part, target))
            assertFalse(target.exists())
            assertFalse(part.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sanitizeId_stripsPrefixAndUnsafeChars() {
        assertEquals("abc_123-Z", DownloadFileHelper.sanitizeId("yt:abc/123-Z"))
    }
}
