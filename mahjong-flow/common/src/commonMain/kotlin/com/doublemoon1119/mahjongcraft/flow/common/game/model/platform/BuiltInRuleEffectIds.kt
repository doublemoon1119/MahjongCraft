package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 對局流程自己產生的後續效果識別碼，記在 [HistoryFact.RuleEffectResolved.reasonId]。 */
@MahjongCraftPlatformApi
object BuiltInRuleEffectIds {
    /** 和牌後本局繼續時，和下的牌移到贏家面前。 */
    val WON_TILE_SET_ASIDE: String = MahjongCraftMetadata.id("won_tile_set_aside")
}
