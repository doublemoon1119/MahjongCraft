package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetPlayerDecisionOptionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [GameActionCandidateResolver] 解析指令帶入的動作與額外選牌的測試。 */
class GameActionCandidateResolverTest {
    /** 指令的玩家。 */
    private val playerId = Uuid.random()

    /** 三張同樣的 9 條，打出任何一張都能立直；手牌 token 依立牌順序分配，同牌面的第二張是 `9s_2`。 */
    private val nines = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 9)) }

    /**
     * 動作、決策與額外選牌都只依同一次讀到的對局解析：
     *
     * - 讀到之後立牌重新排列，同一個 token 在新的排列指另一張牌；解析仍取第一次讀到的那張。
     * - 只讀一次對局。
     * - 不存在的 token，或打出後不能立直的牌（例如 1 萬），解析不出結果。
     */
    @Test
    fun `an action and its tiles are resolved from one read of the game`() = runTest {
        val game = riichiTurn(nines)
        val reordered = game.copy(
            tableState = game.tableState.copy(
                players = game.tableState.players.map { player ->
                    if (player.id == playerId) player.copy(hand = player.hand.copy(tiles = player.hand.tiles.map(::swapFirstTwoNines))) else player
                },
            ),
        )
        val reads = mutableListOf(game, reordered)
        var readCount = 0
        val base = componentValidatedGameRepository(AuthoritativeStateStore(), componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
        val repository = object : GameRepository by base {
            override suspend fun getGame(gameId: Uuid): Game? {
                readCount++
                return reads.removeFirstOrNull() ?: reordered
            }
        }
        val membership = PlayerMembershipRepositoryImpl().also { it.claim(playerId, game.id) }
        val resolver = candidateResolver(repository, membership)
        val expected = assertNotNull(resolver.resolveActionSelection(game, playerId, RIICHI_TOKEN, listOf("9s_2")))
        assertNotEquals(
            illegal = expected.selectedTileIds,
            actual = resolver.resolveActionSelection(reordered, playerId, RIICHI_TOKEN, listOf("9s_2"))?.selectedTileIds,
        )
        reads.clear()
        reads += listOf(game, reordered)
        readCount = 0

        val resolved = assertNotNull(resolver.resolveActionSelection(playerId, RIICHI_TOKEN, listOf("9s_2")))

        assertEquals(expected, resolved)
        assertEquals(ActionDecision(game.id, assertNotNull(game.playerDecisionIdentity(playerId, PlayerActionContextResolver()))), resolved.decision)
        assertEquals(1, readCount)
        assertNull(resolver.resolveActionSelection(game, playerId, RIICHI_TOKEN, listOf("missing")))
        assertNull(resolver.resolveActionSelection(game, playerId, RIICHI_TOKEN, listOf("1m")))
    }

    /**
     * 把前兩張 9 條互換位置，其他牌不動。
     *
     * @param tile 立牌中的一張牌。
     * @return 互換後同一位置的牌。
     */
    private fun swapFirstTwoNines(tile: IdentifiedTile): IdentifiedTile = when (tile) {
        nines[0] -> nines[1]
        nines[1] -> nines[0]
        else -> tile
    }

    /**
     * 建立輪到 [playerId] 打牌、立牌含 [nines] 且能立直的對局。
     *
     * @param nines 三張 9 條。
     * @return 對局。
     */
    private fun riichiTurn(nines: List<IdentifiedTile>): Game {
        val tiles = listOf(
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 2),
            Tile.Numeric(Tile.Suit.Character, 3),
            Tile.Numeric(Tile.Suit.Character, 4),
            Tile.Numeric(Tile.Suit.Character, 5),
            Tile.Numeric(Tile.Suit.Character, 6),
            Tile.Numeric(Tile.Suit.Character, 7),
            Tile.Numeric(Tile.Suit.Character, 8),
            Tile.Numeric(Tile.Suit.Character, 9),
            Tile.Numeric(Tile.Suit.Dot, 1),
        ).map { FakeIdentifiedTileFactory.create(it) } + nines
        val player = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = tiles, lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))),
            components = riichiDeclarationComponents(),
            discardPile = RiichiDiscardPile(),
        ).copy(score = 25000)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(player) + listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it, discardPile = RiichiDiscardPile()) },
            config = RiichiRuleConfig(),
            components = riichiTableComponents(potPoints = 0),
            currentPlayerIndex = 0,
        )
        return Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
    }

    /**
     * 以內建規則建立解析器。
     *
     * @param repository 權威對局倉庫。
     * @param membership 玩家所在場地。
     * @return 解析器。
     */
    private fun candidateResolver(repository: GameRepository, membership: PlayerMembershipRepositoryImpl): GameActionCandidateResolver {
        val registry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val policy = GameVisibilityPolicyImpl(registry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
        return GameActionCandidateResolver(
            authority = testServerSessionAuthority(store = AuthoritativeStateStore(), memberships = membership, games = repository),
            moduleRegistry = registry,
            getPlayerDecisionOptions = GetPlayerDecisionOptionsUseCase(repository, AutomaticDecisionEvaluator(registry, policy)),
            visibilityPolicy = policy,
        )
    }

    private companion object {
        /** 立直動作的 token。 */
        const val RIICHI_TOKEN = "mahjongcraft:riichi/declare_riichi"
    }
}
