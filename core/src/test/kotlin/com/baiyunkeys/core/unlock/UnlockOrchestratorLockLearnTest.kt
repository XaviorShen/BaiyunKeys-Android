package com.baiyunkeys.core.unlock

import com.baiyunkeys.core.model.DoorConfig
import com.baiyunkeys.core.protocol.BleUuids
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 门锁线索的分级行为（issue #5 的最后一块）。
 *
 * 场景：门禁的 MAC 是按蓝牙名反推的（`00:0X:`），广播里又没有能匹配的名字——
 * 地址档、名字档都命中不了。这时只能靠广播本身。
 *
 * 关键在**分级**：带厂家服务 UUID 的是强线索；只有 Apple 厂商数据（iBeacon）的是弱线索。
 * 真机实测里弱线索一次能出现五台（楼里的信标 / 防丢器），所以：
 * 有强线索时完全忽略弱线索；弱线索只在没有强线索、恰好一台、且用户允许时才用。
 */
class UnlockOrchestratorLockLearnTest {

    private val key = "00112233445566778899AABBCCDDEEFF"
    private val realMac = "C8:5C:AA:BB:CC:DD"

    /** 强线索：广播里带厂家服务 UUID。 */
    private fun lockHit(deviceId: String = realMac, name: String? = null, rssi: Int = -52) =
        ScanHit(deviceId = deviceId, name = name, rssi = rssi, serviceUuids = BleUuids.VENDOR_SERVICES.take(1))

    /** 弱线索：只有 Apple 公司标识的厂商数据（iBeacon 格式）。 */
    private fun beaconHit(deviceId: String, rssi: Int = -60) = ScanHit(
        deviceId = deviceId,
        name = null,
        rssi = rssi,
        manufacturerData = byteArrayOf(0x4C, 0x00, 0x02, 0x15, 0x01, 0x02, 0x03),
    )

    /** 无关设备：既没服务 UUID，厂商数据也不是 Apple 的。 */
    private fun otherHit(deviceId: String) = ScanHit(
        deviceId = deviceId, name = "耳机", rssi = -40,
        manufacturerData = byteArrayOf(0x34, 0x12, 0x00),
    )

    private fun derivedDoor() = DoorConfig(
        id = "door_1",
        name = "一号楼大门",
        mac = "00:00:AA:BB:CC:DD", // macFromBluetoothName("BY0AABBCCDD") 的推导值
        key = key,
        bluetoothName = "BY0AABBCCDD",
    )

    private class Rig(
        val adapter: FakeBleAdapter,
        val history: FakeHistory,
        val cache: FakePeripheralCache,
        val orchestrator: UnlockOrchestrator,
    )

    private fun rig(hits: List<ScanHit>, sessionDeviceId: String = realMac): Rig {
        val adapter = FakeBleAdapter(hits = hits).also {
            it.session =
                FakeBleSession(deviceId = sessionDeviceId, responder = { listOf(TestFrames.handshakeOk()) })
        }
        val history = FakeHistory()
        val cache = FakePeripheralCache()
        return Rig(adapter, history, cache, UnlockOrchestrator(adapter, history, cache))
    }

    // MARK: - 强线索

    @Test
    fun strongEvidenceIsLearnedIntoCache() = runTest {
        val r = rig(hits = listOf(lockHit()))

        val result = r.orchestrator.unlock(derivedDoor())

        assertTrue(result.message, result.success)
        // 推导 MAC 不拿去直连，只连识别出的那台
        assertEquals(listOf(realMac), r.adapter.connectedTo)
        // 探路看到它就收工，再补一段不过滤的确认扫描
        assertEquals(2, r.adapter.scanCalls)
        assertEquals(realMac, r.cache.cached["door_1"])
        assertTrue(r.orchestrator.logs.value.any { it.text.contains("靠厂家标识认出来的") })
    }

    @Test
    fun strongEvidenceWinsOverBeaconNoise() = runTest {
        // 真机实测的那个场景：楼里 5 个普通信标 + 自家门锁 1 台。
        // 旧实现会把 6 个一起计数 → 「分不清哪台」；现在必须忽略信标，连上门锁。
        val hits = (1..5).map { beaconHit("0A:00:00:00:00:0$it") } + lockHit()
        val r = rig(hits = hits)

        val result = r.orchestrator.unlock(derivedDoor())

        assertTrue(result.message, result.success)
        assertEquals(listOf(realMac), r.adapter.connectedTo)
        assertEquals(realMac, r.cache.cached["door_1"])
    }

