package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioLoadResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/**
 * 換上情境；牌桌上的對局已結束時先以指定座位重開一場再換上，例如自動測試的上一個情境在載入前已打完。
 *
 * - 受理時（伺服器主執行緒）固定牌桌、第一次看到的場次或房間，以及牌桌已採用的情境換上次數。之後只動這張桌。
 * - 整個流程帶著要換掉的場次：等待中那一場結束回房時，只在房間的上一場就是它時重開；中間有人開完另一場、
 *   另一筆載入先換上，或呼叫者離開這張桌時拒絕。
 * - 重開以讀到的房間為準，房間在開局前變了就拒絕。開局確定沒有被採用時撤銷為它預先做的成就與事件排除。
 * - 重開的那一場在換上前又結束時再重開一次。
 * - 等待、開局與換上共用一個期限（以遊戲時間計）。開局被採用後才到期時回報已開出的場次，不再寫入；換上被採用即為終點。
 *
 * @property loader 換上情境。
 * @property registry 受理時確認情境存在。
 * @property stateStore 受理時讀牌桌已發布的狀態。
 * @property membershipRepository 每次改動前確認呼叫者仍在這張桌。
 * @property gameRepository 讀牌桌上的對局。
 * @property roomRepository 讀牌桌上的房間。
 * @property exclusions 重開的場次預先排除成就與事件。
 * @property clock 期限的時鐘。
 */
