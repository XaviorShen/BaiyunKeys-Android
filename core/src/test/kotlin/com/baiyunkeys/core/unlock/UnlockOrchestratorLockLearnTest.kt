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
 * 「门锁识别」档的行为测试（issue #5 的最后一块）。
 *
 * 场景：门禁的 MAC 是按蓝牙名反推的（`00:0X:`），广播里又没有能匹配的名字——
 * MAC 档永远不命中、名字档也命中不了。此时广播里的厂商服务 UUID 是唯一能认出
 * 「这台设备是门锁」的信号（社区实现扫描时都按它过滤，见 [LockAdvertisement]）。
 */
class UnlockOrchestratorLockLearnTest {

    private val key = "00112233445566778899AABBCCDDEEFF"
    private val realMac = "C8:5C:AA:BB:CC:DD"

    /** 广播里带门锁服务 UUID 的设备；默认不带名字——正是认不出来的那种。 */
    private fun lockHit(deviceId: String = realMac, name: String? = null, rssi: Int = -52) =
        ScanHit(deviceId = deviceId, name = name, rssi = rssi, serviceUuids = BleUuids.VENDOR_SERVICES.take(1))

    /**
     * 只发 iBeacon 的门锁：没有服务 UUID，只有 Apple 公司标识的厂商数据。
     * 网页版注释写明「部分门锁待机广播里没有 Service UUID，只有 iBeacon」。
     */
    private fun iBeaconLockHit(deviceId: String = realMac, rssi: Int = -52) = ScanHit(
        deviceId = deviceId,
        name = null,
        rssi = rssi,
        manufacturerData = byteArrayOf(0x4C, 0x00, 0x02, 0x15, 0x01, 0x02, 0x03),
    )

    /** 普通耳机：既没服务 UUID，厂商数据也不是 Apple 的。 */
    private fun earbudHit(deviceId: String) = ScanHit(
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

    private fun rig(
        hits: List<ScanHit>,
        sessionDeviceId: String = realMac,
    ): Rig {
        val adapter = FakeBleAdapter(hits = hits).also {
            it.session = FakeBleSession(deviceId = sessionDeviceId, responder = { listOf(TestFrames.handshakeOk()) })
        }
        val history = FakeHistory()
        val cache = FakePeripheralCache()
        val orchestrator = UnlockOrchestrator(adapter, history, cache)
        return Rig(adapter, history, cache, orchestrator)
    }

    @Test
    fun derivedMacLearnsAddressFromSoleLockAdvertisement() = runTest {
        // 附近只有一台门锁在广播，而且广播里没带名字——MAC 档、名字档全都命中不了
        val r = rig(hits = listOf(lockHit()))

        val result = r.orchestrator.unlock(derivedDoor())

        assertTrue(result.message, result.success)
        // 没有先拿推导 MAC 去直连（00:00:AA:BB:CC:DD 连不上），只连了识别出的门锁
        assertEquals(listOf(realMac), r.adapter.connectedTo)
        // 探路段看到这台门锁就收工（几乎不耗时），但仍要一段不过滤的确认扫描——
        // 过滤器看不到只发 iBeacon 的门锁，「附近只有这一台」不能只凭探路段下结论
        assertEquals(2, r.adapter.scanCalls)
        // 学到的真实地址进了缓存——下次开锁直连，不再看广播
        assertEquals(realMac, r.cache.cached["door_1"])
        assertTrue(r.orchestrator.logs.value.any { it.text.contains("尝试直接连接它") })
    }

    @Test
    fun secondUnlockUsesTheLearnedAddressDirectly() = runTest {
        val r = rig(hits = listOf(lockHit()))
        assertTrue(r.orchestrator.unlock(derivedDoor()).success)

        val second = r.orchestrator.unlock(derivedDoor().copy(cachedPeripheralId = realMac))

        assertTrue(second.message, second.success)
        // 第一次：探路 + 确认两段；第二次：直连学到的地址，一段都没有
        assertEquals(2, r.adapter.scanCalls)
        assertEquals(listOf(realMac, realMac), r.adapter.connectedTo)
    }

    @Test
    fun multipleLocksRefuseInsteadOfGuessing() = runTest {
        val r = rig(hits = listOf(lockHit("C8:5C:AA:BB:CC:DD"), lockHit("C8:5C:11:22:33:44")))

        val result = r.orchestrator.unlock(derivedDoor())

        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("2 台白云门锁"))
        assertTrue(result.message, result.message.contains("无法确定"))
        // 不猜：一台都没连。探路段看到第一台就收工，靠确认段才数出有两台
        assertTrue(r.adapter.connectedTo.isEmpty())
        assertEquals(2, r.adapter.scanCalls)
    }

