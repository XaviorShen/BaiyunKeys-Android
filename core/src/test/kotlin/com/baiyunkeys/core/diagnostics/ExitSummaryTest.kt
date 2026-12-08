package com.baiyunkeys.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitSummaryTest {

    private fun exit(
        at: String = "2026-12-08 00:20",
        reason: String = "崩溃",
        description: String? = null,
        trace: String? = null,
    ) = ExitSummary.Exit(at, reason, description, trace)

    @Test
    fun unsupportedSystemSaysWhy() {
        val text = ExitSummary.format(emptyList(), supported = false)

        assertTrue(text, text.contains("需要 Android 11 及以上"))
        assertFalse(text, text.contains("无\n"))
    }

    @Test
    fun noExitsReadsAsNone() {
        val text = ExitSummary.format(emptyList(), supported = true)

        assertTrue(text, text.contains("最近异常退出："))
        assertTrue(text, text.contains("无"))
    }

    @Test
    fun exitListsReasonAndTrace() {
        val text = ExitSummary.format(
            listOf(exit(reason = "无响应（ANR）", description = "输入事件分发超时", trace = "at A.b(C.kt:1)")),
            supported = true,
        )

        assertTrue(text, text.contains("2026-12-08 00:20"))
        assertTrue(text, text.contains("无响应（ANR）"))
        assertTrue(text, text.contains("输入事件分发超时"))
        assertTrue(text, text.contains("at A.b(C.kt:1)"))
    }

    @Test
    fun missingTraceIsExplainedNotBlank() {
        val text = ExitSummary.format(listOf(exit()), supported = true)

        assertTrue(text, text.contains("无堆栈"))
    }

    @Test
    fun longTraceIsCapped() {
        val trace = (1..(ExitSummary.MAX_TRACE_LINES + 15)).joinToString("\n") { "line$it" }

        val text = ExitSummary.format(listOf(exit(trace = trace)), supported = true)

        assertTrue(text, text.contains("line1"))
        assertTrue(text, text.contains("line${ExitSummary.MAX_TRACE_LINES}"))
        assertFalse(text, text.contains("line${ExitSummary.MAX_TRACE_LINES + 1}"))
        assertTrue(text, text.contains("还有 15 行未列出"))
    }

    @Test
    fun multipleExitsAreNumberedNewestFirst() {
        val text = ExitSummary.format(
            listOf(exit(at = "新", reason = "崩溃"), exit(at = "旧", reason = "无响应（ANR）")),
            supported = true,
        )

        assertTrue(text, text.indexOf("1. 新") < text.indexOf("2. 旧"))
    }

    @Test
    fun macAndLongHexAreMasked() {
        val text = ExitSummary.format(
            listOf(
                exit(
                    description = "device C8:5C:AA:BB:CC:DD",
                    trace = "key=00112233445566778899AABBCCDDEEFF",
                ),
            ),
            supported = true,
        )

        assertFalse("MAC 不该原样出现", text.contains("C8:5C:AA:BB:CC:DD"))
        assertFalse("长 hex 不该原样出现", text.contains("00112233445566778899AABBCCDDEEFF"))
        assertTrue(text, text.contains("＊＊:＊＊:＊＊:＊＊:＊＊:＊＊"))
        assertTrue(text, text.contains("hex 已隐去"))
    }
}
