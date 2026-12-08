package com.baiyunkeys.core.unlock

import com.baiyunkeys.core.protocol.BleUuids
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 蓝牙适配器状态（对齐 `CBManagerState`）。 */
enum class BleState {
    Unknown,
    Resetting,
    Unsupported,
    Unauthorized,
    PoweredOff,
    PoweredOn,
    ;

    val isReady: Boolean get() = this == PoweredOn
}

/**
 * 扫描时的过滤条件。
 *
 * - [serviceUuids]：只收广播里带这些服务 UUID 的设备。前台用来把范围收窄到本系列的门锁。
 * - [deviceAddress]：只收这个蓝牙地址的设备。门禁填的是**真实 MAC** 时用它最准，
 *   而且比服务过滤更省电——筛选在系统/驱动层就完成了。
 *
 * 两者都空表示不过滤（[None]）。
 */
data class ScanFilter(
    val serviceUuids: List<UUID> = emptyList(),
    val deviceAddress: String? = null,
) {
    val isEmpty: Boolean get() = serviceUuids.isEmpty() && deviceAddress.isNullOrBlank()

    companion object {
        val None = ScanFilter()
    }
}

/**
 * 一次扫描命中。
 *
 * Android 的 [deviceId] 就是 `BluetoothDevice.address`（MAC），这是相对 iOS 的结构性优势：
 * 可以先用 MAC 精确匹配，匹配不到再看蓝牙名 / 厂商数据。
 *
 * [serviceUuids] 是广播里声明的服务 UUID（可能为空）：
 * 白云门禁的广播普遍带本系列专用的厂商服务 UUID（见 [BleUuids.VENDOR_SERVICES]），
 * 拿它就能在不知道地址、没有名字的情况下认出「这台设备是门锁」——
 * 社区的几个实现（SafeBaiyun / RinkTika / 微信小程序版 / 网页版）扫描时都按这些 UUID 过滤。
 */
data class ScanHit(
    val deviceId: String,
    val name: String?,
    val rssi: Int,
    val manufacturerData: ByteArray? = null,
    val serviceUuids: List<UUID> = emptyList(),
) {
    // data class + ByteArray：手写 equals/hashCode，避免数组引用比较
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScanHit) return false
        return deviceId == other.deviceId &&
            name == other.name &&
            rssi == other.rssi &&
            serviceUuids == other.serviceUuids &&
            (manufacturerData?.contentEquals(other.manufacturerData)
                ?: (other.manufacturerData == null))
    }

    override fun hashCode(): Int {
        var result = deviceId.hashCode()
        result = 31 * result + (name?.hashCode() ?: 0)
        result = 31 * result + rssi
        result = 31 * result + serviceUuids.hashCode()
        result = 31 * result + (manufacturerData?.contentHashCode() ?: 0)
        return result
    }
}

/** 找到的可用服务：同一服务里同时具备可读 + 可写特征，附带可订阅的通知特征。 */
data class BleService(
    val uuid: UUID,
    val readUuid: UUID,
    val writeUuid: UUID,
    val notifyUuids: List<UUID>,
    /** 写特征是否支持「有响应写」。false 时走 writeWithoutResponse。 */
    val writeWithResponse: Boolean,
)

/** 服务发现结果：要区分「没有服务」（可重试）和「有服务但没有读写特征」（协议层失败）。 */
sealed interface ServiceDiscovery {
    data class Found(val service: BleService) : ServiceDiscovery
    data object NoServices : ServiceDiscovery
    data object NoReadWriteCharacteristics : ServiceDiscovery
}

interface BleSession : AutoCloseable {
    val deviceId: String

    /**
     * 连接是否已被对端或系统断开。
     *
     * 门锁开完门常常**主动挂断**（Android 的 GATT 状态 19：`STATUS_CONN_TERMINATE_PEER_USER`），
     * 挂断之后不会再送回执。没有这个信号时，编排器只能死等到回执超时，然后把
     * 「门其实已经开了」误判成可重试失败——自动重试会把门再开一次。
     *
     * 默认 `false`：不支持观测的实现不必修改。
     */
    val dropped: Boolean get() = false

    suspend fun findService(): ServiceDiscovery

    /** 订阅通知特征；回调可能来自 BLE 线程，实现方负责切主线程或线程安全。 */
    suspend fun subscribe(uuid: UUID, onValue: (ByteArray) -> Unit)

    suspend fun read(uuid: UUID): ByteArray

    suspend fun write(uuid: UUID, data: ByteArray)
}

/**
 * 蓝牙适配器抽象。core 层不 import 任何 `android.*`，真实现放在 `app/ble/BleAdapterImpl.kt`，
 * 测试里换成 [FakeBleAdapter]（见 core 测试）。
 */
interface BleAdapter {

    val state: StateFlow<BleState>

    /**
     * 扫描附近的设备。
     *
     * @param filter 服务 UUID 过滤；前台传 [ScanFilter.None]，靠名字 / MAC 匹配
     * @param allowDuplicates 是否重复回调同一设备（蓝牙扫描面板需要，开锁流程不需要）
     */
    fun scan(filter: ScanFilter = ScanFilter.None, allowDuplicates: Boolean = false): Flow<ScanHit>

    /** 连接设备；[deviceId] 在 Android 上是 MAC。失败时抛异常。 */
    suspend fun connect(deviceId: String, timeoutMs: Long): BleSession
}
