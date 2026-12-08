package com.baiyunkeys.core.text

import com.baiyunkeys.core.hex.Hex
import com.baiyunkeys.core.model.DoorConfig
import com.baiyunkeys.core.model.MacOrigin

/**
 * 导出时该写哪个 MAC。
 *
 * 门禁的 MAC 是按蓝牙名反推出来的占位值（`00:0X:` 开头）时，App 在真机上连过一次就会
 * 记住那台设备的**真实地址**（存在 `cachedPeripheralId`）。占位值只够握手，拿去直连是废的——
 * 所以导出给家人 / 换机 / 存二维码时，用学到的真实地址比原样吐出占位值有用得多。
 *
 * 这里只决定「导出这一行该印什么」，**不改门禁数据本身**：用户存的东西保持不变，
 * 学到的地址仍然只是一条缓存。真正改数据是另一回事，需要用户明确同意。
 *
 * 替换条件（两条都要满足，任何一条不满足就原样导出）：
 * 1. 当前 MAC 确实是占位值（[MacOrigin.looksDerivedFromName]）；
 * 2. 学到的地址合法，且**后 4 字节与占位值一致**——握手帧只认这 4 字节，
 *    不一致说明那台设备不是这条门禁，宁可保留原值。
 */
object ExportAddress {

    /** 返回导出时应写的 MAC；没有可用的真实地址时返回原值。 */
    fun resolve(door: DoorConfig, learned: String? = door.cachedPeripheralId): String {
        val original = door.mac
        if (learned.isNullOrBlank()) return original
        if (!MacOrigin.looksDerivedFromName(original, door.bluetoothName)) return original
        if (!Hex.isValidMac(learned)) return original

        val originalHex = compact(original)
        val learnedHex = compact(learned)
        if (originalHex.length != 12 || learnedHex.length != 12) return original
        // 后 4 字节 = 8 个 hex 位，必须一致
        if (learnedHex.takeLast(8) != originalHex.takeLast(8)) return original
        // 学到的正好还是占位值本身，没有意义，也原样返回（避免大小写/分隔符被改写）
        if (learnedHex == originalHex) return original
        return learned
    }

    /** 只保留 hex 位并转大写，`C8:5C:…` 与 `c85c…` 等价。 */
    private fun compact(value: String): String =
        value.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }

    /** 这条门禁导出时是否会换成真实地址；诊断/文案用。 */
    fun replaces(door: DoorConfig, learned: String? = door.cachedPeripheralId): Boolean =
        resolve(door, learned) != door.mac
}
