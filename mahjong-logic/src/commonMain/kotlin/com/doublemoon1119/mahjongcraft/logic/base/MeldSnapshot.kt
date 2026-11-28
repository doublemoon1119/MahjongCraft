package com.doublemoon1119.mahjongcraft.logic.base

import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import kotlin.uuid.Uuid

/**
 * [Meld] 對指定觀察者的可見快照。
 *
 * 每張牌是否可見由該牌是否屬於 [Meld.publiclyRevealedTileIds]、觀察者權限及規則設定共同決定。
 *
 * @property id 副露的穩定識別碼。
 * @property type 副露種類。
 * @property tiles 依保存順序排列的牌張，未知牌仍保留實體識別碼。
 * @property sourceTile 鳴取的來源牌。沒有來源時為 null。
 * @property sourceDirection 來源玩家相對於本人的方位。
 * @property faceDownTileIds 實際朝下擺放的牌張，不代表該觀察者是否知道牌面。
 * @property componentViews 已按讀取者裁切的副露資料，不包含原始組件。
 */
data class MeldSnapshot(
    val id: Uuid,
    val type: MeldType,
    val tiles: List<IdentifiedTileSnapshot>,
    val sourceTile: IdentifiedTileSnapshot?,
    val sourceDirection: RelativeDirection,
    val faceDownTileIds: Set<Uuid>,
    val componentViews: ComponentViewSet = ComponentViewSet.EMPTY,
)
