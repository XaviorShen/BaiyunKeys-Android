package com.xavior.baiyunkeys.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.baiyunkeys.core.diagnostics.ExitSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 读取系统记录的进程退出原因（崩溃 / ANR / 被低内存杀掉等），拼成诊断文本的一节。
 *
 * 数据全部来自 Android 自己的 `ApplicationExitInfo`，本模块**不安装任何全局异常钩子**：
 * 系统已经把「上一次是怎么死的」记下来了，我们只负责读出来。
 * 这样做的好处是连 ANR、原生崩溃、后台被低内存回收这些 Java 层钩子抓不到的情况也能看到。
 *
 * Android 11 以下系统不提供该 API，会明确写成「不提供」而不是假装没有异常。
 */
object ExitHistory {

    private const val MAX_RECORDS = 3

    /** 单份堆栈最多读这么多字节，防止极端情况下把内存吃穿。 */
    private const val MAX_TRACE_BYTES = 64 * 1024

    /** 值得写进诊断的原因；正常退出、被用户划掉之类不写。 */
    private val interesting = setOf(
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
    )

    fun summary(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ExitSummary.format(emptyList(), supported = false)
        }
        val manager = context.getSystemService(ActivityManager::class.java)
            ?: return ExitSummary.format(emptyList(), supported = false)
        val records = runCatching {
            manager.getHistoricalProcessExitReasons(context.packageName, 0, MAX_RECORDS)
        }.getOrNull().orEmpty()

        val exits = records
            .filter { it.reason in interesting }
            .map { record ->
                ExitSummary.Exit(
                    at = formatTime(record.timestamp),
                    reason = describe(record.reason),
                    description = record.description?.takeIf { it.isNotBlank() },
                    trace = readTrace(record),
                )
            }
        return ExitSummary.format(exits, supported = true)
    }

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

    private fun describe(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "崩溃"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "原生崩溃"
        ApplicationExitInfo.REASON_ANR -> "无响应（ANR）"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "内存不足被系统回收"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "启动初始化失败"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "资源占用过高被系统终止"
        else -> "退出原因码 $reason"
    }

    /** 堆栈只有 Android 12 起才拿得到；读不到就返回 null，由格式化层写明原因。 */
    private fun readTrace(record: ApplicationExitInfo): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            record.traceInputStream?.use { readAtMost(it, MAX_TRACE_BYTES) }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** 有界读取：`readNBytes` 要 API 33，这里自己控上限，28 也能用。 */
    private fun readAtMost(stream: java.io.InputStream, limit: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val want = minOf(buffer.size, limit - out.size())
            val read = stream.read(buffer, 0, want)
            if (read <= 0) break
            out.write(buffer, 0, read)
        }
        return out.toString("UTF-8")
    }
}
