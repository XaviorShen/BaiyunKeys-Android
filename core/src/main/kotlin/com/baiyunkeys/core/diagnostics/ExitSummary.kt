package com.baiyunkeys.core.diagnostics

/**
 * 把系统记录的「进程退出原因」整理成诊断文本里的一节。
 *
 * 数据来源是 Android 自己的 `ApplicationExitInfo`（API 30+），**不是**我们捕获的异常：
 * 崩溃、ANR、低内存被杀、原生崩溃它都记，而且不用在 `Application` 里装钩子。
 *
 * 这里只做纯格式化，所以能单测；取数据在 app 层。
 */
object ExitSummary {

    /** 堆栈正文最多保留多少行。 */
    const val MAX_TRACE_LINES = 60

    /** 系统记录的一次退出。字段都由调用方给成可读文本，便于测试。 */
    data class Exit(
        /** 发生时间，已格式化。 */
        val at: String,
        /** 已翻译的原因，例如「崩溃」「无响应（ANR）」。 */
        val reason: String,
        /** 系统给的补充说明，可能为空。 */
        val description: String? = null,
        /** 堆栈正文，可能为空（API 30 拿不到，或系统未记录）。 */
        val trace: String? = null,
    )

    private val MAC = Regex("""([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}""")
    private val LONG_HEX = Regex("""[0-9A-Fa-f]{32,}""")

    /**
     * @param exits 最近的退出记录，调用方按时间从新到旧给
     * @param supported 本机系统是否提供退出记录（Android 11 以下没有）
     */
    fun format(exits: List<Exit>, supported: Boolean): String = buildString {
        appendLine()
        appendLine("最近异常退出：")
        if (!supported) {
            appendLine("本机系统不提供退出记录（需要 Android 11 及以上）")
            return@buildString
        }
        if (exits.isEmpty()) {
            appendLine("无")
            return@buildString
        }
        exits.forEachIndexed { index, exit ->
            appendLine("${index + 1}. ${exit.at}  ${exit.reason}")
            exit.description?.takeIf { it.isNotBlank() }?.let { appendLine("   说明：$it") }
            val trace = exit.trace?.trim()
            if (!trace.isNullOrEmpty()) {
                val lines = trace.lines()
                val kept = lines.take(MAX_TRACE_LINES)
                kept.forEach { appendLine("   $it") }
                if (lines.size > kept.size) {
                    appendLine("   …还有 ${lines.size - kept.size} 行未列出")
                }
            } else {
                appendLine("   （无堆栈：Android 11 才提供，或系统未记录）")
            }
        }
    }.let(::redact)

    /** 掩掉 MAC 与长度 ≥32 的 hex 串。诊断文本可能被贴到公开位置，先兜一层。 */
    fun redact(text: String): String = text
        .replace(MAC, "＊＊:＊＊:＊＊:＊＊:＊＊:＊＊")
        .replace(LONG_HEX, "［hex 已隐去］")
}
