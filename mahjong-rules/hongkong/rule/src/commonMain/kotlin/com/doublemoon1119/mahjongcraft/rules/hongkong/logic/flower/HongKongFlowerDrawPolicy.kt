package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower

import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpContext
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpDecision
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpPolicy
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes

/** 摸到花牌後自動亮出，再由補花流程詢問花糊、補牌，或在牌牆沒有牌可以補時流局。 */
object HongKongFlowerDrawPolicy : DrawFollowUpPolicy {
    override fun resolve(context: DrawFollowUpContext): DrawFollowUpDecision = if (HongKongTileTypes.isFlower(context.drawnTile.tile)) {
        DrawFollowUpDecision.SetAsideThenDecide(HONG_KONG_REVEAL_FLOWER_ACTION)
    } else {
        DrawFollowUpDecision.None
    }
}
