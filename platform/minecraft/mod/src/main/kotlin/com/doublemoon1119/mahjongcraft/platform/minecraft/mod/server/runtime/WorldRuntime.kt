package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import net.minecraft.server.MinecraftServer
import java.util.concurrent.ConcurrentHashMap

/**
 * 一次開啟存檔的伺服器端執行環境。存檔包含它的所有維度。
 *
 * - 在伺服器建立維度之前建立，入口在執行時經由 [WorldRuntimeHolder] 取得它，再取用它的服務。
 * - 事件與封包的處理登記在這裡，不直接向載入器註冊。
 *
 * @property server 這次開啟的伺服器。
 * @property services 本體入口需要的伺服器端服務，開啟時一次建立；入口只使用它，不在執行時向 Koin 取物件。
 * @property resources 清理時要釋放的 Koin scope、補償清單與清理完成的觀測者。
 * @property events 這個存檔的伺服器事件登記。
 * @property packets 這個存檔的客戶端→伺服器封包處理。
 */
@MahjongCraftInternalApi
class WorldRuntime(
    val server: MinecraftServer,
    val services: WorldEntryServices,
    val resources: WorldRuntimeResources = WorldRuntimeResources.unmanaged(),
    val events: WorldServerEvents = WorldServerEvents(),
    val packets: WorldPacketHandlers = WorldPacketHandlers(),
) {
    /** 組裝時附加的關服收尾步驟。 */
    internal val stopSteps = WorldStopSteps()

    /** 生命週期事件的轉送狀態。只由 [WorldEventRouter] 在伺服器主執行緒讀寫。 */
    internal val lifecycle = WorldLifecycleState()

    /** 目前的准入階段。只由生命週期轉送與清理在伺服器主執行緒推進，不會倒退；任何執行緒都可以讀。 */
    @Volatile
    var admission: WorldAdmission = WorldAdmission.EARLY
        private set

    /**
     * 這次開啟的權威資料是否已成功載入。started 內權威狀態接上成功時設為 `true`，之後不再改變，停止期間也保留。
     *
     * 停止期間的資料狀態會被清空，清空後「沒有錯誤」不代表資料可用，所以停止期間的判斷改看這個值：載入失敗或尚未載入時為 `false`。
     */
    @Volatile
    var authorityLoaded: Boolean = false
        private set

    /** 記下這次開啟的權威資料已成功載入。只在 started 內呼叫一次。 */
    internal fun markAuthorityLoaded() {
        authorityLoaded = true
    }

    /**
     * 判斷目前的准入階段是否收到某種入口。每次呼叫都重新讀取階段。
     *
     * @param kind 入口的種類。
     * @return 收到時為 `true`。
     */
    fun admits(kind: WorldEntryKind): Boolean = admission.admits(kind)

    /**
     * 推進准入階段。只往後推進；目標在目前階段之前或相同時不變。
     *
     * @param next 要推進到的階段。
     */
    internal fun advanceAdmission(next: WorldAdmission) {
        if (next > admission) admission = next
    }

    /**
     * 清理這次開啟：先封閉准入，執行 [resources] 的柵欄，再從 [holder] 撤除自己，最後釋放 [resources]。
     *
     * - 准入一律先設為 [WorldAdmission.CLEANED]，不論 [holder] 是否已換成別的執行環境、這次呼叫是否重入。
     * - 每次呼叫都在撤除前執行全部柵欄，見 [WorldRuntimeResources.registerFence]。
     * - 每次呼叫都撤除：已清理的執行環境仍在 [holder] 時也撤除，不會一直佔著發布槽。已被取代時不撤除別人。
     * - [resources] 只釋放一次；之後的呼叫只執行柵欄與撤除。
     *
     * @param holder 發布槽。
     * @param failures 收集失敗的地方；每一步的失敗都記在這裡，不中斷後面的步驟。
     */
    internal fun close(holder: WorldRuntimeHolder, failures: WorldFailures) {
        advanceAdmission(WorldAdmission.CLEANED)
        resources.runFences(failures)
        var removed = false
        failures.attempt { removed = holder.clear(this) }
        if (resources.isReleased) return
        lifecycle.phase = WorldLifecyclePhase.CLEANED
        resources.release(removedFromHolder = removed, failures = failures)
    }

    /** 開發工具等附加的服務組。 */
    private val attachments = ConcurrentHashMap<WorldRuntimeAttachmentKey<*>, Any>()

    /**
     * 附加一組服務。同一個鍵只能附加一次。
     *
     * @param T 服務組型別。
     * @param key 服務組的鍵。
     * @param value 服務組。
     */
    fun <T : Any> attach(key: WorldRuntimeAttachmentKey<T>, value: T) {
        check(attachments.putIfAbsent(key, value) == null) { "$key is already attached to this world" }
    }

    /**
     * 取得附加的服務組。
     *
     * @param T 服務組型別。
     * @param key 服務組的鍵。
     * @return 附加的服務組；沒有附加時為 null。
     */
    fun <T : Any> attachment(key: WorldRuntimeAttachmentKey<T>): T? {
        @Suppress("UNCHECKED_CAST") // attach 以同一個鍵的型別放入。
        return attachments[key] as T?
    }
}

/** 生命週期事件的轉送階段，依序推進。 */
internal enum class WorldLifecyclePhase {
    /** 還沒有轉送任何生命週期事件。 */
    NOT_STARTED,

    /** 正在轉送 started。 */
    STARTED_SENDING,

    /** started 已轉送。 */
    STARTED_SENT,

    /** 正在轉送 stopping。 */
    STOPPING_SENDING,

    /** stopping 已轉送。 */
    STOPPING_SENT,

    /** 正在轉送 stopped。 */
    STOPPED_SENDING,

    /** 已清理。 */
    CLEANED,
}

/**
 * 一次開啟存檔的生命週期轉送狀態。只在伺服器主執行緒使用；監聽器內同步重入時由 [WorldEventRouter] 依這些欄位決定處理。
 *
 * @property phase 目前的轉送階段。
 * @property startedReceived 是否曾開始轉送 started。
 * @property pendingStop started 轉送途中收到的停止通知，started 轉送完才處理。
 * @property pendingStopped 尚未處理的 stopped。
 * @property depth 目前巢狀的外層分派數。
 * @property failures 最外層分派共用的失敗收集。沒有分派進行中時為 null。
 */
internal class WorldLifecycleState(
    var phase: WorldLifecyclePhase = WorldLifecyclePhase.NOT_STARTED,
    var startedReceived: Boolean = false,
    var pendingStop: Boolean = false,
    var pendingStopped: Boolean = false,
    var depth: Int = 0,
    var failures: WorldFailures? = null,
)
