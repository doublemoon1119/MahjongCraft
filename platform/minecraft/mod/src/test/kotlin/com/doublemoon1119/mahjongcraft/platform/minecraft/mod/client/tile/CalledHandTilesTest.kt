package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證吃、碰、槓的按鈕會用到的手牌。 */
class CalledHandTilesTest {
    /** 吃只選出手上的兩張，別人打出的那張即使手上也有一樣的，也不選出。 */
    @Test
    fun `a chow uses the two tiles from the hand`() {
        val hand = hand("s3", "s4", "s5", "s6", "p1")

        assertEquals(tiles(hand, 1, 3), calledHandTiles(action(BuiltInGameActionIds.CHI, "s4", "s5", "s6", claimed = 1), hand))
        assertEquals(tiles(hand, 0, 1), calledHandTiles(action(BuiltInGameActionIds.CHI, "s3", "s4", "s5", claimed = 2), hand))
    }

    /** 手上有三張時，碰只用到兩張，明槓用到三張。 */
    @Test
    fun `a pung uses two tiles and an open kong three`() {
        val hand = hand("m1", "east", "east", "east")

        assertEquals(tiles(hand, 1, 2), calledHandTiles(action(BuiltInGameActionIds.PON, "east", "east", "east"), hand))
        assertEquals(tiles(hand, 1, 2, 3), calledHandTiles(action(BuiltInGameActionIds.KAN_OPEN, "east", "east", "east", "east"), hand))
    }

    /** 赤牌的牌面不同，選出選項真正用到的那一張。 */
    @Test
    fun `a red five is told apart from the other fives`() {
        val hand = hand("p5", "p5", "red_p5")

        assertEquals(tiles(hand, 0, 1), calledHandTiles(action(BuiltInGameActionIds.PON, "p5", "p5", "p5"), hand))
        assertEquals(tiles(hand, 0, 2), calledHandTiles(action(BuiltInGameActionIds.PON, "p5", "red_p5", "p5"), hand))
    }

    /** 暗槓選出四張，加槓只選出手上的那一張。 */
    @Test
    fun `kongs on the own turn use every tile still in the hand`() {
        val hand = hand("m1", "west", "west", "west", "west", "p9")

        assertEquals(tiles(hand, 1, 2, 3, 4), calledHandTiles(action(BuiltInGameActionIds.KAN_CLOSED, "west", "west", "west", "west"), hand))
        assertEquals(tiles(hand, 5), calledHandTiles(action(BuiltInGameActionIds.KAN_ADDED, "p9", "p9", "p9", "p9"), hand))
    }

    /** 胡牌的按鈕畫的是胡的那張，手上一樣的牌不選出。 */
    @Test
    fun `a win uses nothing`() {
        val hand = hand("m1", "m1")

        assertEquals(emptySet(), calledHandTiles(action(BuiltInGameActionIds.RON, "m1"), hand))
        assertEquals(emptySet(), calledHandTiles(action(BuiltInGameActionIds.TSUMO, "m1"), hand))
    }

    /** 依序建立手牌。 */
    private fun hand(vararg assetKeys: String): List<Pair<Uuid, String>> = assetKeys.mapIndexed { index, assetKey -> Uuid.fromLongs(0L, index.toLong()) to assetKey }

    /** 手牌中指定位置的牌。 */
    private fun tiles(hand: List<Pair<Uuid, String>>, vararg indices: Int): Set<Uuid> = indices.map { hand[it].first }.toSet()

    /** 建立可以選擇的動作。 */
    private fun action(actionId: String, vararg assetKeys: String, claimed: Int? = null): PlayerDecisionActionDto = PlayerDecisionActionDto(
        token = "token",
        actionId = actionId,
        referenceTileAssetKey = null,
        previewTileAssetKeys = assetKeys.toList(),
        claimedTileIndex = claimed,
        tileSelection = null,
    )
}
