package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.OpenWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldPacketHandlers
import net.minecraft.server.MinecraftServer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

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
@MahjongCraftPlatformApi
class WorldRuntime(
    override val server: MinecraftServer,
    val services: WorldEntryServices,
    val resources: WorldRuntimeResources = WorldRuntimeResources.unmanaged(),
    val events: WorldServerEvents = WorldServerEvents(),
    override val packets: WorldPacketHandlers = WorldPacketHandlers(),
) : OpenWorld {
    /** 停止柵欄失敗的記錄器。 */
    private val logger = mahjongCraftLogger(WorldRuntime::class)

    /** 組裝時附加的關服收尾步驟。 */
    internal val stopSteps = WorldStopSteps()

    /** 生命週期事件的轉送狀態。只由 [WorldEventRouter] 在伺服器主執行緒讀寫。 */
    internal val lifecycle = WorldLifecycleState()

    /** 目前的准入階段。只由 [advanceAdmission] 推進，不會倒退；任何執行緒都可以讀。 */
    @Volatile
    override var admission: WorldAdmission = WorldAdmission.EARLY
        private set

    /** 保護准入推進與停止柵欄的鎖。 */
    private val admissionLock = ReentrantLock()

    /** 正在等待准入鎖的執行緒數。只是當下的估計，用於診斷與測試確認並行的呼叫已在鎖前等待。 */
    internal val admissionLockWaiters: Int
        get() = admissionLock.queueLength

    /** 依登記順序的停止柵欄，第一次進入停止時執行一次。由 [admissionLock] 保護。 */
    private val stoppingFences = mutableListOf<Pair<String, () -> Unit>>()

    /** 停止柵欄是否已經執行過。由 [admissionLock] 保護。 */
    private var stoppingFenced = false

    /** 目前的執行緒是否正在執行這個執行環境的停止柵欄，包含柵欄確立之後才登記、在登記端執行的柵欄。 */
    private val fencingOnThisThread: ThreadLocal<Boolean> = ThreadLocal.withInitial { false }

    /** 停止柵欄是否有失敗。有失敗時，關服不把應用工作的等待當成已確認全部結束。 */
    @Volatile
    var stoppingFenceFailed: Boolean = false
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
    override fun admits(kind: WorldEntryKind): Boolean = admission.admits(kind)

    /**
     * 登記一個停止柵欄。第一次進入 [WorldAdmission.STOPPING] 或之後的階段時，在新階段對外可見之前依登記順序執行一次。
     * 與 [WorldRuntimeResources.registerFence] 不同：那些柵欄每次關閉都執行，這裡的只執行一次。
     *
     * - 柵欄只能設定旗標與要求取消：不轉送生命週期事件、不處理排入的工作、不等待，也不關閉執行環境。
     * - 第一次執行時持有這個執行環境的准入鎖，同時關閉或推進准入的其他執行緒等它結束。所以柵欄只能取得不會在等待准入時被持有的鎖，
     *   也不在持有這種鎖時要求取消；登記端也不在持有柵欄會取得的鎖時登記。
     * - 柵欄可能在任何執行緒執行，例如被取代或組裝失敗的執行環境直接關閉時。
     * - 柵欄已經執行過之後才登記的，在登記端立即執行一次，不持有准入鎖。它的效果只是盡力而為：關服流程可能已經開始等待。
     * - 在柵欄內（包含立即執行的柵欄）登記柵欄或推進准入違反約定，丟出 [IllegalStateException]，記為柵欄失敗；
     *   所以柵欄內的關閉在改變准入之前就失敗，不撤除、不釋放任何東西。
     * - 失敗只記錄並記在 [stoppingFenceFailed]，其餘柵欄照常執行。
     *
     * @param name 診斷用的名稱。
     * @param action 柵欄動作。
     */
    fun registerStoppingFence(name: String, action: () -> Unit) {
        checkNotFencing()
        val runNow = admissionLock.withLock {
            if (!stoppingFenced) stoppingFences += name to action
            stoppingFenced
        }
        if (runNow) runStoppingFence(name, action)
    }

    /**
     * 推進准入階段。只往後推進；目標在目前階段之前或相同時不變。可從任何執行緒呼叫。
     *
     * 第一次推進到 [WorldAdmission.STOPPING] 或之後的階段時，先執行全部停止柵欄（見 [registerStoppingFence]），才讓新階段對外可見；
     * 同時呼叫的其他執行緒等到柵欄確立後才繼續。
     *
     * @param next 要推進到的階段。
     */
    internal fun advanceAdmission(next: WorldAdmission) {
        checkNotFencing()
        admissionLock.withLock {
            if (next >= WorldAdmission.STOPPING && !stoppingFenced) {
                try {
                    stoppingFences.forEach { (name, action) -> runStoppingFence(name, action) }
                } finally {
                    stoppingFenced = true
                    stoppingFences.clear()
                }
            }
            if (next > admission) admission = next
        }
    }

    /** 由正在執行停止柵欄的執行緒再次登記或推進准入時，記為柵欄失敗並丟出例外。 */
    private fun checkNotFencing() {
        if (fencingOnThisThread.get()) {
            stoppingFenceFailed = true
            throw IllegalStateException("A stopping fence must not register fences or advance admission")
        }
    }

    /**
     * 執行一個停止柵欄，期間標記目前的執行緒正在執行柵欄；失敗只記錄並記在 [stoppingFenceFailed]。
     *
     * @param name 診斷用的名稱。
     * @param action 柵欄動作。
     */
    private fun runStoppingFence(name: String, action: () -> Unit) {
        fencingOnThisThread.set(true)
        try {
            runCatching(action).onFailure { failure ->
                stoppingFenceFailed = true
                logger.error("Stopping fence '{}' failed", name, failure)
            }
        } finally {
            fencingOnThisThread.set(false)
        }
    }

    /**
     * 清理這次開啟：先封閉准入（第一次時先執行停止柵欄，見 [registerStoppingFence]），執行 [resources] 的柵欄，
     * 再從 [holder] 撤除自己，最後釋放 [resources]。
     *
     * - 准入一律先設為 [WorldAdmission.CLEANED]，不論 [holder] 是否已換成別的執行環境、這次呼叫是否重入。
     *   例外是在停止柵欄內呼叫：違反約定，丟出 [IllegalStateException]，不做任何事。
     * - 每次呼叫都在撤除前執行全部柵欄，見 [WorldRuntimeResources.registerFence]。
     * - 每次呼叫都撤除：已清理的執行環境仍在 [holder] 時也撤除，不會一直佔著發布槽。已被取代時不撤除別人。
     * - [resources] 只釋放一次；之後的呼叫只執行柵欄與撤除。
     *
     * @param holder 發布槽。
     * @param failures 收集 [resources] 的柵欄、撤除與釋放的失敗；每一步的失敗都記在這裡，不中斷後面的步驟。
     *   停止柵欄的失敗不在這裡，記在 [stoppingFenceFailed]。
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
