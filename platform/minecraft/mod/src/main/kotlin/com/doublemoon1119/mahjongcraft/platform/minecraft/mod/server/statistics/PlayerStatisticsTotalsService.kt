package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsUpdatedEvent
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsQueries
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsTotalsCallback
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsTotalsSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.StatisticsAchievementGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 把累計的對局數據提供給進度與擴充：更新時檢查進度並通知擴充，玩家加入時檢查進度，並回答擴充的查詢。
 *
 * 讀取在背景依序進行，結果在伺服器主執行緒交付。單一玩家的失敗只記錄，不影響之後的更新。
 *
 * @property statistics 對局數據。
 * @property scope 執行讀取的作用域，世界關閉時取消。
 * @property dispatchers 提供伺服器主執行緒。
 * @property achievements 檢查依對局數據判定的進度。
 * @property publish 通知擴充。在伺服器主執行緒呼叫。
 * @property failurePolicy 判斷擴充的回呼丟出的失敗能否隔離。
 */
class PlayerStatisticsTotalsService(
    private val statistics: MatchStatisticsService,
    private val scope: CoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val achievements: StatisticsAchievementGateway,
    private val publish: (PlayerStatisticsUpdatedEvent) -> Unit,
    private val failurePolicy: ExtensionFailurePolicy,
) {
    /** 記錄無法讀取或交付的診斷。 */
    private val logger = mahjongCraftLogger(PlayerStatisticsTotalsService::class)

    /** 回答擴充查詢的來源，也是解除時的登記身分。 */
    private val source = PlayerStatisticsTotalsSource(::answer)

    /** 保護 [retired] 與來源的安裝。 */
    private val lifecycleLock = Any()

    /** 所屬存檔是否已經撤除。撤除後不再開始。只在持有 [lifecycleLock] 時讀寫。 */
    private var retired = false

    /**
     * 登記玩家加入時的檢查：玩家離線期間補算的對局、資料包新增的進度，都在這時補上。
     *
     * @param events 這個存檔的伺服器事件登記。
     */
    fun registerEvents(events: ServerEvents) {
        events.onPlayerJoin { player -> checkAchievements(player.uuid.toKotlinUuid()) }
    }

    /** 開始接收更新並回答查詢。必須在對局與補算可以寫入之前呼叫。 */
    fun startSession(): Unit = synchronized(lifecycleLock) {
        if (retired) return@synchronized
        val updates = Channel<StatisticsUpdate>(Channel.UNLIMITED)
        statistics.setUpdateListener { updates.trySend(it) }
        scope.launch { for (update in updates) deliver(update) }
        PlayerStatisticsQueries.install(source)
    }

    /** 所屬存檔停止或撤除時呼叫：不再接收更新與查詢，之後也不再開始。可從任何執行緒呼叫，可重複呼叫。 */
    fun retire(): Unit = synchronized(lifecycleLock) {
        retired = true
        statistics.setUpdateListener(null)
        PlayerStatisticsQueries.clear(source)
    }

    /**
     * 在背景檢查一位玩家依對局數據判定的進度。
     *
     * @param playerId 玩家 UUID。
     */
    fun checkAchievements(playerId: Uuid) {
        scope.launch {
            isolated(playerId) {
                val totals = statistics.readTotals(playerId).orEmpty()
                if (totals.isNotEmpty()) withContext(dispatchers.main) { achievements.check(playerId, totals) }
            }
        }
    }

    /**
     * 為有新對局的每位玩家檢查進度並通知擴充。
     *
     * @param update 對局數據的更新。
     */
    private suspend fun deliver(update: StatisticsUpdate) {
        update.playerIds.forEach { playerId ->
            isolated(playerId) {
                val totals = statistics.readTotals(playerId).orEmpty()
                val updated = totals.firstOrNull { it.ruleModuleId == update.ruleModuleId } ?: return@isolated
                withContext(dispatchers.main) {
                    // 擴充的通知不受進度檢查失敗影響。
                    isolated(playerId) { achievements.check(playerId, totals) }
                    publish(PlayerStatisticsUpdatedEvent.create(updated, update.matchId))
                }
            }
        }
    }

    /**
     * 回答擴充的一次查詢。
     *
     * @param playerId 玩家 UUID。
     * @param callback 在伺服器主執行緒接收結果。
     */
    private fun answer(playerId: Uuid, callback: PlayerStatisticsTotalsCallback) {
        scope.launch {
            var totals: List<PlayerStatisticsTotals>? = null
            isolated(playerId) { totals = statistics.readTotals(playerId) }
            withContext(dispatchers.main) {
                try {
                    callback.onTotals(totals)
                } catch (cause: Throwable) {
                    // 回呼是同步呼叫，它丟出的取消例外不代表這個工作被取消。
                    if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
                    logger.warn("Match data callback {} failed for player {}", callback.javaClass.name, playerId, cause)
                }
            }
        }
    }

    /**
     * 執行一位玩家的工作，失敗時記錄並繼續。
     *
     * @param playerId 玩家 UUID。
     * @param block 讀取或交付的工作。
     */
    private inline fun isolated(playerId: Uuid, block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logger.warn("Match data of player {} could not be read or delivered", playerId, failure)
        }
    }
}
