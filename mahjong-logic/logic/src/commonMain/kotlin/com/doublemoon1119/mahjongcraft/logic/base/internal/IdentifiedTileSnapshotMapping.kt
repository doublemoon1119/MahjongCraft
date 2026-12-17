package com.doublemoon1119.mahjongcraft.logic.base.internal

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView

/**
 * 建立只含基本牌面的快照。規則特徵由正式可見性投影加入。
 *
 * @param isVisible 讀取者是否知道這張牌的牌面。
 * @return 保留牌張身分並裁切牌面的快照。
 */
fun IdentifiedTile.toSnapshot(isVisible: Boolean): IdentifiedTileSnapshot = IdentifiedTileSnapshot(
    id = id,
    face = tile.takeIf { isVisible }?.let(::TileFaceView),
)
