package com.baiyunkeys.core.unlock

import com.baiyunkeys.core.model.DoorConfig
import com.baiyunkeys.core.model.MacOrigin

/**
 * 判断「这台设备上还有没有需要通过扫描才能开锁的门禁」。
 *
 * 用途：Android 11 及以下，蓝牙扫描必须先有定位权限、且系统定位服务要开着——
 * 但**按真实 MAC 直接连接并不需要**。所以冷启动要不要弹定位权限，取决于库里有没有
 * 那种「只能靠扫描找到」的门禁：
 *
 * - MAC 是真实地址：直连即可，不需要扫描，也就不该要定位权限；
 * - MAC 是按蓝牙名反推的占位值（`00:0X:`）：没法直连，必须扫描，这时候定位权限是硬要求。
 *
 * 放在 core 里是因为它是纯判断，能单测；要 UI 权限在 app 层。
 */
object ScanRequirement {

    /** 有没有门禁会需要扫描。[doors] 为空时返回 false（还没配置，不该先要权限）。 */
    fun anyNeedsScan(doors: List<DoorConfig>): Boolean = doors.any { needsScan(it) }

    /**
     * 这条门禁会不会需要扫描才能找到。
     *
     * 注意这里是**保守**判断：它只回答「地址本身能不能用来直连」。
     * 真实 MAC 的门禁也可能因为门锁不在附近而直连失败、进而回退扫描——
     * 那种情况下再要权限还来得及，不该为了万一而每次冷启动都弹窗。
     */
    fun needsScan(door: DoorConfig): Boolean =
        MacOrigin.looksDerivedFromName(door.mac, door.bluetoothName)
}
