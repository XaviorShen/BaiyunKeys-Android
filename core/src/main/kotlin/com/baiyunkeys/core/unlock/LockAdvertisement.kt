package com.baiyunkeys.core.unlock

import com.baiyunkeys.core.hex.Hex
import com.baiyunkeys.core.protocol.BleUuids

/** 一条广播「是门锁」的可信程度。 */
enum class LockStrength {
    /**
     * 强证据：广播里声明了本系列的厂商服务 UUID。
     *
     * 这两个 UUID 是厂商专属的，别的设备不会随便声明，所以基本不会认错。
     */
    Strong,

    /**
     * 弱证据：广播带 Apple（公司标识 `0x004C`）的厂商数据，也就是 iBeacon 格式。
     *
     * **这一类在真实环境里极其常见**：AirTag、查找网络、各类信标都符合。
     * 实测一次 10 秒扫描里出现 5 台，所以它只能当作「可能是门锁」，
     * 绝不能单独用来判定「这是你的门」。
     */
    Weak,
}

/**
 * 判断一段广播能不能当作「门锁线索」，以及这条线索有多可信。
 *
 * 设计原则：**判据的可信度必须能被比较**。真实环境里「像门锁」的设备很多，
 * 若把它们和真正带厂商标识的设备平等对待，后者会被噪声淹掉——
 * 实测症状是「附近有 5 台白云门锁，分不清哪台」而其实一台门锁都没有。
 *
 * 所以调用方要按 [LockStrength] 排序：有 [LockStrength.Strong] 就只在强证据里挑，
 * 弱证据只在没有强证据、且恰好一台时才用（是否启用还受设置开关控制）。
 */
object LockAdvertisement {

    /** Apple 的蓝牙公司标识（iBeacon 的厂商数据以它开头，小端）。 */
    private const val APPLE_COMPANY_ID = 0x004C

    fun hasVendorService(hit: ScanHit): Boolean = hit.serviceUuids.any { it in BleUuids.VENDOR_SERVICES }

    /** 厂商数据以 Apple 公司标识开头（小端），即 iBeacon 格式。 */
    fun isBeacon(hit: ScanHit): Boolean {
        val data = hit.manufacturerData ?: return false
        if (data.size < 2) return false
        val companyId = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
        return companyId == APPLE_COMPANY_ID
    }

    /** 这条广播作为门锁线索的可信度；不是线索时返回 null。 */
    fun strength(hit: ScanHit): LockStrength? = when {
        hasVendorService(hit) -> LockStrength.Strong
        isBeacon(hit) -> LockStrength.Weak
        else -> null
    }

    /**
     * 这条广播像不像门锁。
     *
     * **只能用于界面显示与诊断**，不能拿来决定连哪台——那必须比较 [strength]。
     */
    fun looksLikeLock(hit: ScanHit): Boolean = strength(hit) != null

    /** 给用户看的说明，用大白话：不出现 UUID、iBeacon 这类词。 */
    fun describe(hit: ScanHit): String? = when (strength(hit)) {
        LockStrength.Strong -> "厂家标识"
        LockStrength.Weak -> "普通蓝牙信号"
        null -> null
    }

    /** 厂商数据的 hex（诊断复制用）。 */
    fun manufacturerDataHex(hit: ScanHit): String =
        hit.manufacturerData?.let(Hex::hexFromBytes).orEmpty()
}
