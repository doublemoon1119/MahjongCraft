package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** [withExpectedMatch] 以載入代數區分同一場在讀檔前後的工作。 */
class ExpectedMatchTest {
    /** 權威儲存區。 */
    private val store = AuthoritativeStateStore()

    /** 使用真實權威儲存區的儲存庫。 */
    private val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

    /** 範圍讀到的那次載入照常寫入。 */
    @Test
    fun `a write in the same load is accepted`() = runTest {
        val game = load(game())
        val generation = store.getGameVersioned(game.id).version.loadGeneration

        withExpectedMatch(game.id, game.matchId, generation) {
            repository.updateGame(game.id) { it?.copy(isMatchOver = true) to Unit }
        }

        assertTrue(repository.getGame(game.id)!!.isMatchOver)
    }

    /** 範圍讀到對局之後，同一場以相同內容重新載入：寫入被拒，對局維持載入的內容。 */
    @Test
    fun `a write after a reload of the same match is rejected`() = runTest {
        val game = load(game())
        val generation = store.getGameVersioned(game.id).version.loadGeneration

        withExpectedMatch(game.id, game.matchId, generation) {
            store.load(store.snapshot())
            assertFailsWith<MatchReplacedException> { repository.updateGame(game.id) { it?.copy(isMatchOver = true) to Unit } }
        }

        assertEquals(game, repository.getGame(game.id))
    }

    /** 同一場的巢狀範圍沿用外層的載入代數：內層以讀檔之後的代數宣告也不能替外層寫入。 */
    @Test
    fun `a nested scope for the same match keeps the outer load generation`() = runTest {
        val game = load(game())
        val outer = store.getGameVersioned(game.id).version.loadGeneration

        withExpectedMatch(game.id, game.matchId, outer) {
            store.load(store.snapshot())
            val reloaded = store.getGameVersioned(game.id).version.loadGeneration
            assertFailsWith<MatchReplacedException> {
                withExpectedMatch(game.id, game.matchId, reloaded) { repository.updateGame(game.id) { it?.copy(isMatchOver = true) to Unit } }
            }
        }

        assertEquals(game, repository.getGame(game.id))
    }

    /**
     * 建立進行中的對局。
     *
     * @return 對局。
     */
    private fun game(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(),
    )

    /**
     * 以只有 [game] 的狀態載入權威儲存區。
     *
     * @param game 對局。
     * @return 載入後的對局。
     */
    private suspend fun load(game: Game): Game {
        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game)))
        return repository.getGame(game.id)!!
    }
}