    @Test
    fun realMacDoorDoesNotLearnFromForeignLock() = runTest {
        // 这条门禁的 MAC 是真实的：广播里那台门锁的地址与它不一致，说明「不是这台门锁」，不该去猜
        val r = rig(hits = listOf(lockHit("C8:5C:11:22:33:44")))

        val result = r.orchestrator.unlock(
            DoorConfig(
                id = "door_1", name = "一号楼大门", mac = realMac, key = key,
                bluetoothName = "BY0AABBCCDD",
            ),
        )

        assertFalse(result.success)
        // 直连真实 MAC 失败（门锁不在广播列表里），扫描认出了门锁但没匹配上——文案要带上门锁计数
        assertTrue(result.message, result.message.contains("其中 1 台是白云门锁"))
        assertTrue(result.message, result.message.contains("没有一台与这条门禁匹配"))
        assertEquals(1, r.adapter.connectedTo.size) // 只有失败的直连，没有第二条连接
        assertEquals(2, r.adapter.scanCalls)
    }

    @Test
    fun filteredScanZeroSeenFallsBackToUnfiltered() = runTest {
        // 广播设备不带服务 UUID（比如门锁待机时只剩别的广播）：过滤段看不见 → 回退不过滤段
        val r = rig(hits = listOf(ScanHit(deviceId = realMac, name = null, rssi = -52)))

        val result = r.orchestrator.unlock(derivedDoor())

        // 回退段看见了这台无名设备，但它不是门锁（没有服务 UUID）→ 不学习，正常失败
        assertFalse(result.success)
        assertEquals(2, r.adapter.scanCalls)
        assertTrue(r.adapter.connectedTo.isEmpty())
        assertTrue(
            r.orchestrator.logs.value.any { it.text.contains("改为不过滤再扫一遍") },
        )
    }

    @Test
    fun twoStageScanKeepsTheFallbackBudgetWhole() = runTest {
        // 附近一台设备都没有：第一段过滤扫描零结果 → 回退第二段也零结果
        val r = rig(hits = emptyList())
        val budgetMs = 10_000L

        val before = testScheduler.currentTime
        val result = r.orchestrator.unlock(derivedDoor(), UnlockOptions(scanTimeoutMs = budgetMs))
        val elapsed = testScheduler.currentTime - before

        assertFalse(result.success)
        assertEquals(2, r.adapter.scanCalls)
        // 第一段只拿一半（5s）；第二段拿完整的用户超时（10s）。最坏总时长 = 1.5×，不是 2×
        val expected = budgetMs / 2 + budgetMs
        assertEquals(expected, elapsed)
    }

