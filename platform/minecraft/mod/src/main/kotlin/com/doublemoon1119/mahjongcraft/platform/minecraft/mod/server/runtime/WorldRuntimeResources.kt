package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import org.koin.core.Koin
import org.koin.core.scope.Scope
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 一次開啟存檔需要在清理時釋放的東西：Koin scope、補償清單與清理完成的觀測者。
 *
 * - 從建立 scope 的那一刻起由開啟流程持有，組裝失敗、發布失敗與之後的每一種撤除都經由它清理。
 * - 補償清單：取得當下就需要日後釋放、且不經 stopping 收尾的東西，在取得時登記。補償必須可以從任何執行緒呼叫，
 *   只做失效、取消與關閉，不做需要伺服器主執行緒的工作；正常停止已處理過時再執行也不重複動作。
 * - [release] 只執行一次；每一步各自執行，前一步失敗不阻止後一步。
 *
 * @property koin 用來確認清理後是否仍保留 scope 的 Koin。沒有 scope 時為 null。
 * @property scope 這次開啟的 Koin scope。沒有 scope 時為 null，例如測試直接建立的執行環境。
 */
@MahjongCraftInternalApi
class WorldRuntimeResources(private val koin: Koin?, private val scope: Scope?) {
    /** 清理的記錄器。 */
    private val logger = mahjongCraftLogger(WorldRuntimeResources::class)

    /** 依登記順序的補償。清理時依相反順序執行。 */
    private val compensations = CopyOnWriteArrayList<Pair<String, () -> Unit>>()

    /** 依登記順序的柵欄。每次關閉時依相反順序執行。 */
    private val fences = CopyOnWriteArrayList<Pair<String, () -> Unit>>()

    /** 清理完成的觀測者。 */
    private val observers = CopyOnWriteArrayList<(WorldRuntimeCleanupReport) -> Unit>()

    /** 是否已經開始清理。 */
    private val released = AtomicBoolean(false)

    /** @return 這次開啟的 Koin scope ID。沒有 scope 時為 null。 */
    val scopeId: String? get() = scope?.id

    /** @return 清理是否已經開始。 */
    val isReleased: Boolean get() = released.get()

    /**
     * 登記一個補償。清理開始後登記的補償由登記端立即執行一次，失敗只記錄。
     *
     * @param name 診斷用的名稱。
     * @param action 補償動作。
     */
    fun registerCompensation(name: String, action: () -> Unit) {
        val runNow = synchronized(compensations) {
            if (!released.get()) compensations += name to action
            released.get()
        }
        if (runNow) runCatching(action).onFailure { logger.error("Late world compensation '{}' failed", name, it) }
    }

    /**
     * 登記一個撤除前的柵欄。執行環境每次關閉時，在從發布槽撤除之前依相反順序執行全部柵欄。
     *
     * - 柵欄必須可以從任何執行緒呼叫、冪等，只做失效與取消，並在返回前確立自己的效果。
     * - 柵欄不是只執行一次：每一個關閉呼叫者都自己執行，所以並行的關閉不會在柵欄確立前撤除發布槽。
     *
     * @param name 診斷用的名稱。
     * @param action 柵欄動作。
     */
    fun registerFence(name: String, action: () -> Unit) {
        fences += name to action
    }

    /**
     * 依相反順序執行全部柵欄，各自隔離失敗。失敗連同柵欄名稱記錄，原始例外收集在 [failures]。
     *
     * @param failures 收集失敗的地方。
     */
    internal fun runFences(failures: WorldFailures) {
        fences.reversed().forEach { (name, action) ->
            failures.attempt {
                runCatching(action).onFailure { logger.error("World fence '{}' failed", name, it) }.getOrThrow()
            }
        }
    }

    /**
     * 登記清理完成的觀測者。它只收到純值，不應保存執行環境。
     *
     * 通知在補償與 scope 關閉都嘗試過之後送出，不補發給清理之後才登記的觀測者；觀測者本身的失敗交由外層收集，不在報告中。
     *
     * @param observer 觀測者。
     */
    fun onReleased(observer: (WorldRuntimeCleanupReport) -> Unit) {
        observers += observer
    }

    /**
     * 清理一次：依相反順序執行補償、關閉 scope，再通知觀測者。之後的呼叫不做事。
     *
     * @param removedFromHolder 這次清理是否由它自己從發布槽撤除。
     * @param failures 收集失敗的地方；每一步的失敗都記在這裡，不中斷後面的步驟。
     */
    internal fun release(removedFromHolder: Boolean, failures: WorldFailures) {
        val pending = synchronized(compensations) {
            if (!released.compareAndSet(false, true)) return
            compensations.toList().also { compensations.clear() }
        }
        // 先擷取原始失敗，摘要等資源都回收後才產生：例外的字串方法也可能拋出例外。
        val lifecycle = failures.all
        // 本次清理的失敗另外收集：報告只列這一階段的失敗，即使同一個例外實例先前已記在外層。
        val cleanup = WorldFailures()
        pending.reversed().forEach { (_, action) -> cleanup.attempt(action) }
        scope?.let { cleanup.attempt { it.close() } }
        cleanup.all.forEach(failures::add)
        val report = WorldRuntimeCleanupReport(
            scopeId = scope?.id,
            removedFromHolder = removedFromHolder,
            scopeRetained = scope != null && koin?.getScopeOrNull(scope.id) != null,
            failures = cleanup.all.map(::describe),
            lifecycleFailures = lifecycle.map(::describe),
        )
        observers.forEach { observer -> failures.attempt { observer(report) } }
    }

    /**
     * 產生一個失敗的摘要。例外的字串方法拋出例外時改用類別名稱。
     *
     * @param failure 失敗。
     * @return 摘要。
     */
    private fun describe(failure: Throwable): String = runCatching { failure.toString() }.getOrElse { failure.javaClass.name }

    /** 不帶 scope 的資源，供不經開啟流程建立的執行環境使用。 */
    companion object {
        /** @return 沒有 scope、只有補償清單的資源。 */
        fun unmanaged(): WorldRuntimeResources = WorldRuntimeResources(koin = null, scope = null)
    }
}
