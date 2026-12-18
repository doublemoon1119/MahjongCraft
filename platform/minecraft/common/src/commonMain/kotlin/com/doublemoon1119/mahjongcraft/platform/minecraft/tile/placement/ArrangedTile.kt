package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import kotlin.uuid.Uuid

/**
 * 一張牌在某份桌況中擺放的位置與姿態。
 *
 * @property tileId 牌的識別碼。
 * @property row 牌所在的那一排。
 * @property orderInRow 牌在那一排中的順序。
 * @property placement 世界座標與朝向。
 * @property pose 姿態。
 * @property unsorted 直接補進立牌、還沒理過，接在立牌最右邊。
 * @property inPassingLane 正要交給其他玩家，橫放在持有人手牌前方的走道上，見 [TableTileLayoutProfileDefinition.passingAreaIds]。
 */
data class ArrangedTile(
    val tileId: Uuid,
    val row: TileRowKey,
    val orderInRow: Int,
    val placement: MahjongTileWallPlacement,
    val pose: TilePose,
    val unsorted: Boolean = false,
    val inPassingLane: Boolean = false,
)
