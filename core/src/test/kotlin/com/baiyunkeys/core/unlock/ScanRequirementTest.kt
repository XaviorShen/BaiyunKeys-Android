package com.baiyunkeys.core.unlock

import com.baiyunkeys.core.model.DoorConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 冷启动要不要为定位权限打扰用户：只有库里存在「只能靠扫描」的门禁时才该要。
 */
class ScanRequirementTest {

    private val key = "00112233445566778899AABBCCDDEEFF"

    private fun door(mac: String, name: String = "BY0AABBCCDD") =
        DoorConfig(id = "d_$mac", name = "门禁", mac = mac, key = key, bluetoothName = name)

    @Test
    fun realMacDoorDoesNotNeedScan() {
        assertFalse(ScanRequirement.needsScan(door("C8:5C:AA:BB:CC:DD")))
    }

    @Test
    fun derivedMacDoorNeedsScan() {
        // macFromBluetoothName("BY0AABBCCDD") = 00:00:AA:BB:CC:DD
        assertTrue(ScanRequirement.needsScan(door("00:00:AA:BB:CC:DD")))
    }

    @Test
    fun noDoorsMeansNoPermissionPrompt() {
        assertFalse(ScanRequirement.anyNeedsScan(emptyList()))
    }

    @Test
    fun allRealMacDoorsStayQuiet() {
        val doors = listOf(door("C8:5C:AA:BB:CC:DD"), door("A1:B2:C3:D4:E5:F6"))

        assertFalse(ScanRequirement.anyNeedsScan(doors))
    }

    @Test
    fun oneDerivedDoorIsEnoughToAsk() {
        val doors = listOf(door("C8:5C:AA:BB:CC:DD"), door("00:00:AA:BB:CC:DD"))

        assertTrue(ScanRequirement.anyNeedsScan(doors))
    }
}
