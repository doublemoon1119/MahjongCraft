package com.doublemoon1119.mahjongcraft.logic.base.internal

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.MeldType

/**
 * 產生一個 [Meld] 的快照。
 *
 * 觀察者本人或被授權者可以看見整組牌。其他觀察者只能看見公開集合中的牌面，其餘牌保留 ID。
 *
 * @param handIsVisible 觀察者是否為手牌本人或獲授權查看者。
 * @param revealsClosedKanTiles 規則是否公開暗槓牌面。
 * @return 依規則與觀察者可見性建立的副露快照。
 */
fun Meld.toSnapshot(handIsVisible: Boolean, revealsClosedKanTiles: Boolean): MeldSnapshot {
    val canSeeAll = handIsVisible || (type == MeldType.ClosedKan && revealsClosedKanTiles)
    fun isVisible(tile: IdentifiedTile): Boolean = canSeeAll || (type != MeldType.ClosedKan && tile.id in publiclyRevealedTileIds)
    return MeldSnapshot(
        id = id,
        type = type,
        tiles = tiles.map { tile ->
            tile.toSnapshot(isVisible = isVisible(tile))
        },
        sourceTile = sourceTile?.let { tile ->
            tile.toSnapshot(isVisible = isVisible(tile))
        },
        sourceDirection = sourceDirection,
        faceDownTileIds = if (type == MeldType.ClosedKan && !revealsClosedKanTiles) {
            tiles.mapTo(mutableSetOf()) { it.id }
        } else {
            faceDownTileIds.toSet()
        },
    )
}
