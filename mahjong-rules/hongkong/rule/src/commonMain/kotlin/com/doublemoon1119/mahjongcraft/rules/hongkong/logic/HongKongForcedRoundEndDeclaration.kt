package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndParameter
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndResolution
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/** 香港麻將不連莊時，強制結束本局沒有可寫的參數，下一局照常換莊。 */
object HongKongForcedRoundEndDeclaration : ForcedRoundEndDeclaration {
    override val parameters: List<ForcedRoundEndParameter> = emptyList()

    override fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResolution = ForcedRoundEndResolution.Accepted(
        transitionDirective = RoundTransitionDirective.PassToNextSeat,
        nextComboCount = null,
    )
}
