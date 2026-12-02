@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import kotlin.uuid.Uuid

/** 將單一玩家的本局自動操作權威快照送往其目前連線。玩家不在線時安全略過。 */
interface AutomaticControlSnapshotSender {
    /**
     * 依目前權威對局建立並送出 [playerId] 自己的快照。玩家已不屬於這個對局、對局已不存在或玩家不在線時不送。
     *
     * @param gameId 權威對局 UUID。
     * @param playerId 接收快照的玩家 UUID。
     */
    suspend fun send(gameId: Uuid, playerId: Uuid)

    /**
     * 清除 [playerId] 客戶端保存的本局自動操作狀態。
     *
     * @param playerId 要清除狀態的玩家 UUID。
     */
    fun clear(playerId: Uuid)

    /**
     * 與 [send] 相同，但只送回原請求的連線：送出前在主執行緒重驗連線、離線或存檔不再就緒時不送。
     *
     * @param reply 原請求的回覆對象。
     * @param gameId 權威對局 UUID。
     */
    suspend fun sendTo(reply: PlayerReplyTarget, gameId: Uuid)

    /**
     * 只對原請求的連線送出清除。與 [send] 無關的獨立操作：送出當下在主執行緒以權威狀態判斷，玩家是任何對局的桌上玩家時不送，
     * 避免舊的清除抹掉新對局的設定或待確認操作。
     *
     * @param reply 原請求的回覆對象。
     */
    suspend fun clearFor(reply: PlayerReplyTarget)
}
