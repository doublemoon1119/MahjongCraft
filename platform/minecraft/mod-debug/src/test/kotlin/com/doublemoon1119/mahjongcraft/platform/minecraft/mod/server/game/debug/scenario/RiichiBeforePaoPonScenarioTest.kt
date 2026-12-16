package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoLiability
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoYaku
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證包牌碰牌情境停在「碰了就成立包牌」的前一刻，且後續摸牌能讓呼叫者和牌。 */
class RiichiBeforePaoPonScenarioTest {
    /** 包牌情境使用的日麻規則設定。 */
    private val config = RiichiRuleConfig()

    /** 提供合法動作與包牌判定的規則模組。 */
    private val module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, config)

    /** 情境停在上家剛打出白、只有呼叫者能回應的反應視窗。 */
    @Test
    fun `waits for the invoking player to answer the discarded white`() {
        val (state, invoking) = buildScenario(invokingSeat = 1)
        val discarder = state.players[0]
        val pending = checkNotNull(state.pendingReaction)

        assertEquals(discarder.id, pending.discarderId)
        assertEquals(setOf(invoking.id), pending.eligiblePlayerIds)
        assertEquals(Tile.Honor.White, discarder.discardPile.entries.single().tile.tile)
        assertEquals(pending.tileId, discarder.discardPile.entries.single().tile.id)
    }

    /** 呼叫者原有的兩組碰都記錄被碰的牌，之後加槓時才有橫放牌可以疊上去。 */
    @Test
    fun `existing pons record their claimed tile`() {
        val (_, invoking) = buildScenario(invokingSeat = 1)

        assertTrue(invoking.hand.melds.all { meld -> meld.sourceTile != null && meld.sourceTile in meld.tiles })
    }

    /** 呼叫者可以合法碰上家的白。 */
    @Test
    fun `lets the invoking player pon the white`() {
        val (state, invoking) = buildScenario(invokingSeat = 2)
        val discarder = state.players[1]
        val calledTile = discarder.discardPile.entries.single().tile

        val contextState = state.copy(
            players = state.players.map {
                if (it.id == invoking.id) it.copy(hand = invoking.hand.copy(lastDrawn = null)) else it
            },
        )
        val actions = module.createLegalActionValidator().getLegalActions(
            context = LegalActionContext.discardReaction(contextState, invoking.id, discarder.id, calledTile),
        )

        assertTrue(actions.any { it is GameAction.Pon }, "Expected a pon among $actions.")
    }

    /** 呼叫者已碰出發、中兩組，碰白即為第 3 組三元牌副露，責任歸上家。 */
    @Test
    fun `makes the discarder liable once the white is ponned`() {
        val (state, invoking) = buildScenario(invokingSeat = 0)
        val discarder = state.players[3]
        val calledTile = discarder.discardPile.entries.single().tile
        val direction = state.relativeDirectionOf(invoking.id, discarder.id)

        val claimed = module.beforeDiscardClaimed(invoking, MeldType.Pon, calledTile, direction)

        assertEquals(
            expected = listOf(Tile.Honor.Green, Tile.Honor.Red),
            actual = invoking.hand.exposedMelds.map { meld -> meld.tiles.map { it.tile }.distinct().single() },
        )
        assertEquals(RiichiPaoLiability(RiichiPaoYaku.Daisangen, direction), claimed.values[RiichiPlayerComponents.PAO_LIABILITY])
    }

    /** 活牌最前端交錯排著四萬與一萬，呼叫者輪到時第一張就是和牌張。 */
    @Test
    fun `puts the winning tiles at the front of the live wall`() {
        val (state, _) = buildScenario(invokingSeat = 0)

        assertEquals(
            expected = listOf(4, 1, 4, 1, 4, 1).map { Tile.Numeric(Tile.Suit.Character, it) },
            actual = state.tileWall.getAllTiles().take(6).map { it.tile },
        )
    }

    /** 其他三家無法碰呼叫者打出的北，也無法碰吃和牌張。 */
    @Test
    fun `keeps the opponents from claiming the north or the winning tiles`() {
        val (state, invoking) = buildScenario(invokingSeat = 0)
        val guarded = listOf(Tile.Honor.North, Tile.Numeric(Tile.Suit.Character, 1), Tile.Numeric(Tile.Suit.Character, 4))

        state.players.filter { it.id != invoking.id }.forEach { opponent ->
            val tiles = opponent.hand.standingTiles.map { it.tile }
            guarded.forEach { tile ->
                assertTrue(tiles.count { it == tile } <= 1, "Expected an opponent to hold at most one $tile.")
            }
            assertTrue(Tile.Numeric(Tile.Suit.Character, 2) !in tiles, "Expected an opponent not to hold 2m for a chi.")
            assertTrue(Tile.Numeric(Tile.Suit.Character, 5) !in tiles, "Expected an opponent not to hold 5m for a chi.")
        }
    }

    /** 每張牌都只出現在一個位置，總數與整副牌相同。 */
    @Test
    fun `places every tile exactly once`() {
        val (state, _) = buildScenario(invokingSeat = 3)
        val placed = state.players.flatMap { player -> player.hand.allTiles + player.discardPile.entries.map { it.tile } } +
            state.tileWall.getAllTiles() + state.reservedWallTiles

        assertEquals(placed.size, placed.map { it.id }.toSet().size)
        assertEquals(module.createWallFactory(module.config.maxPlayers).create(Random(0)).getAllTiles().size, placed.size)
    }

    /**
     * 建立四人日麻的包牌情境並回傳指定呼叫者。
     *
     * @param invokingSeat 呼叫者的座位索引。
     * @return 情境桌況與呼叫者玩家。
     */
    private fun buildScenario(invokingSeat: Int): Pair<TableState, MahjongPlayer> {
        val players = Wind.entries.map { FakeMahjongPlayerFactory.create(initialSeat = it, components = riichiDeclarationComponents()) }
        val game = Game(tableState = FakeRiichiTableStateFactory.create(players = players, config = config), flowConfig = GameFlowConfig())
        val scenario = RiichiDebugGameScenarios.all.single { it.id == "mahjongcraft:riichi/debug/before_pao_pon" }

        val state = scenario.build(DebugGameScenarioContext(game, players[invokingSeat].id, bundledCoreExtensionRegistries().componentRegistry)).game.tableState

        return state to state.players[invokingSeat]
    }
}
