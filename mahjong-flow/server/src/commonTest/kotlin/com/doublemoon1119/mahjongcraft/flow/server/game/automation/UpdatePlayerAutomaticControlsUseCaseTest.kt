package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [UpdatePlayerAutomaticControlsUseCase] 的原子驗證與更新測試。 */
class UpdatePlayerAutomaticControlsUseCaseTest {
    /** 測試共用的 repository、規則 registry 與 use case。 */
    private class Fixtures {
        /** 測試用對局 repository。 */
        val gameRepository = FakeGameRepository()

        /** 包含內建規則的 module registry。 */
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

        /** 本次受測 use case。 */
        val useCase = UpdatePlayerAutomaticControlsUseCase(gameRepository, moduleRegistry)

        /**
         * 建立並保存一場四人日麻對局。
         *
         * @param automaticControlRevision 對局目前的自動操作 revision。
         * @param enabledControlIds 測試玩家目前啟用的控制 ID。
         * @param isMatchOver 對局是否已結束。
         * @return 建立的對局與測試玩家 ID。
         */
        fun createGame(
            automaticControlRevision: Long = 0L,
            enabledControlIds: Set<String> = emptySet(),
            isMatchOver: Boolean = false,
        ): Pair<Game, Uuid> {
            val playerId = Uuid.random()
            val players = listOf(playerId, Uuid.random(), Uuid.random(), Uuid.random()).map { id ->
                FakeMahjongPlayerFactory.create(id = id)
            }
            val game = Game(
                tableState = FakeRiichiTableStateFactory.create(
                    players = players,
                    config = RiichiRuleConfig(),
                ),
                flowConfig = GameFlowConfig(),
                enabledAutomaticControlIdsByPlayerId = if (enabledControlIds.isEmpty()) {
                    emptyMap()
                } else {
                    mapOf(playerId to enabledControlIds)
                },
                automaticControlRevision = automaticControlRevision,
                isMatchOver = isMatchOver,
            )
            gameRepository.setGame(game)
            return game to playerId
        }
    }

    /** 合法變更應替換集合並只遞增一次 revision。 */
    @Test
    fun `accepted change replaces controls and increments revision`() = runTest {
        val fixtures = Fixtures()
        val (game, playerId) = fixtures.createGame(automaticControlRevision = 4L)
        val enabledIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI)

        val result = fixtures.useCase(
            gameId = game.id,
            playerId = playerId,
            expectedMatchId = game.matchId,
            expectedRevision = 4L,
            enabledControlIds = enabledIds,
        )

