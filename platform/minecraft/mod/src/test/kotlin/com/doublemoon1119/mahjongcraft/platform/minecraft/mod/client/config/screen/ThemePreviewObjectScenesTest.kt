package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.STANDARD_TILE_ASSET_KEYS
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證實體預覽擺出的東西。 */
class ThemePreviewObjectScenesTest {
    /** 整副牌每種牌面只出現一次，包含全部標準牌、八張花牌與未知牌。 */
    @Test
    fun `the tile set shows every face once`() {
        val faces = ThemePreviewObjectScenes.tileSet().tiles.filter { it.pose == MahjongTilePose.FACE_UP }.map { it.assetKey.orEmpty() }
        val (flowers, others) = faces.partition { it.startsWith("flower_") }
        assertEquals(faces.size, faces.toSet().size)
        assertEquals(8, flowers.size)
        assertEquals(STANDARD_TILE_ASSET_KEYS.toSet() + UNKNOWN_TILE_ASSET_KEY, others.toSet())
    }

    /** 筒子由一到九依序由左往右排。 */
    @Test
    fun `the circles are in order`() {
        val circles = ThemePreviewObjectScenes.tileSet().tiles.filter { it.assetKey?.startsWith("p") == true }.sortedBy { it.x }
        assertEquals((1..9).map { "p$it" }, circles.map { it.assetKey })
    }

    /** 每種面額的點棒與每種顏色的牌尺都看得到。 */
    @Test
    fun `the fans show every kind`() {
        val sticks = ThemePreviewObjectScenes.scoringSticks().props.filterIsInstance<GuideSceneProp.ScoringStick>()
        val rulers = ThemePreviewObjectScenes.rulers().props.filterIsInstance<GuideSceneProp.Ruler>()
        assertEquals(MahjongScoringStickDenomination.entries.toList(), sticks.map { it.denomination })
        assertEquals(MahjongRulerColor.entries.toList(), rulers.map { it.color })
        assertTrue(rulers.zipWithNext().all { (left, right) -> left.x < right.x })
    }
}
