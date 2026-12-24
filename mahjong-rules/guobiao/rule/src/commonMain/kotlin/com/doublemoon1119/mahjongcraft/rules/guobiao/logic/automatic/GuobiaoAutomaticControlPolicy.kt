package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.automatic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.AutomaticControlAction
import com.doublemoon1119.mahjongcraft.logic.module.AutomaticControlContext
import com.doublemoon1119.mahjongcraft.logic.module.AutomaticControlPolicy
import com.doublemoon1119.mahjongcraft.logic.module.AutomaticControlResult
import com.doublemoon1119.mahjongcraft.logic.module.LegalActionAutomaticControlPolicy
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/**
 * 國標麻將的本局自動操作，在共用的自動操作之外加上自動補花。
 *
 * - 開啟自動補花時，可以補花就立即補。
 * - 只開啟自動打出摸到的牌時，剛摸到可以補的花牌會停下來由玩家決定。牌牆已經沒有牌可以補時照常打出。
 * - 先前留在手上的花牌不影響自動打牌。
 */
object GuobiaoAutomaticControlPolicy : AutomaticControlPolicy {
    override fun evaluate(context: AutomaticControlContext): AutomaticControlResult {
        if (GUOBIAO_REVEAL_FLOWER_ACTION !in context.legalActions) return LegalActionAutomaticControlPolicy.evaluate(context)
        if (GuobiaoAutomaticControlIds.AUTO_REPLACE_FLOWERS in context.enabledControlIds) {
            return AutomaticControlResult(immediateAction = AutomaticControlAction(GUOBIAO_REVEAL_FLOWER_ACTION))
        }
        val hasDrawnFlower = context.player.hand.lastDrawn?.let { GuobiaoTileTypes.isFlower(it.tile) } == true
        if (hasDrawnFlower) return LegalActionAutomaticControlPolicy.evaluate(context)
        val otherActions = (context.legalActions - GUOBIAO_REVEAL_FLOWER_ACTION).takeUnless { it == listOf(GameAction.Pass) }.orEmpty()
        return LegalActionAutomaticControlPolicy.evaluate(context.copy(legalActions = otherActions))
    }
}
