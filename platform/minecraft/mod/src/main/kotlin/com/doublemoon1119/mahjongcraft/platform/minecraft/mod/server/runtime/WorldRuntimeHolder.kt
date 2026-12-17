package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.OpenWorlds
import net.minecraft.server.MinecraftServer
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * 目前開啟的存檔的 [WorldRuntime]。整個遊戲程序共用一個，一次只發布一個。
 *
 * 三種查找各有用途：
 * - [find]：一般入口（事件、封包、指令、方塊、實體、座位、除錯與自動測試的一般操作）。只在目前的執行環境屬於這個伺服器實例、
 *   而且它的 [WorldAdmission] 收到這種入口時回傳；舊伺服器晚到的入口與不在允許階段的入口都找不到。
 * - [findOwnedBy]：生命週期轉送、清理與診斷。只比對伺服器實例，不看階段，停止期間仍找得到原所有者。
 * - [currentForOpening]：只給開啟流程撤除殘留，不比對伺服器、不看階段。
 *
 * 只有開啟流程會發布，只有執行環境的清理與開啟前的殘留撤除會撤除。
 */
@OptIn(ExperimentalAtomicApi::class)
@MahjongCraftPlatformApi
class WorldRuntimeHolder : OpenWorlds {
    /** 目前的執行環境。沒有開啟存檔時為 null。 */
    private val current = AtomicReference<WorldRuntime?>(null)

    /**
     * 取得一般入口所屬的執行環境。可從任何執行緒呼叫；結果只是當下的快照，在伺服器主執行緒實際處理前要再查一次。
     *
     * @param server 入口的伺服器。
     * @param kind 入口的種類。
     * @return 目前的執行環境屬於 [server] 而且收到 [kind] 時回傳它；否則為 null。
     */
    override fun find(server: MinecraftServer, kind: WorldEntryKind): WorldRuntime? = findOwnedBy(server)?.takeIf { it.admits(kind) }

    /**
     * 取得屬於這個伺服器實例的執行環境，不看准入階段。
     *
     * @param server 生命週期事件、清理或診斷的伺服器。
     * @return 目前發布的執行環境正是這個伺服器開啟的時候回傳它；否則為 null。
     */
    override fun findOwnedBy(server: MinecraftServer): WorldRuntime? = current.load()?.takeIf { it.server === server }

    /**
     * 取得目前發布的執行環境，不比對伺服器、不看階段。只給開啟流程撤除上一次的殘留。
     *
     * @return 目前的執行環境；沒有開啟存檔時為 null。
     */
    internal fun currentForOpening(): WorldRuntime? = current.load()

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
