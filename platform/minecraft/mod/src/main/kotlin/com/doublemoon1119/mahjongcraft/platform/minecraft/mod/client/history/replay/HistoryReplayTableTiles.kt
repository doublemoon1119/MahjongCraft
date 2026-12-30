package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTileProjection
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.projectedFace
import kotlin.uuid.Uuid

/** 牌譜回放中，依可見性設定決定桌上哪些牌不畫，以及哪些透明牌投影到桌面上。 */
internal object HistoryReplayTableTiles {
    /**
     * 隱藏牌牆時不畫的牌：還在牌牆與保留牌區、牌面朝下的牌。翻開的牌仍留在桌上。
     *
     * @param arranged 依局內牌索引的擺放。動畫中為目前這一段結束時的擺放，這一段摸走的牌已經不在牌牆中。
     * @return 不畫的牌的局內牌索引。
     */
    fun hiddenWall(arranged: Map<Int, ArrangedTile>): Set<Int> = arranged.filterValues {
        (it.row.region == TileRegion.WALL || it.row.region == TileRegion.RESERVED) && it.pose == TilePose.FACE_DOWN
    }.keys

    /**
     * 各家立著的手牌中，透明牌投影在桌面上的牌面。正對著的那一家看得到自己的牌面，不投影。是否立著依牌目前的樣子判斷，攤牌時隨著牌倒下淡出。
     *
     * @param tiles 場景中看得到的牌。
     * @param arranged 依局內牌索引的擺放。動畫中為目前這一段結束時的擺放。
     * @param tileSize 牌的大小。
     * @param facedPlayerId 鏡頭正對著的那一家。沒有正對著任何一家時為 null。
     * @param isTransparent 局內牌索引對應的牌是否為透明牌。
     * @param onTable 牌在桌上的樣子，不包含移到鏡頭前面。
     * @return 看得到的圖案。已經攤平或還離桌面很遠的牌沒有圖案。
     */
    fun projections(
        tiles: List<GuideSceneTile>,
        arranged: Map<Int, ArrangedTile>,
        tileSize: MahjongTileSize,
        facedPlayerId: Uuid?,
        isTransparent: (Int) -> Boolean,
        onTable: (GuideSceneTile) -> TileDisplayTransform,
    ): List<GuideSceneTileProjection> {
        val tabletopY = arranged.values.minOfOrNull { it.placement.y } ?: return emptyList()
        return tiles.mapNotNull { tile ->
            val index = tile.key ?: return@mapNotNull null
            val assetKey = tile.assetKey ?: return@mapNotNull null
            val placed = arranged[index] ?: return@mapNotNull null
            val inHand = placed.row.region == TileRegion.HAND || placed.row.region == TileRegion.DRAWN
            if (!inHand || (facedPlayerId != null && placed.row.ownerId == facedPlayerId) || !isTransparent(index)) return@mapNotNull null
            GuideSceneTileProjection(
                assetKey = assetKey,
                size = tileSize,
                projection = onTable(tile).projectedFace(size = tileSize, tableY = tabletopY),
            ).takeIf { it.projection.opacity > 0f }
        }
    }
}
