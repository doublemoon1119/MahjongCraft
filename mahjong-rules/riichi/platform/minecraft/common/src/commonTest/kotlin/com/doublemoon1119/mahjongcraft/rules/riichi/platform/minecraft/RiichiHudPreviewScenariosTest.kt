package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.util.isHonor
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.RiichiShantenCalculator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證日麻 HUD 預覽情境的卡片與手牌一致，是對局中會出現的內容。 */
class RiichiHudPreviewScenariosTest {
    private val shanten = RiichiShantenCalculator()

    /** 立直情境的手牌已經和牌，可以暗槓，立直卡上的牌正好是打出後仍聽牌的牌。 */
    @Test
    fun `the riichi scenario follows one complete hand`() {
        val hand = RiichiHudPreviewHands.RIICHI

        assertEquals(HAND_SIZE, hand.size)
        assertIs<ShantenResult.Complete>(shanten.calculate(hand(hand)))
        assertTrue(RiichiHudPreviewHands.RIICHI_DRAWN in hand)
        assertEquals(KAN_SIZE, hand.count { it == RiichiHudPreviewHands.RIICHI_KAN })
        val stillReady = hand.distinct().filter { discard -> shanten.calculate(hand(hand - discard)) is ShantenResult.Tenpai }
        assertEquals(stillReady, RiichiHudPreviewHands.RIICHI_DISCARD_CHOICES)
    }

    /** 九種九牌情境有九種么九牌、不聽牌，卡片列出的牌與對局中列出的相同。 */
    @Test
    fun `the nine terminals scenario follows one hand`() {
        val hand = RiichiHudPreviewHands.KYUUSHU_KYUUHAI
        val terminals = RiichiExhaustiveDrawReason.KyuushuKyuuhai.previewTiles(hand(hand))

        assertEquals(HAND_SIZE, hand.size)
        assertTrue(RiichiHudPreviewHands.KYUUSHU_KYUUHAI_DRAWN in hand)
        assertEquals(NINE_KINDS, terminals.distinct().size)
        assertIs<ShantenResult.NotTenpai>(shanten.calculate(hand(hand)))
        assertEquals(terminals, hand.filter { it.isTerminal || it.isHonor })
    }

    /**
     * 以牌面建立手牌。
     *
     * @param tiles 牌面。
     * @return 手牌。
     */
    private fun hand(tiles: List<Tile>): Hand = Hand(tiles = tiles.map { IdentifiedTile(Uuid.random(), it) })

    private companion object {
        /** 摸牌後的手牌張數。 */
        const val HAND_SIZE: Int = 14

        /** 一次槓的張數。 */
        const val KAN_SIZE: Int = 4

        /** 九種九牌需要的么九牌種類數。 */
        const val NINE_KINDS: Int = 9
    }
}
