package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import kotlin.uuid.Uuid

/**
 * [AiTurnDriver.capture] 備齊的一次 AI 決策。只持有擷取時的資料與固定引用，算出命令不需要再讀權威狀態。
 */
sealed interface AiTurnRequest {
    /** 要決策的 AI 玩家。 */
    val playerId: Uuid

    /** 決策所依據的權威遊戲。命令只應在權威遊戲仍是這個遊戲時套用。 */
    val basis: Game

    /**
     * 不經策略的固定命令，例如回合開始的摸牌。
     *
     * @property command 要送出的命令。
     */
    data class Fixed(
        override val playerId: Uuid,
        override val basis: Game,
        val command: GameCommand,
    ) : AiTurnRequest

    /**
     * 需要問策略的決策。
     *
     * @property strategyKey 玩家的策略 key，只用於回報。
     * @property strategy 擷取時解析出的策略。
     * @property context 交給策略的玩家視角情境。
     */
    data class Strategy(
        override val playerId: Uuid,
        override val basis: Game,
        val strategyKey: String?,
        val strategy: MahjongAiStrategy,
        val context: AiDecisionContext,
    ) : AiTurnRequest
}
