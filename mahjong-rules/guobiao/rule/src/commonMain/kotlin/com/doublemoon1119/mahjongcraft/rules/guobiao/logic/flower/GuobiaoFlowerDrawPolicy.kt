package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower

import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpContext
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpDecision
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpPolicy
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/** 摸到花牌後亮出並自動補花。牌牆沒有牌可以補時也先亮出，再由補花流程荒莊。 */
object GuobiaoFlowerDrawPolicy : DrawFollowUpPolicy {
    override fun resolve(context: DrawFollowUpContext): DrawFollowUpDecision = if (GuobiaoTileTypes.isFlower(context.drawnTile.tile)) {
        DrawFollowUpDecision.SetAsideThenDecide(GUOBIAO_REVEAL_FLOWER_ACTION)
    } else {
        DrawFollowUpDecision.None
    }
}
