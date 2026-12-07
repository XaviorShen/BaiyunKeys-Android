package com.baiyunkeys.core.unlock

import com.baiyunkeys.core.hex.Hex
import com.baiyunkeys.core.protocol.BleUuids

/**
 * 识别「一台广播设备是不是白云门锁」。
 *
 * 两条判据，任一成立即视为门锁：
 *
 * 1. **广告里声明了本系列的厂商服务 UUID**（[BleUuids.VENDOR_SERVICES]）。
 *    微信小程序版与网页版扫描时都按这两个 UUID 过滤并长期可用——说明正常广播的门锁普遍带它们。
 * 2. **广告里带 Apple（Company ID `0x004C`）的厂商数据**，即 iBeacon 格式。
 *    网页版 `transport.js` 的注释写明：「部分门禁待机广播里没有 Service UUID，只有 Apple iBeacon
 *    格式的 manufacturer data」，并为此专门加了这一条过滤器。这类门锁只靠判据 1 是认不出来的。
 *
 * 这条判据不依赖门禁的 MAC（真实与否都不影响）、不依赖广播名，所以恰好补上
 * issue #5 的缺口：MAC 是按蓝牙名反推的 `00:0X:`、广播里又没有可匹配的名字时，
 * 这是仅剩的能认出「它是门锁」的信号。
 *
 * **判据 2 的误报面比判据 1 宽**（附近任何 iBeacon 信标都满足），所以它只在
 * 「附近仅此一台」且「这条门禁的地址本来就不可靠」时才会被用来连接——见
 * [UnlockOrchestrator] 的 `lockCandidateFor`。两台以上一律拒绝，不会猜。
 */
object LockAdvertisement {

    /** Apple 的蓝牙公司标识（iBeacon 的 manufacturer data 以它开头）。 */
    private const val APPLE_COMPANY_ID = 0x004C

    fun hasVendorService(hit: ScanHit): Boolean = hit.serviceUuids.any { it in BleUuids.VENDOR_SERVICES }

    /** 厂商数据以 Apple 公司标识开头（小端），即 iBeacon 格式。 */
    fun isIBeacon(hit: ScanHit): Boolean {
        val data = hit.manufacturerData ?: return false
        if (data.size < 2) return false
        val companyId = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
        return companyId == APPLE_COMPANY_ID
    }

    /** 广告像白云门锁：带厂商服务 UUID，或是 iBeacon 格式的厂商数据。 */
    fun isLock(hit: ScanHit): Boolean = hasVendorService(hit) || isIBeacon(hit)

    /** 诊断用的判定依据；不是门锁时返回 null。 */
    fun reason(hit: ScanHit): String? = when {
        hasVendorService(hit) -> "服务 UUID"
        isIBeacon(hit) -> "iBeacon"
        else -> null
    }

    /** 厂商数据的 hex（诊断面板显示用），没有时返回空串。 */
    fun manufacturerDataHex(hit: ScanHit): String =
        hit.manufacturerData?.let(Hex::hexFromBytes).orEmpty()
}
