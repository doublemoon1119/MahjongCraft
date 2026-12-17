package com.doublemoon1119.mahjongcraft.flow.server.game.reaction

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證依實際宣告榮和的人數套用一炮多響設定。 */
class DeclaredRonResolverTest {
    /** 依東南西北入座的四位玩家，東家為放銃者。 */
    private val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it) }

    private val east = players[0].id
    private val south = players[1].id
    private val west = players[2].id
    private val north = players[3].id

    /** 只有一人宣告時直接由他和牌，不看設定。 */
    @Test
    fun `a single declaration wins regardless of the policy`() {
        val decision = resolve(policy(RonResolution.ABORTIVE_DRAW, RonResolution.ABORTIVE_DRAW), setOf(north))

        assertEquals(DeclaredRonResolver.Decision.Win(setOf(north)), decision)
    }

    /** 頭跳只在宣告者中取最近一家：最近的南家沒有宣告時，由西家和牌。 */
    @Test
    fun `head bump picks the nearest declaring player`() {
        val decision = resolve(policy(RonResolution.NEAREST_WINNER, RonResolution.NEAREST_WINNER), setOf(west, north))

        assertEquals(DeclaredRonResolver.Decision.Win(setOf(west)), decision)
    }

    /** 人數依宣告計算：三人能和但只有兩人宣告時查雙響設定。 */
    @Test
    fun `the double ron setting applies when two players declare`() {
        val decision = resolve(policy(RonResolution.ALL_WINNERS, RonResolution.ABORTIVE_DRAW), setOf(south, north))

        assertEquals(DeclaredRonResolver.Decision.Win(setOf(south, north)), decision)
    }

    /** 雙響設為流局時是雙響流局，三響設為流局時是三家和了。 */
    @Test
    fun `abortive draws name the declared count`() {
        val abortive = policy(RonResolution.ABORTIVE_DRAW, RonResolution.ABORTIVE_DRAW)

        assertEquals(
            expected = DeclaredRonResolver.Decision.AbortiveDraw(RiichiExhaustiveDrawReason.DoubleRonAbort),
            actual = resolve(abortive, setOf(south, west)),
        )
        assertEquals(
            expected = DeclaredRonResolver.Decision.AbortiveDraw(RiichiExhaustiveDrawReason.SanchaHou),
            actual = resolve(abortive, setOf(south, west, north)),
        )
    }

    /** 設定選了流局但規則沒有提供原因時，視為規則契約錯誤。 */
    @Test
    fun `an abortive policy without a rule reason is a contract violation`() {
        val config = RiichiRuleConfig(multiRonPolicy = policy(RonResolution.ABORTIVE_DRAW, RonResolution.ABORTIVE_DRAW))
        val module = object : MahjongRuleModule<RiichiRuleConfig> by RiichiRuleModule(TEST_RULE_ID, config) {
            override fun resolveMultiRonAbortiveDraw(declaredPlayerCount: Int): ExhaustiveDrawReason? = null
        }

        assertFailsWith<RuleContractViolationException> {
            DeclaredRonResolver.resolve(table(config), module, sourcePlayerId = east, declaredPlayerIds = setOf(south, west))
        }
    }

    /**
     * 以指定設定判定宣告結果。
     *
     * @param multiRonPolicy 一炮多響設定。
     * @param declaredPlayerIds 宣告榮和的玩家。
     * @return 判定結果。
     */
    private fun resolve(multiRonPolicy: MultiRonPolicy, declaredPlayerIds: Set<Uuid>): DeclaredRonResolver.Decision {
        val config = RiichiRuleConfig(multiRonPolicy = multiRonPolicy)
        return DeclaredRonResolver.resolve(
            state = table(config),
            module = RiichiRuleModule(TEST_RULE_ID, config),
            sourcePlayerId = east,
            declaredPlayerIds = declaredPlayerIds,
        )
    }

    /**
     * 建立四人桌況。
     *
     * @param config 對局設定。
     * @return 東家為目前玩家的桌況。
     */
    private fun table(config: RiichiRuleConfig): TableState = FakeRiichiTableStateFactory.create(players = players, config = config, currentPlayerIndex = 0)

    /**
     * 建立一炮多響設定。
     *
     * @param double 雙響時的處理。
     * @param triple 三響時的處理。
     * @return 設定。
     */
    private fun policy(double: RonResolution, triple: RonResolution) = MultiRonPolicy(doubleRonResolution = double, tripleRonResolution = triple)

    private companion object {
        /** 測試用的規則模組識別碼。 */
        const val TEST_RULE_ID = "mahjongcraft:test_declared_ron"
    }
}
