package com.doublemoon1119.mahjongcraft.example.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectedValueAiStrategy
import com.doublemoon1119.mahjongcraft.example.ExampleMahjongExtension
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingIds
import com.doublemoon1119.mahjongcraft.extension.testing.registry.extensionTestRegistries
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.toRiichiSnapshotForTests
import com.doublemoon1119.mahjongcraft.rules.testing.aiStrategyServices
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** [ExampleCautiousAiStrategy] 透過公開 API 沿用內建期望值策略的測試。 */
class ExampleCautiousAiStrategyTest {
    /** 已登記所有內建規則的執行期服務。 */
    private val services = bundledCoreExtensionRegistries().aiStrategyServices()

    /** 範例擴充登記的謹慎策略在建立時收到平台的服務，並使用調整過的資訊範圍與參數。 */
    @Test
    fun `the extension registers the tuned expected value strategy`() {
        val definitions = mutableListOf<MahjongAiStrategyDefinition>()
        ExampleMahjongExtension().registerAiStrategies(
            registry = object : MahjongAiStrategyRegistrar {
                override fun register(definition: MahjongAiStrategyDefinition) {
                    definitions += definition
                }

                override fun registerRuleDefault(ruleModuleId: String, strategyKey: String) = Unit
            },
        )

        val strategy = assertIs<ExpectedValueAiStrategy>(definitions.single { it.key == ExampleAiStrategyIds.CAUTIOUS }.factory(services))

        assertEquals(ExampleCautiousAiStrategy.LEVEL, strategy.level)
        assertEquals(ExampleCautiousAiStrategy.PARAMETERS, strategy.parameters)
        assertTrue(strategy.level.considersFutureRisk)
    }

    /** 範例規則沒有選擇策略的 AI 使用謹慎策略，其他規則不受影響。 */
    @Test
    fun `the sample rule uses the cautious strategy by default`() {
        val strategies = extensionTestRegistries(listOf(ExampleMahjongExtension())).aiStrategyRegistry

        assertEquals(ExampleAiStrategyIds.CAUTIOUS, strategies.defaultKeyFor(ExamplePairingIds.RULE_MODULE))
        assertEquals(strategies.defaultKey, strategies.defaultKeyFor("example:other"))
        assertEquals(emptyList(), strategies.unusableRuleDefaults())
    }

    /** 在日麻牌桌上能用平台提供的規則模組與對手模型做決定：能自摸時自摸，否則打出手上的一張牌。 */
    @Test
    fun `the strategy decides on a riichi table through the platform services`() = runTest {
        val strategy = ExampleCautiousAiStrategy.create(services)
        val winningHand = Hand(
            tiles = listOf(m(1), m(2), m(3), m(4), m(5), m(6), m(7), m(8), m(9), p(1), p(1), s(3), s(4)).map(FakeIdentifiedTileFactory::create),
            lastDrawn = FakeIdentifiedTileFactory.create(s(5)),
        )
        val waitingHand = winningHand.copy(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.North))

        assertEquals(GameCommand.Tsumo, strategy.decideGameCommand(context(winningHand, legalActions = listOf(GameAction.Tsumo))))
        val discard = assertIs<GameCommand.Discard>(strategy.decideGameCommand(context(waitingHand)))
        assertTrue(discard.tileId in (waitingHand.tiles + listOfNotNull(waitingHand.lastDrawn)).map { it.id })
    }

    /**
     * 建立四人日麻牌桌上南家自己回合的決策情境。
     *
     * @param hand 南家的手牌。
     * @param legalActions 呼叫端提供的合法動作。
     * @return 以南家為觀察者的決策情境。
     */
    private fun context(hand: Hand, legalActions: List<GameAction> = emptyList()): AiDecisionContext {
        val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, hand = if (wind == Wind.SOUTH) hand else Hand()).copy(score = 25000)
        }
        val self = players[1]
        val config = RiichiRuleConfig()
        val table = FakeRiichiTableStateFactory.create(
            players = players,
            config = config,
            tileWall = TileWall(List(LIVE_TILES + config.reservedTileCount) { FakeIdentifiedTileFactory.create(p(5)) }),
            components = riichiTableComponents(potPoints = 0),
            currentPlayerIndex = 1,
        )
        return AiDecisionContext(
            snapshot = table.toRiichiSnapshotForTests(self.id),
            selfId = self.id,
            phase = AiDecisionPhase.OwnTurn,
            legalActions = legalActions,
        )
    }

    /** 牌面捷徑：萬子。 */
    private fun m(rank: Int): Tile = Tile.Numeric(Tile.Suit.Character, rank)

    /** 牌面捷徑：筒子。 */
    private fun p(rank: Int): Tile = Tile.Numeric(Tile.Suit.Dot, rank)

    /** 牌面捷徑：索子。 */
    private fun s(rank: Int): Tile = Tile.Numeric(Tile.Suit.Bamboo, rank)

    /** 測試用的固定值。 */
    private companion object {
        /** 牌山中扣除王牌後還能摸的張數。 */
        const val LIVE_TILES = 56
    }
}
