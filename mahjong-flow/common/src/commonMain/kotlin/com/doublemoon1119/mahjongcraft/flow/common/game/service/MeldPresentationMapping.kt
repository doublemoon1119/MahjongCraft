package com.doublemoon1119.mahjongcraft.flow.common.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MeldPresentation
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig

/**
 * 剝除 [Meld] 的牌面，只保留 [MeldPresentation] 需要的資訊。
 *
 * 牌 ID 保留副露成立時的穩定順序。[MeldType.AddedKan] 補上的第四張（[Meld.tiles] 的最後一張）維持在最後。
 * 鳴取的牌由 [MeldPresentation.calledTileId] 指出，不靠位置辨識。
 *
 * @param revealsClosedKanTiles 該規則是否公開暗槓的牌（[MahjongRuleConfig.revealsClosedKanTiles]），
 * 只影響暗槓的逐牌朝向，非暗槓時傳入的值不影響結果。
 * @return 保留已保存牌序及逐牌朝向、不包含牌面的呈現描述。
 */
fun Meld.toPresentation(revealsClosedKanTiles: Boolean): MeldPresentation {
    val orderedIds = tiles.map { it.id }
    val faceDownTileIds = when {
        type == MeldType.ClosedKan && !revealsClosedKanTiles -> orderedIds.toSet()
        else -> faceDownTileIds.intersect(orderedIds.toSet())
    }
    return MeldPresentation(
        type = type,
        tileIds = orderedIds,
        calledTileId = sourceTile?.id,
        sourceDirection = sourceDirection,
        allTilesFaceDown = faceDownTileIds.size == orderedIds.size,
        faceDownTileIds = faceDownTileIds,
    )
}
