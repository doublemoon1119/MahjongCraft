package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.get
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import kotlinx.coroutines.CoroutineDispatcher
import net.minecraft.server.level.ServerPlayer

/**
 * 一個存檔的延後回覆閘門：判斷這個存檔是否仍可送出請求的結果，並為請求建立 [PlayerReplyTarget]。
 *
 * 存檔的服務在組裝時建立，執行環境在組裝完成後才綁定；閘門在送出當下才讀取綁定的執行環境，所以服務可以在建構時取得它。
 *
 * @property source 這次開啟的 scope 來源物件，組裝完成後綁定執行環境。
 * @property holder 找出開啟中存檔的 [OpenWorlds]。
 * @property dispatchers 提供伺服器主執行緒的 dispatcher；背景工作送出結果前切到主執行緒重驗。
 */
@MahjongCraftPlatformApi
class WorldReplyGate(
    private val source: WorldScopeSource,
    private val holder: OpenWorlds,
    private val dispatchers: CoroutineDispatchers,
) : WorldOpenCheck {
    /** 伺服器主執行緒的 dispatcher。 */
    internal val mainDispatcher: CoroutineDispatcher get() = dispatchers.main

    /**
     * 判斷這個存檔是否仍可送出請求的結果：已綁定執行環境、它就緒，而且仍是這個伺服器目前發布的那一個。
     *
     * @return 可以送出時為 `true`。
     */
    override fun isOpen(): Boolean {
        val runtime = source.runtime ?: return false
        return holder.find(runtime.server, WorldEntryKind.BUSINESS) === runtime
    }

    /**
     * 為一個請求建立回覆對象，綁定請求者目前的連線。必須在伺服器主執行緒、收到請求的當下呼叫。
     *
     * @param player 送出請求的玩家（重驗過的目前玩家）。
     * @return 回覆對象。
     */
    fun replyTo(player: ServerPlayer): PlayerReplyTarget = PlayerReplyTarget(gate = this, server = player.gameServer, listener = player.connection)
}
