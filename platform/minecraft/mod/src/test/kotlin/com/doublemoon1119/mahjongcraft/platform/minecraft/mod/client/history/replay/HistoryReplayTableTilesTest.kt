package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證隱藏牌牆時不畫哪些牌，以及哪些牌投影在桌面上。 */
class HistoryReplayTableTilesTest {
    /** 牌牆與保留牌區中牌面朝下的牌不畫，翻開的指示牌、手牌與蓋著的牌留在桌上。 */
    @Test
    fun `only face down wall tiles are hidden`() {
        val arranged = mapOf(
            0 to arranged(0, TileRegion.WALL, TilePose.FACE_DOWN),
            1 to arranged(1, TileRegion.RESERVED, TilePose.FACE_DOWN),
            2 to arranged(2, TileRegion.RESERVED, TilePose.FACE_UP),
            3 to arranged(3, TileRegion.HAND, TilePose.UPRIGHT),
            4 to arranged(4, TileRegion.MELD, TilePose.FACE_DOWN),
        )

        assertEquals(setOf(0, 1), HistoryReplayTableTiles.hiddenWall(arranged))
    }

    /** 只投影立著的手牌與剛摸進的牌中的透明牌。 */
    @Test
    fun `only standing transparent hand tiles are projected`() {
        val arranged = mapOf(
            0 to arranged(0, TileRegion.HAND, TilePose.UPRIGHT),
            1 to arranged(1, TileRegion.DRAWN, TilePose.UPRIGHT),
            2 to arranged(2, TileRegion.HAND, TilePose.UPRIGHT),
            3 to arranged(3, TileRegion.HAND, TilePose.FACE_UP),
            4 to arranged(4, TileRegion.DISCARD, TilePose.FACE_UP),
            5 to arranged(5, TileRegion.WALL, TilePose.FACE_DOWN),
        )

        assertEquals(listOf("tile0", "tile1"), projected(arranged, transparent = arranged.keys - 2))
    }

    /** 正對著的那一家不投影，其他家照常投影。 */
    @Test
    fun `the faced hand is not projected`() {
        val arranged = mapOf(
            0 to arranged(0, TileRegion.HAND, TilePose.UPRIGHT, seat = 0),
            1 to arranged(1, TileRegion.DRAWN, TilePose.UPRIGHT, seat = 0),
            2 to arranged(2, TileRegion.HAND, TilePose.UPRIGHT, seat = 1),
            3 to arranged(3, TileRegion.HAND, TilePose.UPRIGHT, seat = 2),
        )

        assertEquals(listOf("tile2", "tile3"), projected(arranged, transparent = arranged.keys, facedSeat = 0))
        assertEquals(listOf("tile0", "tile1", "tile2", "tile3"), projected(arranged, transparent = arranged.keys))
    }

    /** 已經攤平或抬離桌面超過一個牌高的牌沒有圖案。 */
    @Test
    fun `laid and lifted tiles are not projected`() {
        val arranged = (0..2).associateWith { arranged(it, TileRegion.HAND, TilePose.UPRIGHT) }

        val shown = projected(arranged, transparent = arranged.keys) { tile ->
            when (tile.key) {
                0 -> tile.copy(poseDegrees = 90f)
                1 -> tile.copy(y = tile.y + MahjongTileSize.BASE.height * 1.5)
                else -> tile
            }
        }

        assertEquals(listOf("tile2"), shown)
    }

    /** 這一段結束時會攤平的牌，倒下之前仍有圖案。 */
    @Test
    fun `a hand stays projected until its tiles lie down`() {
        val arranged = (0..1).associateWith { arranged(it, TileRegion.HAND, TilePose.FACE_UP) }

        assertEquals(listOf("tile0"), projected(arranged, transparent = arranged.keys) { if (it.key == 0) it.copy(poseDegrees = 0f) else it })
    }

    /**
     * 投影出來的牌面。
     *
     * @param arranged 擺好的牌桌。
     * @param transparent 哪些牌是透明牌。
     * @param facedSeat 鏡頭正對著的那一家。沒有正對著任何一家時為 null。
     * @param moved 牌目前在桌上的樣子。
     * @return 投影的牌面資源鍵。
     */
    private fun projected(
        arranged: Map<Int, ArrangedTile>,
        transparent: Set<Int>,
        facedSeat: Int? = null,
        moved: (GuideSceneTile) -> GuideSceneTile = { it },
    ): List<String> = HistoryReplayTableTiles.projections(
        tiles = arranged.map { (index, tile) ->
            GuideSceneTile(
                assetKey = "tile$index",
                x = tile.placement.x,
                y = tile.placement.y,
                z = tile.placement.z,
                yaw = tile.placement.yaw,
                pose = if (tile.pose == TilePose.UPRIGHT) MahjongTilePose.STANDING else MahjongTilePose.FACE_UP,
                key = index,
            )
        },
        arranged = arranged,
        tileSize = MahjongTileSize.BASE,
        facedPlayerId = facedSeat?.let(HistoryReplayArrangement::playerId),
        isTransparent = { it in transparent },
        onTable = { moved(it).transform() },
    ).map { it.assetKey }

    /**
     * 建立一張擺好的牌。
     *
     * @param index 局內牌索引。
     * @param region 所在區域。
     * @param pose 姿態。
     * @param seat 牌屬於哪一家。
     * @return 擺好的牌。
     */
    private fun arranged(index: Int, region: TileRegion, pose: TilePose, seat: Int = 0): ArrangedTile = ArrangedTile(
        tileId = HistoryReplayArrangement.tileId(index),
        row = TileRowKey(region, HistoryReplayArrangement.playerId(seat), null),
        orderInRow = index,
        placement = MahjongTileWallPlacement(index.toDouble(), 1.0, 0.0, 0f),
        pose = pose,
    )
}
