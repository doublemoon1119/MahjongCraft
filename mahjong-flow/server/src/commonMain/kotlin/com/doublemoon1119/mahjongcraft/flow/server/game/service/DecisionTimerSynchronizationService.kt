package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DecisionTimerUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DecisionTimerUpdatePublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

/**
 * 將 server timer manager 的權威狀態同步給目前具有決策權的真人玩家。
 *
 * 服務會記住上次已同步的玩家，讓失去決策權、階段結束或完整逾時時能送出停止更新。AI 不需要呈現
 * 計時，因此不會交給 [publisher]。
 *
 * @property timerManager 提供目前 runtime 中的權威計時。
 * @property gameRepository 判斷決策者是否為真人玩家。
 * @property publisher 將平台無關的更新送至實際連線。
 */
class DecisionTimerSynchronizationService(
    private val timerManager: GameDecisionTimerManager,
    private val gameRepository: GameRepository,
    private val publisher: DecisionTimerUpdatePublisher,
) {
    /** 保護上次同步玩家索引，避免立即同步與週期同步交錯。 */
    private val mutex = Mutex()

    /** 以遊戲索引上次收到有效計時更新的真人玩家。 */
    private val synchronizedPlayerIdsByGame = mutableMapOf<Uuid, Set<Uuid>>()

    /**
     * 使用已取得的 [statuses] 同步指定遊戲，避免命令完成後再次讀取不同時間點。
     *
     * 只在場地目前仍是 [matchId] 這一場時同步：場地已換成另一場（或 [matchId] 為 null 而場地已有對局）時不送出任何更新，
     * 由那一場自己的校正同步。送出期間才換場時，見 [correctIfReplaced]。
     *
     * @param gameId 欲同步的遊戲。
     * @param statuses 目前所有決策者的權威計時。
     * @param matchId 這些計時屬於的場次。計算時場地沒有對局為 null。
     */
    suspend fun synchronize(gameId: Uuid, statuses: Map<Uuid, ActivePlayerDecisionStatus>, matchId: Uuid?) = mutex.withLock {
        val game = gameRepository.getGame(gameId)
        if (game?.matchId != matchId) return@withLock
        synchronizeLocked(gameId, statuses, game)
        correctIfReplaced(gameId, matchId)
    }

    /**
     * 送出之後場地已不是 [sentMatchId] 這一場時，在同一把鎖內以目前的場地狀態更正一次。
     *
     * - 換場提交不受同步鎖約束，比對通過之後才換場時，剛才送出的是舊場的值。更正排在它之後送出，玩家最後看到的是目前那一場。
     * - 計時樣本屬於目前那一場時送出它的計時，否則（樣本仍屬舊場、或場地已沒有對局）只停止上次送出的玩家。
     * - 只更正一次，不遞迴。更正期間又換場時，可能送出中間那一場的值，由之後的同步收斂。
     *
     * @param gameId 剛同步的場地。
     * @param sentMatchId 剛才送出所依據的場次。場地當時沒有對局為 null。
     */
    private suspend fun correctIfReplaced(gameId: Uuid, sentMatchId: Uuid?) {
        val current = gameRepository.getGame(gameId)
        if (current?.matchId == sentMatchId) return
        val sample = timerManager.getMatchStatuses(gameId)
        val statuses = if (current != null && sample.matchId == current.matchId) sample.statuses else emptyMap()
        synchronizeLocked(gameId, statuses, current)
    }

    /**
     * 在鎖內以 [game] 判斷真人玩家並送出更新。
     *
     * @param gameId 欲同步的遊戲。
     * @param statuses 要送出的權威計時。
     * @param game 場地目前的對局。沒有時為 null。
     */
    private suspend fun synchronizeLocked(gameId: Uuid, statuses: Map<Uuid, ActivePlayerDecisionStatus>, game: Game?) {
        val humanPlayerIds = game?.tableState?.players.orEmpty().filterNot { game?.isAi(it.id) == true }.mapTo(mutableSetOf()) { it.id }
        val activeHumanStatuses = statuses.filterKeys { it in humanPlayerIds }
        val previousPlayerIds = synchronizedPlayerIdsByGame[gameId].orEmpty()

        activeHumanStatuses.forEach { (playerId, status) ->
            publisher.publish(
                targetPlayerId = playerId,
                update = DecisionTimerUpdate.Active(
                    gameId = gameId,
                    matchId = checkNotNull(game).matchId,
                    phase = status.phase,
                    baseRemaining = status.time.baseRemaining,
                    reserveRemaining = status.time.reserveRemaining,
                ),
            )
        }
        (previousPlayerIds - activeHumanStatuses.keys).forEach { playerId ->
            publisher.publish(playerId, DecisionTimerUpdate.Stopped(gameId))
        }

        if (activeHumanStatuses.isEmpty()) {
            synchronizedPlayerIdsByGame.remove(gameId)
        } else {
            synchronizedPlayerIdsByGame[gameId] = activeHumanStatuses.keys
        }
    }

    /**
     * 週期同步目前所有有效計時，並停止已不存在的舊遊戲計時。
     *
     * - 每個場地在同步鎖內讀取對局與計時，不用鎖外先取的資料覆蓋其他同步已送出的結果。
     * - 場地沒有對局時停止它的計時顯示。
     * - 計時器屬於已被取代的場次時，這個場地這一次不送出任何更新，由目前那一場自己的校正同步。
     * - 送出期間才換場時，見 [correctIfReplaced]。
     */
    suspend fun synchronizeAll() {
        val timedGameIds = timerManager.getAllStatuses().keys
        val previouslySynchronizedGameIds = mutex.withLock { synchronizedPlayerIdsByGame.keys.toSet() }
        (timedGameIds + previouslySynchronizedGameIds).forEach { gameId ->
            mutex.withLock {
                val game = gameRepository.getGame(gameId)
                val sample = timerManager.getMatchStatuses(gameId)
                val statuses = when {
                    game == null || sample.matchId == null -> emptyMap()
                    sample.matchId == game.matchId -> sample.statuses
                    else -> return@withLock
                }
                synchronizeLocked(gameId, statuses, game)
                correctIfReplaced(gameId, game?.matchId)
            }
        }
    }

    /** 清除 server session 結束後不再有效的同步索引。 */
    suspend fun clear() = mutex.withLock {
        synchronizedPlayerIdsByGame.clear()
    }
}
