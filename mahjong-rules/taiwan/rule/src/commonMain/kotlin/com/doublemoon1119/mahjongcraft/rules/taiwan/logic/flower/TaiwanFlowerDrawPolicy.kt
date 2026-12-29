package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpContext
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpDecision
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpPolicy
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TaiwanGameAction
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes

/** 台灣麻將摸到花牌後自動補花的規則。 */
object TaiwanFlowerDrawPolicy : DrawFollowUpPolicy {
    /**
     * 花牌一律先公開到花牌區，再由 [TaiwanFlowerFlow] 補牌。牌牆已無可補牌時，公開之後才以流局結束本局。
     *
     * @param context 剛完成的摸牌與目前桌況。
     * @return 花牌的後續處理，或一般牌不需處理。
     */
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    override fun resolve(context: DrawFollowUpContext): DrawFollowUpDecision {
        if (!TaiwanTileTypes.isFlower(context.drawnTile.tile)) return DrawFollowUpDecision.None
        return DrawFollowUpDecision.SetAsideThenDecide(TAIWAN_REVEAL_FLOWER_ACTION)
    }
}

/** 自動公開花牌並補牌的規則動作。 */
val TAIWAN_REVEAL_FLOWER_ACTION: GameAction.Extension = GameAction.Extension(TaiwanGameAction.RevealFlower)
