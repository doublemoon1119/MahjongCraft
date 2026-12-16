package com.doublemoon1119.mahjongcraft.flow.server.game.reaction

import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證捨牌反應在榮和與其他鳴牌之間的裁定，包含擴充規則讓榮和優先權因人而異的情況。 */
class DiscardReactionArbiterTest {
    /** 依東南西北入座的四位玩家，東家為打牌者。 */
    private val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it) }

    private val east = players[0].id
    private val south = players[1].id
    private val west = players[2].id
    private val north = players[3].id

    /** 頭跳只留最近的南家和牌，而南家的榮和排在西家的鳴牌之後時，由西家鳴牌，沒有人和牌。 */
    @Test
    fun `a claim ranked above the only remaining ron winner takes the tile`() {
        val result = arbitrate(
            resolution = RonResolution.NEAREST_WINNER,
            rankedResponderIds = listOf(north, west, south),
            ronDeclarerIds = setOf(north, south),
        )

        assertEquals(DiscardReactionArbiter.Result.Claim(west), result)
    }

    /** 頭跳留下的和牌者排在鳴牌之前時，照常由他和牌。 */
    @Test
    fun `the remaining ron winner keeps the tile when it outranks the claim`() {
        val result = arbitrate(
            resolution = RonResolution.NEAREST_WINNER,
            rankedResponderIds = listOf(south, west, north),
            ronDeclarerIds = setOf(north, south),
        )

        assertEquals(DiscardReactionArbiter.Result.Ron(DeclaredRonResolver.Decision.Win(setOf(south))), result)
    }

    /** 雙響全部和牌時，排在最前面的榮和者勝過鳴牌，兩人都和牌。 */
    @Test
    fun `all declaring players win when the policy keeps every winner`() {
        val result = arbitrate(
            resolution = RonResolution.ALL_WINNERS,
            rankedResponderIds = listOf(north, west, south),
            ronDeclarerIds = setOf(north, south),
        )

        assertEquals(DiscardReactionArbiter.Result.Ron(DeclaredRonResolver.Decision.Win(setOf(north, south))), result)
    }

    /** 雙響改為途中流局時，不和鳴牌比較，照設定流局。 */
    @Test
    fun `an abortive multi ron ignores the other claims`() {
        val result = arbitrate(
            resolution = RonResolution.ABORTIVE_DRAW,
            rankedResponderIds = listOf(north, west, south),
            ronDeclarerIds = setOf(north, south),
        )

        assertEquals(DiscardReactionArbiter.Result.Ron(DeclaredRonResolver.Decision.AbortiveDraw(RiichiExhaustiveDrawReason.DoubleRonAbort)), result)
    }

    /** 排在最前面的不是榮和時由那一位鳴牌；沒有任何回應時沒有結果。 */
    @Test
    fun `a top claim or no response needs no ron resolution`() {
        assertEquals(
            expected = DiscardReactionArbiter.Result.Claim(west),
            actual = arbitrate(RonResolution.NEAREST_WINNER, rankedResponderIds = listOf(west, south), ronDeclarerIds = setOf(south)),
        )
        assertEquals(
            expected = DiscardReactionArbiter.Result.None,
            actual = arbitrate(RonResolution.NEAREST_WINNER, rankedResponderIds = emptyList(), ronDeclarerIds = emptySet()),
        )
    }

    /**
     * 以東家為打牌者裁定反應，雙響與三響使用同一種處理。
     *
     * @param resolution 一炮多響時的處理。
     * @param rankedResponderIds 依優先順序排列的回應者。
     * @param ronDeclarerIds 其中宣告榮和的玩家。
     * @return 裁定結果。
     */
    private fun arbitrate(
        resolution: RonResolution,
        rankedResponderIds: List<Uuid>,
        ronDeclarerIds: Set<Uuid>,
    ): DiscardReactionArbiter.Result {
        val config = RiichiRuleConfig(multiRonPolicy = MultiRonPolicy(doubleRonResolution = resolution, tripleRonResolution = resolution))
        return DiscardReactionArbiter.arbitrate(
            state = FakeRiichiTableStateFactory.create(players = players, config = config, currentPlayerIndex = 0),
            module = RiichiRuleModule(TEST_RULE_ID, config),
            sourcePlayerId = east,
            rankedResponderIds = rankedResponderIds,
            ronDeclarerIds = ronDeclarerIds,
        )
    }

    private companion object {
        /** 測試用的規則模組識別碼。 */
        const val TEST_RULE_ID = "mahjongcraft:test_discard_arbiter"
    }
}
