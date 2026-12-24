package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower

import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpContext
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpDecision
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpPolicy
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/**
 * 摸到花牌後亮出並自動補花。牌牆沒有牌可以補時也先亮出，再由補花流程荒莊。
 *
 * 玩家可以不補花時不自動處理，由玩家在自己的回合決定。
 */
object GuobiaoFlowerDrawPolicy : DrawFollowUpPolicy {
    override fun resolve(context: DrawFollowUpContext): DrawFollowUpDecision {
        val canKeepFlowers = (context.tableState.config as? GuobiaoRuleConfig)?.canKeepFlowers == true
        return if (!canKeepFlowers && GuobiaoTileTypes.isFlower(context.drawnTile.tile)) {
            DrawFollowUpDecision.SetAsideThenDecide(GUOBIAO_REVEAL_FLOWER_ACTION)
        } else {
            DrawFollowUpDecision.None
        }
    }
}
