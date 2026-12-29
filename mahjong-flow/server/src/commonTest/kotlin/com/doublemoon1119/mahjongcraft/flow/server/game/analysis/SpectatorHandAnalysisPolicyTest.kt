package com.doublemoon1119.mahjongcraft.flow.server.game.analysis

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證各家聽牌與放銃牌只提供給看得到各家手牌的旁觀者，並由規則決定哪些牌會放銃。 */
class SpectatorHandAnalysisPolicyTest {
    /** 提供測試所需的內建規則。 */
    private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 內建規則使用的組件。 */
    private val componentRegistry = bundledCoreExtensionRegistries().componentRegistry

    /** 受測的政策。 */
    private val policy = SpectatorHandAnalysisPolicy(
        moduleRegistry = moduleRegistry,
        visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = componentRegistry),
        componentRegistry = componentRegistry,
    )

    /** 別家手上的三索，打出會讓聽三索與六索的玩家和牌。 */
    private val dangerous = FakeIdentifiedTileFactory.create(THREE_BAMBOO)

    /** 別家手上的東，與聽的牌無關。 */
    private val safe = FakeIdentifiedTileFactory.create(Tile.Honor.East)

    /** 旁觀者取得聽牌的那一家的分析，並知道別家哪些牌會放銃。 */
    @Test
    fun `a spectator sees the waits and the tiles that deal in`() {
        val game = game()

        val analysis = assertNotNull(policy.analysisFor(game, Uuid.random()))

        val waiting = game.tableState.players.first()
        assertEquals(setOf(waiting.id), analysis.readiness.keys)
        assertEquals(setOf(THREE_BAMBOO, SIX_BAMBOO), analysis.readiness.getValue(waiting.id).analysis.waitingTiles.map { it.tile }.toSet())
        assertEquals(setOf(dangerous.id), analysis.dealInTileIds)
    }

    /** 剩餘張數依聽牌的那一家看得到的牌計算，不扣除別家手上的牌。 */
    @Test
    fun `remaining counts ignore tiles only the spectator can see`() {
        val game = game()

        val analysis = assertNotNull(policy.analysisFor(game, Uuid.random()))

        val waits = analysis.readiness.getValue(game.tableState.players.first().id).analysis.waitingTiles
        assertEquals(4, waits.first { it.tile == THREE_BAMBOO }.remainingCount)
    }

    /** 對局中的玩家都不會取得，包含已經和牌的玩家。 */
    @Test
    fun `players of the match never get the analysis`() {
        val game = game()
        val won = game.copy(tableState = game.tableState.copy(finishedPlayerIds = setOf(game.tableState.players.last().id)))

        listOf(game, won).forEach { checked ->
            checked.tableState.players.forEach { player -> assertNull(policy.analysisFor(checked, player.id)) }
        }
    }

    /** 房間沒有對旁觀者公開手牌，或不開放旁觀時不提供。 */
    @Test
    fun `nothing is given when the room hides the hands`() {
        val game = game()
        val hidden = game.copy(flowConfig = game.flowConfig.copy(spectatorHandVisibility = SpectatorHandVisibility.HIDDEN))
        val closed = game.copy(flowConfig = game.flowConfig.copy(spectatingPolicy = SpectatingPolicy.DISABLED))

        assertNull(policy.analysisFor(hidden, Uuid.random()))
        assertNull(policy.analysisFor(closed, Uuid.random()))
    }

    /** 振聽的玩家不能榮和，仍然列出聽的牌與振聽狀態，但別家的牌不會放銃。 */
    @Test
    fun `a furiten player shows waits without dangerous tiles`() {
        val game = game(discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(SIX_BAMBOO)))

        val analysis = assertNotNull(policy.analysisFor(game, Uuid.random()))

        assertNotNull(analysis.readiness.values.single().analysis.statusIndicatorId)
        assertEquals(emptySet(), analysis.dealInTileIds)
    }

    /** 聽牌的玩家剛摸進一張牌時，依摸牌前的手牌分析。 */
    @Test
    fun `a drawn tile does not hide the waits`() {
        val game = game(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.North))

        val analysis = assertNotNull(policy.analysisFor(game, Uuid.random()))

        assertEquals(2, analysis.readiness.values.single().analysis.waitingTiles.size)
        assertEquals(setOf(dangerous.id), analysis.dealInTileIds)
    }

    /** 和牌後還能繼續和牌的玩家仍然提供，本局已經結束的玩家不提供。 */
    @Test
    fun `a winner is analyzed only while able to win again`() {
        val game = game(hasWon = true)
        val finished = game.copy(tableState = game.tableState.copy(finishedPlayerIds = setOf(game.tableState.players.first().id), currentPlayerIndex = 1))

        val analysis = assertNotNull(policy.analysisFor(game, Uuid.random()))
        val afterFinishing = assertNotNull(policy.analysisFor(finished, Uuid.random()))

        assertEquals(1, analysis.readiness.size)
        assertEquals(setOf(dangerous.id), analysis.dealInTileIds)
        assertEquals(emptyMap(), afterFinishing.readiness)
        assertEquals(emptySet(), afterFinishing.dealInTileIds)
    }

    /**
     * 第一家聽三索與六索，第二家手上有三索與東的對局，手牌對旁觀者公開。
     *
     * @param discardPile 聽牌的玩家的牌河。
     * @param lastDrawn 聽牌的玩家剛摸進的牌。沒有時為 null。
     * @param hasWon 聽牌的玩家本局是否已經和過牌。
     * @return 對局。
     */
    private fun game(discardPile: RiichiDiscardPile = RiichiDiscardPile(), lastDrawn: IdentifiedTile? = null, hasWon: Boolean = false): Game {
        val waiting = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = FakeHandFactory.create(tiles = tenpaiTiles).copy(lastDrawn = lastDrawn),
            discardPile = discardPile,
        )
        val holder = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            hand = FakeHandFactory.create(tiles = emptyList()).copy(tiles = listOf(dangerous, safe)),
            discardPile = RiichiDiscardPile(),
        )
        val config = RiichiRuleConfig()
        return Game(
            tableState = FakeRiichiTableStateFactory.create(players = listOf(if (hasWon) waiting.recordAction(GameAction.Tsumo) else waiting, holder), config = config),
            flowConfig = GameConfig(config).flowConfig.copy(spectatingPolicy = SpectatingPolicy.ENABLED, spectatorHandVisibility = SpectatorHandVisibility.REVEALED),
            hostId = waiting.id,
        )
    }

    /** 共用的牌。 */
    private companion object {
        /** 三索。 */
        val THREE_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 3)

        /** 六索。 */
        val SIX_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 6)

        /** 一氣通貫、五餅雀頭與四五索搭子，等待三索或六索。 */
        val tenpaiTiles: List<Tile> = (1..9).map { Tile.Numeric(Tile.Suit.Character, it) } +
            List(2) { Tile.Numeric(Tile.Suit.Dot, 5) } +
            listOf(4, 5).map { Tile.Numeric(Tile.Suit.Bamboo, it) }
    }
}
