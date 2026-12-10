package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner.StopStep
import org.koin.core.scope.Scope
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.reflect.KClass

/**
 * 組裝一次開啟存檔期間，向這次存檔的容器取物件的受限入口。
 *
 * - 只在組裝期間有效；組裝結束後再取物件時拋出 [IllegalStateException]。
 * - 取得的物件屬於這次開啟的存檔，使用者自行保存需要的物件，執行時不再取。
 *
 * @property scope 這次開啟的 Koin scope。
 * @property stopSteps 這次開啟附加的關服收尾步驟。
 */
@MahjongCraftInternalApi
class WorldAssembly internal constructor(
    private val scope: Scope,
    private val stopSteps: WorldStopSteps,
) {
    /** 是否已經結束組裝。 */
    private val closed = AtomicBoolean(false)

    /**
     * 取得這次存檔的物件。
     *
     * @param T 物件型別。
     * @param type 物件型別。
     * @return 這次存檔的物件。
     * @throws IllegalStateException 組裝已經結束時拋出。
     */
    fun <T : Any> get(type: KClass<T>): T {
        check(!closed.get()) { "The world assembly has finished; keep the objects taken during assembly instead" }
        return scope.get(type)
    }

    /**
     * 附加這次存檔的關服收尾步驟。
     *
     * - stopping 時主執行緒派送器已綁定伺服器（started 已設定伺服器）才執行，本體先在伺服器主執行緒依序執行 [steps]，
     *   再做自己的收尾。這時本體的停止流程還沒開始，但 started 可能只啟動了部分服務；等待期間主執行緒持續處理排入的協程工作。
     * - 執行 [steps] 時應用作用域已經關閉准入（見 [WorldRuntime.registerStoppingFence]），新啟動的工作不執行；
     *   必須做完的收尾在步驟自己的協程內完成。
     * - [steps] 共用自己的時限，逾時時取消，記錄並跳過剩下的步驟，不佔用本體收尾的時限。步驟返回不代表它啟動的工作已經結束。
     * - 工具在世界中的權威寫入應在應用作用域執行，由本體等待；其他自行執行的寫入者以 [WorldRuntime.registerStoppingFence] 要求停下，
     *   取消只是盡力而為。
     *   漏掉的寫入在權威寫入結束之後一律失敗。
     * - [finalSteps] 在權威寫入被擋下之後（正常結束，或等待被中斷時只擋下寫入）、本體清除 session 狀態之前依序執行，
     *   每一步各自計時，前一步逾時也照樣執行下一步。它們只做清理：這時對世界權威狀態的寫入一律失敗。
     * - 逾時取消後，以一段寬限等被取消的工作收尾；等待期間處理的排入工作若卡住，實際可能更久。
     * - 步驟丟出 [Exception] 或自己丟出取消時只記錄，其餘步驟照常執行。
     * - 主執行緒派送器沒有綁定伺服器時不執行這些步驟；組裝時登記的補償照常處理清理。
     *
     * @param steps 一般步驟。
     * @param finalSteps 最後步驟。
     * @throws IllegalStateException 組裝已經結束時拋出。
     */
    fun registerStopSteps(steps: List<StopStep>, finalSteps: List<StopStep> = emptyList()) {
        check(!closed.get()) { "The world assembly has finished; register stop steps during assembly" }
        stopSteps.add(steps, finalSteps)
    }

    /** 結束組裝，之後的 [get] 與 [registerStopSteps] 拋出例外。 */
    internal fun close() {
        closed.set(true)
    }
}

/**
 * 取得這次存檔的物件。
 *
 * @param T 物件型別。
 * @return 這次存檔的物件。
 * @throws IllegalStateException 組裝已經結束時拋出。
 */
@MahjongCraftInternalApi
inline fun <reified T : Any> WorldAssembly.get(): T = get(T::class)
