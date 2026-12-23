package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import org.slf4j.Logger
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

/**
 * 呼叫選用模組的程式。對方出錯，或更新後移除或改掉我們用到的類別或方法時，只停用這項整合，遊戲照常運作。
 *
 * - 第一次遇到 [LinkageError] 或一般例外時記錄一次，之後不再呼叫對方，一律回傳替代值。
 * - 協程取消與其他嚴重錯誤（例如記憶體不足）照常拋出。
 * - 停用後需要收尾的整合以 [isDisabled] 判斷，並以 [cleanUp] 執行收尾。
 *
 * @property integration 記錄中顯示的整合名稱，每項整合不同。
 * @property logger 記錄停用原因。
 * @property version 查詢對方已安裝的版本，停用時寫進記錄。查不到時為 null。
 */
class OptionalModCalls(
    val integration: String,
    private val logger: Logger,
    private val version: () -> String?,
) {
    /** 是否已停用。對方的程式可能從不同執行緒呼叫，只有第一次停用會記錄。 */
    private val disabled = AtomicBoolean(false)

    /** 收尾是否已經出錯過。只有第一次出錯會記錄。 */
    private val cleanUpFailed = AtomicBoolean(false)

    /** 整合是否已經停用。停用後到遊戲結束都不會恢復。 */
    val isDisabled: Boolean get() = disabled.get()

    init {
        instances[integration] = this
    }

    /**
     * 呼叫對方的程式。
     *
     * @param T 結果的型別。
     * @param fallback 整合已停用時的替代值。
     * @param action 對方的類別須放在另一個類別中使用，沒有安裝對方時才不會載入。
     * @return [action] 的結果，或整合已停用時的 [fallback]。
     */
    fun <T> call(fallback: T, action: () -> T): T {
        if (isDisabled) return fallback
        return try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: LinkageError) {
            disable("the installed version is not compatible", error)
            fallback
        } catch (failure: Exception) {
            disable("it failed", failure)
            fallback
        }
    }

    /**
     * 執行收尾，例如讓實體離開座位。整合停用後仍會執行；出錯時只記錄第一次，遊戲照常運作。
     *
     * @param action 收尾的程式，可以重複執行。
     */
    fun cleanUp(action: () -> Unit) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: LinkageError) {
            reportCleanUp(error)
        } catch (failure: Exception) {
            reportCleanUp(failure)
        }
    }

    /**
     * 記錄第一次收尾失敗。
     *
     * @param cause 拋出的錯誤。
     */
    private fun reportCleanUp(cause: Throwable) {
        if (cleanUpFailed.compareAndSet(false, true)) logger.error("Cleaning up after the integration with {} failed", integration, cause)
    }

    /**
     * 停用整合並記錄原因。
     *
     * @param reason 停用的原因。
     * @param cause 對方的程式拋出的錯誤。
     */
    private fun disable(reason: String, cause: Throwable) {
        if (!disabled.compareAndSet(false, true)) return
        val installed = runCatching(version).getOrNull() ?: "unknown"
        logger.error("Disabled the integration with {} (installed version {}): {}. The game continues without it", integration, installed, reason, cause)
    }

    /** 查詢已建立的整合。 */
    companion object {
        /** 已建立的整合，以名稱查詢。 */
        private val instances = ConcurrentHashMap<String, OptionalModCalls>()

        /** @return 目前已停用的整合名稱。 */
        fun disabledIntegrations(): Set<String> = instances.values.filter(OptionalModCalls::isDisabled).map(OptionalModCalls::integration).toSet()

        /**
         * 以名稱查詢整合。
         *
         * @param integration 整合名稱。
         * @return 整合的呼叫入口。還沒有建立時為 null。
         */
        fun find(integration: String): OptionalModCalls? = instances[integration]
    }
}
