package com.theveloper.pixelplay.data.lyrics.sync.work

import ai.onnxruntime.OrtException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LyricsSyncWorkerErrorsTest {

    private val pageSizeError = UnsatisfiedLinkError(
        "dlopen failed: \"libonnxruntime4j_jni.so\" program alignment (4096) cannot be smaller than system page size (16384)"
    )

    @Test
    fun `a native library that cannot load is an engine failure`() {
        assertTrue(LyricsSyncWorker.isEngineFailure(ExceptionInInitializerError(pageSizeError)))
        assertTrue(LyricsSyncWorker.isEngineFailure(NoClassDefFoundError("Could not initialize class ai.onnxruntime.OrtEnvironment")))
        assertTrue(LyricsSyncWorker.isEngineFailure(IllegalStateException("Failed to create OrtEnvironment", OrtException("no memory"))))
    }

    @Test
    fun `ordinary bugs are not engine failures`() {
        assertFalse(LyricsSyncWorker.isEngineFailure(IllegalStateException("Window frames out of order: 12 vs 10")))
        assertFalse(LyricsSyncWorker.isEngineFailure(StackOverflowError()))
    }

    @Test
    fun `the description starts with the deepest cause and keeps one line per message`() {
        val detail = LyricsSyncWorker.describe(ExceptionInInitializerError(pageSizeError))
        assertTrue(
            detail.startsWith("UnsatisfiedLinkError: dlopen failed: \"libonnxruntime4j_jni.so\" program alignment (4096)"),
            detail,
        )
        assertTrue(detail.contains(" | ExceptionInInitializerError"), detail)

        val multiline = LyricsSyncWorker.describe(IllegalArgumentException("first line\nsecond line"))
        assertTrue(multiline.startsWith("IllegalArgumentException: first line"), multiline)
        assertFalse(multiline.contains("second line"), multiline)
    }

    @Test
    fun `the description names the method the deepest cause came from`() {
        val error = runCatching { listOf<Int>().first() }.exceptionOrNull()!!
        val detail = LyricsSyncWorker.describe(RuntimeException("wrapped", error))
        assertTrue(detail.startsWith("NoSuchElementException: List is empty. | RuntimeException: wrapped ("), detail)
        assertTrue(detail.endsWith(")"), detail)
    }

    @Test
    fun `long chains and long messages and causes that point to themselves stay short`() {
        var deep: Throwable = IllegalStateException("root")
        repeat(10) { deep = RuntimeException("level $it", deep) }
        val chain = LyricsSyncWorker.describe(deep)
        assertTrue(chain.startsWith("IllegalStateException: root | RuntimeException: level 0 |"), chain)
        assertEquals(4, chain.substringBefore(" (").split(" | ").size, chain)

        val selfCaused = object : RuntimeException("x".repeat(2_000)) {
            override val cause: Throwable get() = this
        }
        val detail = LyricsSyncWorker.describe(selfCaused)
        assertTrue(detail.length <= 400, "length ${detail.length}")
        assertTrue(detail.endsWith("…"))
        assertFalse(LyricsSyncWorker.isEngineFailure(selfCaused))
    }
}
