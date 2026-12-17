package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.FakePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [MatchSettlementReplays] 的測試：讀檔時已結束的場次在決定之前讓桌子忙碌，只取出一次。 */
class MatchSettlementReplaysTest {
    /** 各場地目前的對局。 */
    private val lookup = FakePresentationMatchLookup()

    /** 依目前場次判斷忙碌的追蹤器。 */
    private val tracker = TablePresentationBusyTracker(lookup, TableLocationRegistry()).apply { markSeeded() }

    /** 測試對象。 */
    private val replays = MatchSettlementReplays(tracker)

    /** 已結束的場次在取出並完成之前讓桌子忙碌，所以回房會等待。 */
    @Test
    fun `an ended match keeps its table busy until it is taken and completed`() {
        val game = ended(lookup.host(Uuid.random()))
        replays.start(listOf(game))

        assertTrue(tracker.isBusy(game.id))
        val lease = assertNotNull(replays.take(game.id, game.matchId))
        assertTrue(tracker.isBusy(game.id))
        lease.complete()
        assertFalse(tracker.isBusy(game.id))
    }

    /** 每個場地只取出一次。 */
    @Test
    fun `a venue is taken once`() {
        val game = ended(lookup.host(Uuid.random()))
        replays.start(listOf(game))

        assertNotNull(replays.take(game.id, game.matchId)).complete()
        assertNull(replays.take(game.id, game.matchId))
    }

    /** 進行中的場次不記下，也不讓桌子忙碌。 */
    @Test
    fun `a match in progress is not recorded`() {
        val game = lookup.host(Uuid.random())
        replays.start(listOf(game))

        assertFalse(tracker.isBusy(game.id))
        assertNull(replays.take(game.id, game.matchId))
    }

    /** 場地已換成別的場次時不交出，記下的 lease 當場完成。 */
    @Test
    fun `another match at the venue completes the recorded lease`() {
        val game = ended(lookup.host(Uuid.random()))
        replays.start(listOf(game))

        assertNull(replays.take(game.id, Uuid.random()))
        assertFalse(tracker.isBusy(game.id))
    }

    /** 場地已沒有對局時不交出，記下的 lease 當場完成。 */
    @Test
    fun `a venue without a match completes the recorded lease`() {
        val game = ended(lookup.host(Uuid.random()))
        replays.start(listOf(game))

        assertNull(replays.take(game.id, null))
        assertFalse(tracker.isBusy(game.id))
    }

    /** 結束 session 時完成全部 lease。 */
    @Test
    fun `clearing completes every lease`() {
        val first = ended(lookup.host(Uuid.random()))
        val second = ended(lookup.host(Uuid.random()))
        replays.start(listOf(first, second))

        replays.clear()

        assertFalse(tracker.isBusy(first.id))
        assertFalse(tracker.isBusy(second.id))
        assertNull(replays.take(first.id, first.matchId))
    }

    /**
     * 把 [game] 改成已結束、有終局結果的對局。
     *
     * @param game 進行中的對局。
     * @return 已結束的對局，場地與場次相同。
     */
    private fun ended(game: Game): Game = game.copy(
        isMatchOver = true,
        matchResult = MatchResult(
            matchId = game.matchId,
            players = game.tableState.players.mapIndexed { index, player ->
                MatchResultPlayer(playerId = player.id, isAi = false, finalScore = 25_000, rank = index + 1)
            },
        ),
    )
}
