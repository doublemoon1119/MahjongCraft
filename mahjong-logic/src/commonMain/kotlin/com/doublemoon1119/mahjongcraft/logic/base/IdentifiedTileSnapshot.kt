package com.doublemoon1119.mahjongcraft.logic.base

import kotlin.uuid.Uuid

/**
 * 一張牌對指定讀取者的可見資料。
 *
 * @property id 局內牌張的穩定識別碼。未知牌仍保留。
 * @property face 已授權的牌面與顯示特徵。未知牌為 null，不攜帶其私有特徵。
 */
data class IdentifiedTileSnapshot(
    val id: Uuid,
    val face: TileFaceView?,
) {
    /** 目前可讀取的基本牌面。未知牌為 null。 */
    val tile: Tile? get() = face?.tile
}
