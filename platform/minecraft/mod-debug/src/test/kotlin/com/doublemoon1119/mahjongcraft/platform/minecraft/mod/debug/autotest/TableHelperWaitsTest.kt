package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.createRiichiScenarioContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TableHelperWaits] 依讀到的場地判斷共用牌桌步驟的等待，不可能等到時失敗。 */
class TableHelperWaitsTest {
    private val game = createRiichiScenarioContext().currentGame

    /** 等待的那一場。 */
    private val matchId = game.matchId

    /** 那一場回來的房間。 */
    private val returnedRoom = Room(
        id = game.id,
        hostId = game.hostId,
        gameConfig = GameConfig(ruleConfig = game.tableState.config, flowConfig = game.flowConfig),
        lastMatchId = matchId,
    )

    private fun venue(game: Game? = null, room: Room? = null, ready: Boolean = false) = VenueSnapshot(game = game, room = room, readyGame = game?.takeIf { ready })

    /** 回房：只有那一場回來的房間算等到；還在進行或在等回房時繼續等。 */
    @Test
    fun `a match return is ready only for its own room`() {
        assertEquals(AutotestWaitOutcome.Ready(Unit), TableHelperWaits.matchReturn(venue(room = returnedRoom), matchId))
        assertTrue(TableHelperWaits.matchReturn(venue(game = game), matchId) is AutotestWaitOutcome.Pending)
        val over = game.copy(isMatchOver = true, pendingTransition = PendingGameTransition.ReturnToRoom)
        assertTrue(TableHelperWaits.matchReturn(venue(game = over), matchId) is AutotestWaitOutcome.Pending)
    }

    /** 回房：別場回來的房間、新建的房間、別的場次、牌桌被移除、結束卻沒有排定回房都失敗。 */
    @Test
    fun `a match return fails when it can no longer happen`() {
        val failures = listOf(
            venue(room = returnedRoom.copy(lastMatchId = Uuid.random())),
            venue(room = returnedRoom.copy(lastMatchId = null)),
            venue(game = game.copy(matchId = Uuid.random())),
            venue(),
            venue(game = game.copy(isMatchOver = true, pendingTransition = null)),
        )

        failures.forEach { assertTrue(TableHelperWaits.matchReturn(it, matchId) is AutotestWaitOutcome.Failed, "$it") }
    }

    /** 等某一場裡的條件：還在進行或在等回房時能等；換成別場、回到房間、被移除或結束卻沒有排定回房時不能。 */
    @Test
    fun `a match wait stops once the match is gone or over without a return`() {
        assertNull(TableHelperWaits.matchGoneReason(venue(game = game), matchId))
        assertNull(TableHelperWaits.matchGoneReason(venue(game = game.copy(isMatchOver = true, pendingTransition = PendingGameTransition.ReturnToRoom)), matchId))
        val gone = listOf(
            venue(game = game.copy(matchId = Uuid.random())),
            venue(room = returnedRoom),
            venue(),
            venue(game = game.copy(isMatchOver = true, pendingTransition = null)),
        )

        gone.forEach { assertNotNull(TableHelperWaits.matchGoneReason(it, matchId), "$it") }
    }

    /** 離開：沒有對局時等到；還在或在等回房時繼續等；換成別場或結束卻沒有排定回房時失敗。 */
    @Test
    fun `a match departure is ready once no game is at the table`() {
        assertEquals(AutotestWaitOutcome.Ready(Unit), TableHelperWaits.matchDeparture(venue(), matchId))
        assertEquals(AutotestWaitOutcome.Ready(Unit), TableHelperWaits.matchDeparture(venue(room = returnedRoom), matchId))
        assertTrue(TableHelperWaits.matchDeparture(venue(game = game), matchId) is AutotestWaitOutcome.Pending)
        val returning = game.copy(isMatchOver = true, pendingTransition = PendingGameTransition.ReturnToRoom)
        assertTrue(TableHelperWaits.matchDeparture(venue(game = returning), matchId) is AutotestWaitOutcome.Pending)
        assertTrue(TableHelperWaits.matchDeparture(venue(game = game.copy(matchId = Uuid.random())), matchId) is AutotestWaitOutcome.Failed)
        val stuck = game.copy(isMatchOver = true, pendingTransition = null)
        assertTrue(TableHelperWaits.matchDeparture(venue(game = stuck), matchId) is AutotestWaitOutcome.Failed)
    }

    /** 對局或房間：可以操作的對局或任何房間算等到；不能操作的對局繼續等；什麼都沒有時失敗。 */
    @Test
    fun `a game or a room settles on a ready game or any room`() {
        assertEquals(AutotestWaitOutcome.Ready(venue(game = game, ready = true)), TableHelperWaits.gameOrRoom(venue(game = game, ready = true)))
        assertEquals(AutotestWaitOutcome.Ready(venue(room = returnedRoom)), TableHelperWaits.gameOrRoom(venue(room = returnedRoom)))
        assertTrue(TableHelperWaits.gameOrRoom(venue(game = game)) is AutotestWaitOutcome.Pending)
        assertTrue(TableHelperWaits.gameOrRoom(venue()) is AutotestWaitOutcome.Failed)
        val ending = game.copy(isMatchOver = true, pendingTransition = PendingGameTransition.ReturnToRoom)
        assertTrue(TableHelperWaits.gameOrRoom(venue(game = ending)) is AutotestWaitOutcome.Pending)
        assertTrue(TableHelperWaits.gameOrRoom(venue(game = game.copy(isMatchOver = true, pendingTransition = null))) is AutotestWaitOutcome.Failed)
    }