        val accepted = assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(result)
        assertTrue(accepted.changed)
        assertEquals(5L, accepted.snapshot.revision)
        assertEquals(enabledIds, accepted.snapshot.enabledControlIds)
        val saved = fixtures.gameRepository.getGame(game.id)
        assertEquals(5L, saved?.automaticControlRevision)
        assertEquals(enabledIds, saved?.enabledAutomaticControlIdsByPlayerId?.get(playerId))
    }

    /** 規則強制打開的控制列在快照裡，但不寫進玩家的選擇；玩家關掉它只改自己的選擇，強制照樣生效。 */
    @Test
    fun `forced controls stay out of the stored preferences`() = runTest {
        val fixtures = Fixtures()
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5))
        val (state, winner) = lockedSichuanWinner(drawn)
        val game = Game(
            tableState = state,
            flowConfig = GameFlowConfig(),
            enabledAutomaticControlIdsByPlayerId = mapOf(winner.id to setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI)),
        )
        fixtures.gameRepository.setGame(game)

        val result = fixtures.useCase(
            gameId = game.id,
            playerId = winner.id,
            expectedMatchId = game.matchId,
            expectedRevision = 0L,
            enabledControlIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN),
        )

        val accepted = assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(result)
        assertEquals(setOf(BuiltInAutomaticControlIds.AUTO_WIN), accepted.snapshot.enabledControlIds)
        assertEquals(setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI), accepted.snapshot.forcedControlIds)
        assertEquals(setOf(BuiltInAutomaticControlIds.AUTO_WIN), fixtures.gameRepository.getGame(game.id)?.enabledAutomaticControlIdsByPlayerId?.get(winner.id))
    }

    /** 集合實際改變時以這一場的場次通知一次；未改變、過期、別場與被拒的更新都不通知。 */
    @Test
    fun `only an adopted change notifies with its match`() = runTest {
        val fixtures = Fixtures()
        val (game, playerId) = fixtures.createGame(automaticControlRevision = 2L, enabledControlIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN))
        val notified = mutableListOf<Pair<Uuid, Uuid>>()
        suspend fun update(expectedMatchId: Uuid = game.matchId, expectedRevision: Long = 2L, enabledControlIds: Set<String>) = fixtures.useCase(
            gameId = game.id,
            playerId = playerId,
            expectedMatchId = expectedMatchId,
            expectedRevision = expectedRevision,
            enabledControlIds = enabledControlIds,
            onChanged = { gameId, matchId -> notified += gameId to matchId },
        )

        assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(update(enabledControlIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN)))
        assertIs<UpdatePlayerAutomaticControlsResult.Stale>(update(expectedRevision = 1L, enabledControlIds = emptySet()))
        assertIs<UpdatePlayerAutomaticControlsResult.Stale>(update(expectedMatchId = Uuid.random(), enabledControlIds = emptySet()))
        assertIs<UpdatePlayerAutomaticControlsResult.Rejected>(update(enabledControlIds = setOf("example:unknown")))
        assertEquals(emptyList(), notified)

        assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(update(enabledControlIds = emptySet()))
        assertEquals(listOf(game.id to game.matchId), notified)
    }

    /** 權威儲存要求寫入證明時，合法變更經場地寫入提交並保存。 */
    @Test
    fun `an accepted change commits under enforced venue write proofs`() = runTest {
        val repository = componentValidatedGameRepository(AuthoritativeStateStore(enforcesVenueWriteProofs = true), componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
        val source = Fixtures()
        val (game, playerId) = source.createGame()
        repository.updateGame(game.id) { game to Unit }
        val enabledIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN)

        val result = UpdatePlayerAutomaticControlsUseCase(repository, source.moduleRegistry)(
            gameId = game.id,
            playerId = playerId,
            expectedMatchId = game.matchId,
            expectedRevision = 0L,
            enabledControlIds = enabledIds,
        )

        assertTrue(assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(result).changed)
        assertEquals(enabledIds, repository.getGame(game.id)?.enabledAutomaticControlIdsByPlayerId?.get(playerId))
    }

    /** revision 已用完時這次更新失敗，不繞回也不改動已保存的對局。 */
    @Test
    fun `an exhausted revision fails the change without mutation`() = runTest {
        val fixtures = Fixtures()
        val (game, playerId) = fixtures.createGame(automaticControlRevision = Long.MAX_VALUE)

        assertFailsWith<IllegalStateException> {
            fixtures.useCase(
                gameId = game.id,
                playerId = playerId,
                expectedMatchId = game.matchId,
                expectedRevision = Long.MAX_VALUE,
                enabledControlIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN),
            )
        }
        assertEquals(game, fixtures.gameRepository.getGame(game.id))
    }

    /** 等值提交應接受但不製造新的 revision。 */
    @Test
    fun `accepted no-op keeps revision unchanged`() = runTest {
        val fixtures = Fixtures()
        val enabledIds = setOf(BuiltInAutomaticControlIds.DECLINE_CALLS)
        val (game, playerId) = fixtures.createGame(3L, enabledIds)

        val result = fixtures.useCase(
            gameId = game.id,
            playerId = playerId,
            expectedMatchId = game.matchId,
            expectedRevision = 3L,
            enabledControlIds = enabledIds,
        )

        val accepted = assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(result)
        assertFalse(accepted.changed)
        assertEquals(3L, accepted.snapshot.revision)
        assertEquals(3L, fixtures.gameRepository.getGame(game.id)?.automaticControlRevision)
    }

    /** 過期 revision 應回傳最新快照且不修改權威狀態。 */
    @Test
    fun `stale revision returns current snapshot without update`() = runTest {
        val fixtures = Fixtures()
        val currentIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN)
        val (game, playerId) = fixtures.createGame(7L, currentIds)

        val result = fixtures.useCase(
            gameId = game.id,
            playerId = playerId,
            expectedMatchId = game.matchId,
            expectedRevision = 6L,
            enabledControlIds = setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI),
        )

        val stale = assertIs<UpdatePlayerAutomaticControlsResult.Stale>(result)
        assertEquals(7L, stale.snapshot.revision)
        assertEquals(currentIds, stale.snapshot.enabledControlIds)
        assertEquals(currentIds, fixtures.gameRepository.getGame(game.id)?.enabledAutomaticControlIdsByPlayerId?.get(playerId))
    }

    /** 請求的那一場已被另一場取代時，回傳目前這一場的快照且不修改權威狀態。 */
    @Test
    fun `a request for another match returns the current snapshot without update`() = runTest {
        val fixtures = Fixtures()
        val currentIds = setOf(BuiltInAutomaticControlIds.AUTO_WIN)
        val (game, playerId) = fixtures.createGame(7L, currentIds)

        val result = fixtures.useCase(
            gameId = game.id,
            playerId = playerId,
            expectedMatchId = Uuid.random(),
            expectedRevision = 7L,
            enabledControlIds = setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI),
        )

        val stale = assertIs<UpdatePlayerAutomaticControlsResult.Stale>(result)
        assertEquals(game.matchId, stale.snapshot.matchId)
        assertEquals(7L, stale.snapshot.revision)
        assertEquals(currentIds, stale.snapshot.enabledControlIds)
        assertEquals(game, fixtures.gameRepository.getGame(game.id))
    }

    /** 目前規則未支援的合法 ID 應整批拒絕。 */
    @Test
    fun `unsupported control rejects entire update`() = runTest {
        val fixtures = Fixtures()
        val (game, playerId) = fixtures.createGame()

        val result = fixtures.useCase(game.id, playerId, game.matchId, 0L, setOf("example:auto_action"))

        val rejected = assertIs<UpdatePlayerAutomaticControlsResult.Rejected>(result)
        assertEquals(AutomaticControlUpdateRejection.UNSUPPORTED_CONTROL_ID, rejected.reason)
        assertTrue(fixtures.gameRepository.getGame(game.id)?.enabledAutomaticControlIdsByPlayerId.isNullOrEmpty())
    }

    /** 非 namespaced ID 應在建立 Game 前被拒絕，不讓 domain constructor 拋出例外。 */
    @Test
    fun `invalid control id is rejected without mutation`() = runTest {
        val fixtures = Fixtures()
        val (game, playerId) = fixtures.createGame()

        val result = fixtures.useCase(game.id, playerId, game.matchId, 0L, setOf("auto_win"))

        val rejected = assertIs<UpdatePlayerAutomaticControlsResult.Rejected>(result)
        assertEquals(AutomaticControlUpdateRejection.INVALID_CONTROL_ID, rejected.reason)
        assertTrue(fixtures.gameRepository.getGame(game.id)?.enabledAutomaticControlIdsByPlayerId.isNullOrEmpty())
    }

    /** 非對局成員不得取得個人快照或修改其他玩家狀態。 */
    @Test
    fun `non-member is rejected without snapshot`() = runTest {
        val fixtures = Fixtures()
        val (game, _) = fixtures.createGame()

        val result = fixtures.useCase(game.id, Uuid.random(), game.matchId, 0L, emptySet())

        val rejected = assertIs<UpdatePlayerAutomaticControlsResult.Rejected>(result)
        assertEquals(AutomaticControlUpdateRejection.PLAYER_NOT_IN_GAME, rejected.reason)
        assertNull(rejected.snapshot)
    }

    /** 每位成員只取得自己的控制集合，另一位玩家的變更不得混入快照。 */
    @Test
    fun `member snapshots expose only their own enabled controls`() = runTest {
        val fixtures = Fixtures()
        val (game, firstPlayerId) = fixtures.createGame()
        val secondPlayerId = game.tableState.players.first { it.id != firstPlayerId }.id

        val first = assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(
            value = fixtures.useCase(game.id, firstPlayerId, game.matchId, 0L, setOf(BuiltInAutomaticControlIds.AUTO_WIN)),
        )
        val second = assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(
            value = fixtures.useCase(game.id, secondPlayerId, game.matchId, 1L, setOf(BuiltInAutomaticControlIds.DECLINE_CALLS)),
        )
        val firstNoOp = assertIs<UpdatePlayerAutomaticControlsResult.Accepted>(
            value = fixtures.useCase(game.id, firstPlayerId, game.matchId, 2L, setOf(BuiltInAutomaticControlIds.AUTO_WIN)),
        )

        assertEquals(setOf(BuiltInAutomaticControlIds.AUTO_WIN), first.snapshot.enabledControlIds)
        assertEquals(setOf(BuiltInAutomaticControlIds.DECLINE_CALLS), second.snapshot.enabledControlIds)
        assertEquals(setOf(BuiltInAutomaticControlIds.AUTO_WIN), firstNoOp.snapshot.enabledControlIds)
        assertEquals(2L, firstNoOp.snapshot.revision)
    }

    /** 不存在或已結束的對局不得接受更新。 */
    @Test
    fun `unavailable games reject updates`() = runTest {
        val fixtures = Fixtures()
        val missing = fixtures.useCase(Uuid.random(), Uuid.random(), Uuid.random(), 0L, emptySet())
        assertEquals(
            expected = AutomaticControlUpdateUnavailableReason.GAME_NOT_FOUND,
            actual = assertIs<UpdatePlayerAutomaticControlsResult.Unavailable>(missing).reason,
        )

        val (finishedGame, playerId) = fixtures.createGame(isMatchOver = true)
        val finished = fixtures.useCase(finishedGame.id, playerId, finishedGame.matchId, 0L, emptySet())
        assertEquals(
            expected = AutomaticControlUpdateUnavailableReason.MATCH_OVER,
            actual = assertIs<UpdatePlayerAutomaticControlsResult.Unavailable>(finished).reason,
        )
    }

    /**
     * 血流成河、東家本局已榮和的四川桌況，東家剛摸到一張牌。
     *
     * @param drawn 東家剛摸到的牌。
     * @return 桌況與東家。
     */
    private fun lockedSichuanWinner(drawn: IdentifiedTile): Pair<TableState, MahjongPlayer> {
        val tiles = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 9).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, it)) }
        val winner = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = tiles, lastDrawn = drawn), discardPile = SichuanDiscardPile())
            .copy(actionHistory = listOf(GameAction.Ron(Uuid.random())))
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it, discardPile = SichuanDiscardPile()) }
        val state = FakeTableStateFactory.create(players = listOf(winner) + others, config = SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_FLOW))
        return state to winner
    }
}
