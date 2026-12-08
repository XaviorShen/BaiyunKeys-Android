package com.baiyunkeys.core.text

import com.baiyunkeys.core.model.DoorConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出时的 MAC 替换：只有「当前是占位值 + 学到的真实地址后 4 字节一致」才换，
 * 其余一律原样导出。宁可不换，也不能导出错地址。
 */
class ExportAddressTest {

    private val key = "00112233445566778899AABBCCDDEEFF"
    private val name = "BY0AABBCCDD"
    private val placeholder = "00:00:AA:BB:CC:DD"
    private val real = "C8:5C:AA:BB:CC:DD"

    private fun door(mac: String = placeholder, learned: String? = null, bluetoothName: String = name) =
        DoorConfig(
            id = "door_1",
            name = "一号楼大门",
            mac = mac,
            key = key,
            bluetoothName = bluetoothName,
            cachedPeripheralId = learned,
        )

    @Test
    fun derivedMacIsReplacedByLearnedRealAddress() {
        val d = door(learned = real)

        assertEquals(real, ExportAddress.resolve(d))
        assertTrue(ExportAddress.replaces(d))
    }

    @Test
    fun tailMismatchKeepsTheOriginal() {
        // 后 4 字节对不上：那台设备不是这条门禁，不能换
        val d = door(learned = "C8:5C:11:22:33:44")

        assertEquals(placeholder, ExportAddress.resolve(d))
        assertFalse(ExportAddress.replaces(d))
    }

    @Test
    fun realMacIsNeverReplaced() {
        // 用户自己填的就是真实地址：没有占位值可补，原样导出
        val d = door(mac = real, learned = "C8:5C:99:88:77:DD")

        assertEquals(real, ExportAddress.resolve(d))
        assertFalse(ExportAddress.replaces(d))
    }

    @Test
    fun withoutLearnedAddressNothingChanges() {
        assertEquals(placeholder, ExportAddress.resolve(door()))
        assertFalse(ExportAddress.replaces(door()))
    }

    @Test
    fun invalidLearnedAddressIsIgnored() {
        assertEquals(placeholder, ExportAddress.resolve(door(learned = "不是 MAC")))
        assertEquals(placeholder, ExportAddress.resolve(door(learned = "C8:5C:AA:BB:CC")))
    }

    @Test
    fun learnedEqualToPlaceholderIsNotTreatedAsReplacement() {
        val d = door(learned = placeholder)

        assertEquals(placeholder, ExportAddress.resolve(d))
        assertFalse(ExportAddress.replaces(d))
    }

    @Test
    fun exportedTextCarriesTheRealAddress() {
        val text = DoorTextExporter.export(door(learned = real))

        assertTrue(text, text.contains("门禁 MAC：$real"))
        assertFalse(text, text.contains("门禁 MAC：$placeholder"))
    }

    @Test
    fun exportedTextWithoutLearnedAddressStaysAsBefore() {
        val text = DoorTextExporter.export(door())

        assertTrue(text, text.contains("门禁 MAC：$placeholder"))
    }

    @Test
    fun exportedTextStillRoundTripsThroughTheParser() {
        // 导出 → 导入必须能往返；换地址不能破坏格式
        val d = door(learned = real)

        val parsed = DoorTextParser.parse(DoorTextExporter.export(d))

        assertEquals(1, parsed.size)
        assertEquals(real, parsed.single().mac)
        assertEquals(key, parsed.single().key)
        assertEquals(name, parsed.single().bluetoothName)
    }
}