    @Test
    fun multipleStrongCandidatesRefuseInsteadOfGuessing() = runTest {
        val r = rig(hits = listOf(lockHit(realMac), lockHit("C8:5C:11:22:33:44")))

        val result = r.orchestrator.unlock(derivedDoor())

        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("2 个像门锁的设备"))
        assertTrue(result.message, result.message.contains("分不清是哪个"))
        assertTrue(r.adapter.connectedTo.isEmpty())
    }

    // MARK: - 弱线索

    @Test
    fun loneBeaconIsUsedWhenAllowed() = runTest {
        val r = rig(hits = listOf(beaconHit(realMac)))

        val result = r.orchestrator.unlock(derivedDoor())

        assertTrue(result.message, result.success)
        assertEquals(listOf(realMac), r.adapter.connectedTo)
        assertTrue(r.orchestrator.logs.value.any { it.text.contains("弱线索") })
    }

    @Test
    fun loneBeaconIsIgnoredWhenSwitchIsOff() = runTest {
        val r = rig(hits = listOf(beaconHit(realMac)))

        val result = r.orchestrator.unlock(derivedDoor(), UnlockOptions(trustBeaconHints = false))

        assertFalse(result.success)
        assertTrue(r.adapter.connectedTo.isEmpty())
        assertTrue(result.message, result.message.contains("发现 1 台蓝牙设备"))
    }

    @Test
    fun multipleBeaconsRefuse() = runTest {
        val r = rig(hits = listOf(beaconHit("0A:00:00:00:00:01"), beaconHit("0A:00:00:00:00:02")))

        val result = r.orchestrator.unlock(derivedDoor())

        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("2 个像门锁的设备"))
        assertTrue(r.adapter.connectedTo.isEmpty())
    }

    // MARK: - 不该启用的情况

    @Test
    fun realMacDoorDoesNotGuessFromForeignLock() = runTest {
        val r = rig(hits = listOf(lockHit("C8:5C:11:22:33:44")))

        val result = r.orchestrator.unlock(
            DoorConfig(id = "door_1", name = "一号楼大门", mac = realMac, key = key, bluetoothName = "BY0AABBCCDD"),
        )

        assertFalse(result.success)
        assertEquals(1, r.adapter.connectedTo.size) // 只有失败的直连
        assertTrue(result.message, result.message.contains("没有一台是这条门禁"))
    }

    @Test
    fun quickModeDoesNotGuess() = runTest {
        val r = rig(hits = listOf(lockHit()))

        val result = r.orchestrator.unlockAny(listOf(derivedDoor()))

        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("你列表里的门禁"))
        assertTrue(r.adapter.connectedTo.isEmpty())
    }

    // MARK: - 扫描策略

    @Test
    fun probeFallsBackWhenNothingSeen() = runTest {
        val r = rig(hits = listOf(otherHit(realMac)))

        val result = r.orchestrator.unlock(derivedDoor())

        assertFalse(result.success)
        assertEquals(2, r.adapter.scanCalls)
        assertTrue(r.adapter.connectedTo.isEmpty())
        assertTrue(r.orchestrator.logs.value.any { it.text.contains("改为不过滤再扫一遍") })
    }

    @Test
    fun realMacDoorProbesByAddress() = runTest {
        // 真实 MAC：探路直接按地址筛，一段就能命中，不用回退
        val r = rig(hits = listOf(lockHit()))
        r.adapter.directUnsupported = setOf(realMac) // 先让直连失败，逼它进扫描

        val result = r.orchestrator.unlock(
            DoorConfig(id = "door_1", name = "一号楼大门", mac = realMac, key = key, bluetoothName = "BY0AABBCCDD"),
        )

        assertTrue(result.message, result.success)
        assertEquals(1, r.adapter.scanCalls)
        assertTrue(r.orchestrator.logs.value.any { it.text.contains("按门禁地址探路") })
    }

    @Test
    fun probeStopsEarlySoTotalStaysNearOneTimeout() = runTest {
        val r = rig(hits = listOf(lockHit()))
        val budgetMs = 10_000L

        val before = testScheduler.currentTime
        val result = r.orchestrator.unlock(derivedDoor(), UnlockOptions(scanTimeoutMs = budgetMs))
        val elapsed = testScheduler.currentTime - before

        assertTrue(result.message, result.success)
        // 探路看到第一台就收工（不耗时间），确认段拿满 10s → 总时长 ≈ 一个完整超时
        assertEquals(budgetMs, elapsed)
    }

    @Test
    fun probeWithoutAnyDeviceCostsHalfABudget() = runTest {
        // 附近一台都没有：探路段只能等满自己那一半，确认段再等满一份 → 1.5×
        val r = rig(hits = emptyList())
        val budgetMs = 10_000L

        val before = testScheduler.currentTime
        val result = r.orchestrator.unlock(derivedDoor(), UnlockOptions(scanTimeoutMs = budgetMs))
        val elapsed = testScheduler.currentTime - before

        assertFalse(result.success)
        assertEquals(2, r.adapter.scanCalls)
        assertEquals(budgetMs / 2 + budgetMs, elapsed)
    }

    // MARK: - 判据本身

    @Test
    fun strengthReflectsEvidenceQuality() {
        assertEquals(LockStrength.Strong, LockAdvertisement.strength(lockHit()))
        assertEquals(LockStrength.Weak, LockAdvertisement.strength(beaconHit("0A:00:00:00:00:01")))
        assertNull(LockAdvertisement.strength(otherHit("0A:00:00:00:00:01")))

        // 别的服务 UUID（比如心率服务）不算线索
        assertNull(
            LockAdvertisement.strength(
                ScanHit(
                    "0A:00:00:00:00:01", null, -40,
                    serviceUuids = listOf(UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")),
                ),
            ),
        )
        // 厂商数据不足 2 字节：数据不完整，不算
        assertNull(LockAdvertisement.strength(ScanHit("0A:00:00:00:00:01", null, -40, manufacturerData = byteArrayOf(0x4C))))
    }

    @Test
    fun describeStaysInPlainLanguage() {
        assertEquals("厂家标识", LockAdvertisement.describe(lockHit()))
        assertEquals("普通蓝牙信号", LockAdvertisement.describe(beaconHit("0A:00:00:00:00:01")))

        // 给用户看的字里不该出现技术名词
        val words = listOfNotNull(
            LockAdvertisement.describe(lockHit()),
            LockAdvertisement.describe(beaconHit("0A:00:00:00:00:01")),
        ).joinToString()
        assertFalse(words, words.contains("UUID"))
        assertFalse(words, words.contains("iBeacon"))
    }
}