    /** 兩次準備：第一次結束時，第二次收到回房的那一場；第二次失敗不算再次結束，第二次又結束才算。 */
    @Test
    fun `the second preparation starts from the returned match`() = runBlocking {
        suspend fun run(vararg results: PreparedGame): Pair<PreparationResult, List<Uuid?>> {
            val calls = mutableListOf<Uuid?>()
            val result = TableHelperWaits.prepareTwice { returnedFrom -> results[calls.size].also { calls += returnedFrom } }
            return result to calls
        }
        val other = Uuid.random()

        assertEquals(PreparationResult.READY to listOf<Uuid?>(null), run(PreparedGame.Ready))
        assertEquals(PreparationResult.FAILED to listOf<Uuid?>(null), run(PreparedGame.Failed))
        assertEquals(PreparationResult.READY_AFTER_RETURN to listOf(null, matchId), run(PreparedGame.Ended(matchId), PreparedGame.Ready))
        assertEquals(PreparationResult.FAILED to listOf(null, matchId), run(PreparedGame.Ended(matchId), PreparedGame.Failed))
        assertEquals(PreparationResult.ENDED_TWICE to listOf(null, matchId), run(PreparedGame.Ended(matchId), PreparedGame.Ended(other)))
    }

    /** 再準備：只從那一場回來的房間開始；那一場還在回房途中時繼續等；別場或別的房間（例如中間又開過一場）都失敗。 */
    @Test
    fun `a retry starts only from the room the match returned to`() {
        assertEquals(AutotestWaitOutcome.Ready(venue(room = returnedRoom)), TableHelperWaits.returnedRoom(venue(room = returnedRoom), matchId))
        assertTrue(TableHelperWaits.returnedRoom(venue(game = game), matchId) is AutotestWaitOutcome.Pending)
        val foreign = game.copy(matchId = Uuid.random())
        listOf(venue(game = foreign, ready = true), venue(room = returnedRoom.copy(lastMatchId = foreign.matchId)), venue()).forEach {
            assertTrue(TableHelperWaits.returnedRoom(it, matchId) is AutotestWaitOutcome.Failed, "$it")
        }
    }

    /** 設定寫入：照要求套用才成功；拒絕、套用別的設定、丟出例外都有原因；取消照樣丟出。 */
    @Test
    fun `a settings write succeeds only when applied as requested`() = runBlocking {
        val config = returnedRoom.gameConfig
        val other = config.copy(flowConfig = config.flowConfig.copy(spectatingPolicy = SpectatingPolicy.entries.first { it != config.flowConfig.spectatingPolicy }))

        fun updated(applied: GameConfig) = Outcome.Success(UpdateConfigResult(returnedRoom.copy(gameConfig = applied), previousConfig = returnedRoom.gameConfig, strategyReplacements = emptyList()))
        assertNull(TableHelperWaits.settingsWriteFailure(config) { updated(config) })
        assertNotNull(TableHelperWaits.settingsWriteFailure(config) { Outcome.Error(RoomError.RoomLayoutConflict(game.id)) })
        assertNotNull(TableHelperWaits.settingsWriteFailure(config) { updated(other) })
        assertTrue(TableHelperWaits.settingsWriteFailure(config) { error("runtime stopped") }?.contains("runtime stopped") == true)
        assertFailsWith<CancellationException> { TableHelperWaits.settingsWriteFailure(config) { throw CancellationException("cancelled") } }
        Unit
    }

    /** 開局後：只有要求的那一場算開好；房間、別場或什麼都沒有都失敗。 */
    @Test
    fun `a started match must be the requested one`() {
        assertEquals(AutotestWaitOutcome.Ready(game), TableHelperWaits.startedMatch(venue(game = game), matchId))
        listOf(venue(room = returnedRoom), venue(game = game.copy(matchId = Uuid.random())), venue()).forEach {
            assertTrue(TableHelperWaits.startedMatch(it, matchId) is AutotestWaitOutcome.Failed, "$it")
        }
    }

    /** 準備期間：同一場、那一場回來的房間、其餘都算被換掉。 */
    @Test
    fun `a prepared match is the same, returned or replaced`() {
        assertEquals(TableHelperWaits.PreparedMatch.Same(game), TableHelperWaits.preparedMatch(venue(game = game), matchId))
        assertEquals(TableHelperWaits.PreparedMatch.Returned, TableHelperWaits.preparedMatch(venue(room = returnedRoom), matchId))
        listOf(venue(game = game.copy(matchId = Uuid.random())), venue(room = returnedRoom.copy(lastMatchId = Uuid.random())), venue()).forEach {
            assertTrue(TableHelperWaits.preparedMatch(it, matchId) is TableHelperWaits.PreparedMatch.Replaced, "$it")
        }
    }
}
