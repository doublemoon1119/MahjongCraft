package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScenes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證示範牌桌的手牌、牌河、牌牆與按鈕互相對得上。 */
class MouseModeDemoRoundTest {
    /** 自己有 13 張牌，桌上看得到的每種牌都不超過四張。 */
    @Test
    fun `no tile appears more than four times`() {
        MouseModeDemoRound.entries.forEach { round ->
            val visible = round.hand + round.rivers.flatten() + GuideScenes.MELD_FACES + MouseModeDemoRound.INDICATOR

            assertEquals(13, round.hand.size, round.name)
            assertTrue(visible.groupingBy { it }.eachCount().values.all { it <= 4 }, "$round: $visible")
        }
    }

    /** 可以鳴的牌是左邊玩家最後打出的，手上有按鈕所需的其他牌。 */
    @Test
    fun `the buttons match the hand and the last discard`() {
        assertEquals(2, MouseModeDemoRound.PUNG.hand.count { it == MouseModeDemoRound.PUNG.calledTile })
        val call = MouseModeDemoRound.CALL
        val prompt = HudPreviewScenario.CALL.prompt

        assertEquals(prompt.triggerTileAssetKey, call.calledTile)
        MouseModeDemoRound.entries.forEach { assertEquals(it.calledTile, it.rivers[MouseModeDemoRound.DISCARDING_SEAT].last()) }
        prompt.actions.filter { it.actionId != BuiltInGameActionIds.PASS }.forEach { action ->
            val needed = action.previewTileAssetKeys - call.calledTile
            assertTrue(needed.groupingBy { it }.eachCount().all { (tile, count) -> call.hand.count { it == tile } >= count }, "${action.actionId}: $needed")
        }
    }

    /** 牌牆剩下的張數等於整副牌減去配牌與摸牌。碰牌的那一次沒有摸牌。 */
    @Test
    fun `the wall matches the number of discards`() {
        MouseModeDemoRound.entries.forEach { round ->
            // 被碰走的那張也是打出的牌，但碰的人沒有摸牌，兩者相抵。
            val draws = round.rivers.sumOf { it.size }

            assertEquals(MouseModeDemoRound.DRAWN_TILES, 4 * 13 + draws, round.name)
        }
    }
}