class DebugScenarioRecovery(
    private val loader: DebugGameScenarioLoader,
    private val registry: DebugGameScenarioRegistry,
    private val stateStore: AuthoritativeStateStore,
    private val membershipRepository: PlayerMembershipRepository,
    private val gameRepository: GameRepository,
    private val roomRepository: RoomRepository,
    private val exclusions: GameEventExclusions,
    private val clock: MonotonicClock,
) {
    /**
     * 在伺服器主執行緒受理一次恢復載入。
     *
     * @param playerId 發起的玩家。
     * @param scenarioId 情境識別碼。
     * @param seat 需要重開時呼叫者要坐的座位，以開場座位順序的位置表示。
     * @param start 以發起的玩家的名義開局並等結果，見 [RecoveryRequest.start]。
     * @return 受理的請求；情境不存在、呼叫者不在任何牌桌或座位超出人數時為拒絕原因。
     */
    internal fun accept(playerId: Uuid, scenarioId: String, seat: Int, start: MatchStart): Accepted {
        if (registry.get(scenarioId) == null) return Accepted.Rejected("Unknown scenario: $scenarioId")
        val state = stateStore.published.value.snapshot
        val game = state.games.values.firstOrNull { game -> game.tableState.players.any { it.id == playerId } }
        val room = if (game == null) state.rooms.values.firstOrNull { playerId in it.playerIds } else null
        val tableId = game?.id ?: room?.id ?: return Accepted.Rejected("Player is not in a Mahjong game")
        val seatCount = game?.tableState?.players?.size ?: room?.playerIds?.size ?: 0
        if (seat >= seatCount) return Accepted.Rejected("Seat $seat does not exist at a table of $seatCount players")
        return Accepted.Request(
            request = RecoveryRequest(
                playerId = playerId,
                scenarioId = scenarioId,
                seat = seat,
                tableId = tableId,
                expectedMatchId = game?.matchId ?: room?.lastMatchId,
                loadSerial = loader.loadSerial(tableId),
                deadline = clock.now() + TIMEOUT,
                start = start,
            ),
        )
    }

    /**
     * 執行受理的恢復載入，見類別說明。
     *
     * @param request 受理的請求。
     * @return 結果。換上已被採用而之後的呈現失敗、或開局的結果不明時，拒絕原因註明已做的改動。
     */
    @Suppress("TooGenericExceptionCaught")
    internal suspend fun load(request: RecoveryRequest): DebugScenarioRecoveryResult {
        var expectedMatchId = request.expectedMatchId
        var restartedMatchId: Uuid? = null
        while (true) {
            val stage = restartedMatchId?.let { "; started match $it, but the scenario was not loaded" }.orEmpty()
            fun rejected(reason: String) = DebugScenarioRecoveryResult.Rejected(reason + stage)
            if (clock.now() >= request.deadline) return rejected("The table did not become ready within $TIMEOUT")
            if (membershipRepository.getVenueId(request.playerId) != request.tableId) return rejected("The player left the table")
            if (loader.loadSerial(request.tableId) != request.loadSerial) return rejected("Another scenario load replaced the game first")
            val game = gameRepository.getGame(request.tableId)
            if (game != null) {
                if (expectedMatchId == null || game.matchId != expectedMatchId) return rejected("The table started another match ${game.matchId}")
                if (game.isMatchOver) {
                    delay(POLL_INTERVAL)
                    continue
                }
                val expected = ExpectedLoad(expectedMatchId, request.loadSerial)
                when (val loaded = loader.loadExpecting(request.playerId, request.scenarioId, request.tableId, expected, request.deadline)) {
                    is ExpectedLoadResult.Loaded -> return when (val result = loaded.result) {
                        is DebugGameScenarioLoadResult.Success -> DebugScenarioRecoveryResult.Loaded(result.scenarioId, restartedMatchId)
                        is DebugGameScenarioLoadResult.Rejected -> {
                            val restarted = restartedMatchId?.let { " after starting match $it" }.orEmpty()
                            DebugScenarioRecoveryResult.Rejected("The scenario was installed$restarted, but ${result.reason}")
                        }
                    }

                    ExpectedLoadResult.Ended -> continue
                    is ExpectedLoadResult.Rejected -> return rejected(loaded.reason)
                }
            }
            val room = roomRepository.getRoom(request.tableId) ?: return rejected("The table no longer exists")
            if (room.lastMatchId != expectedMatchId) return rejected("The table finished another match ${room.lastMatchId}")
            if (request.playerId !in room.playerIds) return rejected("The player is not in the room")
            if (request.seat >= room.playerIds.size) return rejected("Seat ${request.seat} does not exist in a room of ${room.playerIds.size} players")
            val matchId = Uuid.random()
            val started = try {
                restart(request, room, matchId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return rejected("The match start failed, and match $matchId may have started: ${failure.message}")
            }
            when (started) {
                is Outcome.Success -> {
                    expectedMatchId = matchId
                    restartedMatchId = matchId
                }

                is Outcome.Error -> return rejected("The match could not be started: ${started.error}")
                null -> return rejected("The match could not be started; see the start feedback")
            }
        }
    }

    /**
     * 以指定座位重開，只在房間仍是 [room] 時開局。結果確定沒有開出時撤銷預先的排除。
     *
     * @param request 受理的請求。
     * @param room 讀到的房間。
     * @param matchId 新場次。
     * @return 開局的結果，見 [MahjongTableRoomService.start]。
     */
    private suspend fun restart(request: RecoveryRequest, room: Room, matchId: Uuid): Outcome<Uuid, RoomError>? {
        // 先排除再開局：開局的事件已是這一場的。取消或開局工作失敗時無法確定有沒有開出，保留排除。
        exclusions.exclude(matchId)
        val result = request.start.start(DebugRoomCommand.seatOrder(room.playerIds, request.playerId, request.seat), matchId, room)
        if (result !is Outcome.Success) exclusions.remove(matchId)
        return result
    }

    /** 以發起的玩家的名義開局並等結果，例如以 `MahjongTableRoomService.start` 開局。 */
    internal fun interface MatchStart {
        /**
         * 開局並等結果。
         *
         * @param seatOrder 開場的座位順序。
         * @param matchId 新場次。
         * @param expectedRoom 只在房間仍是這個狀態時開局。
         * @return 成功時為對局 UUID；被拒絕時為錯誤；檢查沒通過而沒有提交時為 null。
         */
        suspend fun start(seatOrder: List<Uuid>, matchId: Uuid, expectedRoom: Room): Outcome<Uuid, RoomError>?
    }

    /** [accept] 的結果。 */
    internal sealed interface Accepted {
        /**
         * 已受理。
         *
         * @property request 交給 [load] 的請求。
         */
        data class Request(val request: RecoveryRequest) : Accepted

        /**
         * 不受理。
         *
         * @property reason 原因。
         */
        data class Rejected(val reason: String) : Accepted
    }

    /**
     * 受理時固定的恢復載入條件。
     *
     * @property playerId 發起的玩家識別碼。
     * @property scenarioId 情境識別碼。
     * @property seat 重開時呼叫者的座位。
     * @property tableId 牌桌。
     * @property expectedMatchId 要換掉的場次：受理時的對局，或房間的上一場。房間從沒開過局時為 null，這時只能重開。
     * @property loadSerial 受理時牌桌已採用的情境換上次數。
     * @property deadline 期限，以 [clock] 的時間表示。
     * @property start 以發起的玩家的名義開局並等結果。
     */
    internal class RecoveryRequest(
        val playerId: Uuid,
        val scenarioId: String,
        val seat: Int,
        val tableId: Uuid,
        val expectedMatchId: Uuid?,
        val loadSerial: Long,
        val deadline: Duration,
        val start: MatchStart,
    )

    /** 期限與檢查間隔。 */
    private companion object {
        /** 等待、開局與換上共用的期限。 */
        val TIMEOUT: Duration = 2.minutes

        /** 等待已結束的對局回房的檢查間隔。 */
        val POLL_INTERVAL: Duration = 50.milliseconds
    }
}
