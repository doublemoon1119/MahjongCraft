package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import net.minecraft.server.MinecraftServer
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * 目前開啟的存檔的 [WorldRuntime]。整個遊戲程序共用一個。
 *
 * - 入口一律以手上的伺服器呼叫 [find]。目前一次只會開一個存檔，[find] 回傳目前的那一個，不比對伺服器。
 * - 生命週期事件以 [findOwnedBy] 找出這個伺服器自己的執行環境；舊伺服器晚到的事件找不到所有者。
 * - 只有開啟流程會發布，只有執行環境的清理與開啟前的殘留撤除會撤除。
 */
@OptIn(ExperimentalAtomicApi::class)
@MahjongCraftInternalApi
class WorldRuntimeHolder {
    /** 目前的執行環境。沒有開啟存檔時為 null。 */
    private val current = AtomicReference<WorldRuntime?>(null)

    /**
     * 取得目前發布的執行環境。目前一次只開一個存檔，傳入的伺服器不參與比對。
     *
     * @param server 入口手上的伺服器。
     * @return 目前的執行環境；沒有開啟存檔時為 null。
     */
    @Suppress("UNUSED_PARAMETER") // 目前一次只會開一個存檔；參數保留給依來源查找。
    fun find(server: MinecraftServer): WorldRuntime? = current.load()

    /**
     * 取得屬於這個伺服器實例的執行環境。
     *
     * @param server 生命週期事件的伺服器。
     * @return 目前發布的執行環境正是這個伺服器開啟的時候回傳它；否則為 null。
     */
    fun findOwnedBy(server: MinecraftServer): WorldRuntime? = current.load()?.takeIf { it.server === server }

    /**
     * 發布組裝完成的執行環境。已有發布中的執行環境時拋出 [IllegalStateException]，原值不變。
     *
     * @param runtime 組裝完成的執行環境。
     */
    fun publish(runtime: WorldRuntime) {
        check(current.compareAndSet(null, runtime)) { "Another world runtime is still published" }
    }

    /**
     * 只在目前仍是 [runtime] 時撤除它，不會撤除之後發布的執行環境。
     *
     * @param runtime 要撤除的執行環境。
     * @return 撤除成功時為 `true`。
     */
    fun clear(runtime: WorldRuntime): Boolean = current.compareAndSet(runtime, null)
}
