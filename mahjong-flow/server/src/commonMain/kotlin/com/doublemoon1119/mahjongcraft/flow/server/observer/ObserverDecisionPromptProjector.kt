package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionPrompt
import kotlin.uuid.Uuid

/**
 * 依對局內容產生一位玩家的決策提示。
 *
 * 由平台層實作，因為提示的內容與格式屬於平台的呈現。結果只取決於傳入的對局、玩家與決策：同一組輸入一定得到相等的提示。
 */
fun interface ObserverDecisionPromptProjector {
    /**
     * 產生決策提示。
     *
     * @param game 投影時讀到的對局。
     * @param playerId 做決策的玩家。
     * @param decision 對局正在等這位玩家做的決策。
     * @return 決策提示。平台不提供提示時為 `null`。
     */
    fun project(game: Game, playerId: Uuid, decision: PlayerDecisionIdentity): ObserverDecisionPrompt?
}
