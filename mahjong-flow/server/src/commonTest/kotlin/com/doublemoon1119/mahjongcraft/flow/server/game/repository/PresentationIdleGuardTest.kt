package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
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
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/** [PresentationIdleGuard] 在權威交易內擋下推進對局的寫入的測試。 */
class PresentationIdleGuardTest {
    /** 測試用倉庫。 */
    private val repository = componentValidatedGameRepository(AuthoritativeStateStore(), componentRegistry = bundledCoreExtensionRegistries().componentRegistry)

    /** 每一種寫入都在交易內以讀到的對局核對；忙碌時這筆寫入不生效。 */
    @Test
    fun `every write path is checked inside its transaction`() = runTest {
        val writes: List<suspend (Game) -> Unit> = listOf(
            { game -> repository.setTableState(game.tableState.copy(roundSerial = game.tableState.roundSerial + 1)) },
            { game -> repository.updateGame(game.id) { it!!.copy(automaticControlRevision = it.automaticControlRevision + 1) to Unit } },
            { game -> repository.removeTableState(game.id) },
        )
        writes.forEach { write ->
            val game = seed()
            val checked = mutableListOf<Game>()

            assertFailsWith<PresentationBusyDeferredException> {
                whenPresentationIdle(venueId = game.id, isBusy = { current, _ ->
                    checked += current
                    true
                }) { write(game) }
            }

            assertEquals(listOf(game), checked)
            assertEquals(game, repository.getGame(game.id))
        }
    }

    /** 第一次改變對局之後的寫入不再核對；其他場地的寫入不受這個守門限制。 */
    @Test
    fun `only writes before the first change of this venue are checked`() = runTest {
        val game = seed()
        val other = seed()
        var busy = false

        whenPresentationIdle(game.id, isBusy = { _, _ -> busy }) {
            busy = true
            touch(other.id)
            assertFailsWith<PresentationBusyDeferredException> { touch(game.id) }
            busy = false
            touch(game.id)
            busy = true
            touch(game.id)
        }

        assertEquals(game.automaticControlRevision + 2, assertNotNull(repository.getGame(game.id)).automaticControlRevision)
    }

    /** 交易內的核對之後、提交之前才開始的呈現不擋下這筆寫入，寫入照常提交。 */
    @Test
    fun `a presentation that starts after the check still lets the write commit`() = runTest {
        val game = seed()
        var busy = false

        whenPresentationIdle(game.id, isBusy = { _, _ -> busy }) {
            repository.updateGame(game.id) { current ->
                busy = true
                current!!.copy(automaticControlRevision = current.automaticControlRevision + 1) to Unit
            }
        }

        assertEquals(game.automaticControlRevision + 1, assertNotNull(repository.getGame(game.id)).automaticControlRevision)
    }

    /** 核對收到的預備只有同一個場地的那一個，沒有時為 null。 */
    @Test
    fun `the check receives only the write's own reservation`() = runTest {
        val game = seed()
        val owned = PresentationReservation {}
        val received = mutableListOf<PresentationReservation?>()

        listOf(game.id, Uuid.random()).forEach { venue ->
            whenPresentationIdle(venueId = game.id, isBusy = { _, reservation ->
                received += reservation
                true
            }) {
                assertFailsWith<PresentationBusyDeferredException> { withOwnedPresentationReservation(venue, owned) { touch(game.id) } }
            }
        }

        assertEquals(listOf(owned, null), received)
    }

    /**
     * 存入一局新的對局。
     *
     * @return 存入的對局。
     */
    private suspend fun seed(): Game {
        val table = FakeRiichiTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, config = RiichiRuleConfig())
        repository.setTableState(table)
        return checkNotNull(repository.getGame(table.id))
    }

    /**
     * 對 [gameId] 寫入一筆不影響流程的改變。
     *
     * @param gameId 場地。
     */
    private suspend fun touch(gameId: Uuid) {
        repository.updateGame(gameId) { it!!.copy(automaticControlRevision = it.automaticControlRevision + 1) to Unit }
    }
}
