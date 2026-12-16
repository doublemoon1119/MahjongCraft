package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpContext
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpDecision
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_PULL_NORTH_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason

/**
 * 摸到北時自動拔北，把北當成摸到就要補的牌。
 *
 * - 能不能拔與玩家自己宣告拔北時相同。
 * - 摸到北卻不能拔時以一般流局結束本局，例如活牌只剩不到兩張而沒有牌能補進王牌。
 *
 * 這是測試規則刻意的設計，用來在遊戲內驗證 [DrawFollowUpDecision.EndRound]：
 *
 * - 一般三人日麻摸到最後一張活牌後仍要打一張牌才荒牌流局，北也可以留著不拔。
 * - 這裡把北當成摸到就一定要補的牌，沒牌可補時立即結束本局。
 *
 * @property legalActionValidator 判斷這時能不能拔北的三人日麻合法動作判定器。
 */
class DebugAutoNorthDrawFollowUpPolicy(
    private val legalActionValidator: LegalActionValidator,
) : DrawFollowUpPolicy {
    override fun resolve(context: DrawFollowUpContext): DrawFollowUpDecision {
        if (context.drawnTile.tile != Tile.Honor.North) return DrawFollowUpDecision.None
        val legalActions = legalActionValidator.getLegalActions(LegalActionContext.ownTurn(context.tableState, context.playerId))
        return if (RIICHI_PULL_NORTH_GAME_ACTION in legalActions) {
            DrawFollowUpDecision.SetAside(RIICHI_PULL_NORTH_GAME_ACTION)
        } else {
            DrawFollowUpDecision.EndRound(RiichiExhaustiveDrawReason.Normal)
        }
    }
}
