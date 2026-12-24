package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndParameter
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndResolution
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/** 國標麻將強制結束本局時沒有可寫的參數：莊家不連莊，下一局照常換莊與換位。 */
object GuobiaoForcedRoundEndDeclaration : ForcedRoundEndDeclaration {
    override val parameters: List<ForcedRoundEndParameter> = emptyList()

    override fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResolution = ForcedRoundEndResolution.Accepted(
        transitionDirective = GuobiaoSeatRotation.nextDealer(tableState),
        nextComboCount = null,
    )
}