    @Test
    fun probeStopsEarlySoTotalStaysNearOneTimeout() = runTest {
        // 门锁在广播、且带着服务 UUID：探路段看到它就收工，不该把探路预算耗完。
        // 这样「探路 + 确认」的总时长 ≈ 一个完整超时，而不是 1.5×。
        val r = rig(hits = listOf(lockHit()))
        val budgetMs = 10_000L

        val before = testScheduler.currentTime
        val result = r.orchestrator.unlock(derivedDoor(), UnlockOptions(scanTimeoutMs = budgetMs))
        val elapsed = testScheduler.currentTime - before

        assertTrue(result.message, result.success)
        assertEquals(2, r.adapter.scanCalls)
        // 探路段在看到第一台的那一刻就收工（假适配器先发数据再 delay，所以它花的时间是 0），
        // 确认段拿满 10s。总时长正好是一个完整超时，不是 1.5×
        assertEquals(budgetMs, elapsed)
    }
    @Test
    fun quickModeDoesNotGuessLocks() = runTest {
        val r = rig(hits = listOf(lockHit()))

        val result = r.orchestrator.unlockAny(listOf(derivedDoor()))

        // 快速模式不启用门锁识别（多门禁时无法对应），照常按候选池匹配失败
        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("其中 1 台是白云门锁"))
        assertTrue(r.adapter.connectedTo.isEmpty())
        assertEquals(2, r.adapter.scanCalls)
    }

    @Test
    fun nameMatchInProbeStageReturnsImmediatelyWithoutConfirmation() = runTest {
        // v1.1.0 的正常路径：门锁带着正确的名字在广播。探路段一眼就认出来了，
        // 不该因为「看见了门锁」就提前收工、再白跑一段确认扫描。
        // （回归：ProbeDone 曾在匹配判定之前抛出，把确定匹配的门锁也丢给确认段）
        val r = rig(hits = listOf(lockHit(name = "BY0AABBCCDD")))
        val budgetMs = 10_000L

        val before = testScheduler.currentTime
        val result = r.orchestrator.unlock(derivedDoor(), UnlockOptions(scanTimeoutMs = budgetMs))
        val elapsed = testScheduler.currentTime - before

        assertTrue(result.message, result.success)
        assertEquals(1, r.adapter.scanCalls)
        assertEquals(listOf(realMac), r.adapter.connectedTo)
        // 探路段看到第一台就命中，几乎不耗时
        assertTrue("耗时 $elapsed ms 应远小于完整预算", elapsed < budgetMs / 2)
    }

    @Test
    fun macMatchInProbeStageAlsoReturnsImmediately() = runTest {
        // 同上，但靠 MAC 精确匹配（门禁 MAC 是真实地址时走的那条路）
        val r = rig(hits = listOf(lockHit()))
        val door = DoorConfig(
            id = "door_1", name = "一号楼大门", mac = realMac, key = key, bluetoothName = "BY0AABBCCDD",
        )
        // 真实 MAC 会先走直连；让直连失败，逼它进扫描
        r.adapter.directUnsupported = setOf(realMac)

        val result = r.orchestrator.unlock(door)

        assertTrue(result.message, result.success)
        assertEquals(1, r.adapter.scanCalls)
    }

    @Test
    fun lockAdvertisementDetectorMatchesVendorUuids() {
        // 判据本身：广告里带已知厂商服务 UUID 的就是门锁
        assertTrue(LockAdvertisement.isLock(lockHit()))
        assertFalse(LockAdvertisement.isLock(ScanHit("11:22:33:44:55:66", "耳机", -40)))
        assertTrue(
            LockAdvertisement.isLock(
                ScanHit("11:22:33:44:55:66", null, -40, serviceUuids = BleUuids.VENDOR_SERVICES.take(1)),
            ),
        )
        // 非厂商的别的服务 UUID（比如心率服务）不算
        assertFalse(
            LockAdvertisement.isLock(
                ScanHit(
                    "11:22:33:44:55:66", null, -40,
                    serviceUuids = listOf(UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")),
                ),
            ),
        )
    }

    @Test
    fun iBeaconOnlyLockIsRecognisedAndLearned() = runTest {
        // 门锁待机时只发 iBeacon：没有服务 UUID，过滤段看不见它 → 回退不过滤段才看见
        val r = rig(hits = listOf(iBeaconLockHit()))

        val result = r.orchestrator.unlock(derivedDoor())

        assertTrue(result.message, result.success)
        assertEquals(listOf(realMac), r.adapter.connectedTo)
        assertEquals(2, r.adapter.scanCalls) // 过滤段零结果 → 回退段
        assertEquals(realMac, r.cache.cached["door_1"])
        assertTrue(r.orchestrator.logs.value.any { it.text.contains("识别依据：iBeacon") })
    }

    @Test
    fun nonAppleManufacturerDataIsNotALock() = runTest {
        // 别的厂商的厂商数据（公司标识 0x1234）不该被当成 iBeacon
        val hit = ScanHit(realMac, null, -52, manufacturerData = byteArrayOf(0x34, 0x12, 0x4C, 0x00))
        assertFalse(LockAdvertisement.isLock(hit))
        assertNull(LockAdvertisement.reason(hit))

        // 公司标识确实是 Apple，但只有 1 个字节：数据不完整，不算
        assertFalse(LockAdvertisement.isLock(ScanHit(realMac, null, -52, manufacturerData = byteArrayOf(0x4C))))
    }

    @Test
    fun earbudWithForeignManufacturerDataIsNeverConnected() = runTest {
        // 耳机有厂商数据但不是 Apple 的：既不被识别为门锁，也不会被连
        val r = rig(hits = listOf(earbudHit("11:22:33:44:55:66")))

        val result = r.orchestrator.unlock(derivedDoor())

        assertFalse(result.success)
        assertTrue(r.adapter.connectedTo.isEmpty())
        assertFalse(result.message.contains("白云门锁"))
    }

    @Test
    fun uuidLockSeenInStage1PlusIBeaconLockLeadsToRejectNotGuess() = runTest {
        // 关键边界：一台带服务 UUID 的门锁（过滤段看得见）+ 一台只发 iBeacon 的门锁（过滤段看不见）。
        // 过滤段看见了前者，所以不回退；此时只「看见」一台，但附近其实有两台门锁——
        // 只连前者等于凭过滤器的盲区做选择。必须拒绝，而不是把前者当成唯一的那台。
        val r = rig(
            hits = listOf(lockHit("C8:5C:11:22:33:44"), iBeaconLockHit(realMac)),
            sessionDeviceId = "C8:5C:11:22:33:44",
        )

        val result = r.orchestrator.unlock(derivedDoor())

        assertFalse(result.success)
        assertTrue("不应凭过滤器盲区去猜，实际文案：${result.message}", result.message.contains("无法确定"))
        assertTrue("一台都不该连，实际连了：${r.adapter.connectedTo}", r.adapter.connectedTo.isEmpty())
    }
}
