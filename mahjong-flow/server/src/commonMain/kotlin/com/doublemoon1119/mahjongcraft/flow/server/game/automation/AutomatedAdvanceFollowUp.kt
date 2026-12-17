package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import kotlin.uuid.Uuid

/** 每次自動推進完成後的流程檢查，例如替真人玩家自動摸牌。 */
fun interface AutomatedAdvanceFollowUp {
    /**
     * 推進 [gameId] 後執行流程後續檢查。只處理 [matchId] 這一場：場地已換成另一場時不做任何事，留給那一場自己的推進。
     *
     * 可能因遊戲推進被擋下而重新執行，每次都要從新的讀取判斷。
     *
     * @param gameId 剛推進的遊戲。
     * @param matchId 這一輪推進的場次。
     * @return 是否改變了遊戲。改變時 [AutomatedAdvanceManager] 會再推進一輪。
     */
    suspend fun afterAdvance(gameId: Uuid, matchId: Uuid): Boolean
}
