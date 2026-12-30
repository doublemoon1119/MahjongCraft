package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsUpdatedEvent
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsQueries
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsTotalsCallback
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsPlayerCallback
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsPlayersCallback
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
 * @property defaultVisibility 還沒選擇過公開範圍的玩家目前使用的公開範圍。
 */
class PlayerStatisticsTotalsService(
    private val statistics: MatchStatisticsService,
    private val scope: CoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val achievements: StatisticsAchievementGateway,
    private val publish: (PlayerStatisticsUpdatedEvent) -> Unit,
    private val failurePolicy: ExtensionFailurePolicy,
    private val defaultVisibility: () -> PlayerStatisticsVisibility,
) {
    /** 記錄無法讀取或交付的診斷。 */
    private val logger = mahjongCraftLogger(PlayerStatisticsTotalsService::class)

    /** 回答擴充查詢的來源，也是解除時的登記身分。 */
    private val source = createSource()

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
     * 建立回答擴充查詢的來源。
     *
     * @return 讀取 [statistics] 的來源。
     */
    private fun createSource(): PlayerStatisticsSource = object : PlayerStatisticsSource {
        override fun readTotals(playerId: Uuid, callback: PlayerStatisticsTotalsCallback) = answer(callback, read = { statistics.readTotals(playerId) }, deliver = callback::onTotals)

        override fun readPlayer(playerId: Uuid, callback: StatisticsPlayerCallback) = answer(
            callback = callback,
            read = { statistics.store?.readPlayers(setOf(playerId))?.getValue(playerId)?.let { player(playerId, it.visibility, defaultVisibility()) } },
            deliver = callback::onPlayer,
        )

        override fun readPlayers(callback: StatisticsPlayersCallback) = answer(
            callback = callback,
            read = {
                // 同一次查詢的全部玩家使用同一個預設值，不受途中重新載入設定影響。
                val default = defaultVisibility()
                statistics.store?.readPlayersWithMatches()?.map { (playerId, visibility) -> player(playerId, visibility, default) }
            },
            deliver = callback::onPlayers,
        )
    }

    /**
     * 建立交給擴充的玩家資料。
     *
     * @param playerId 玩家 UUID。
     * @param visibility 玩家選擇的公開範圍。還沒選擇過時為 null。
     * @param default 還沒選擇過時使用的公開範圍。
     * @return 玩家資料。
     */
    private fun player(playerId: Uuid, visibility: PlayerStatisticsVisibility?, default: PlayerStatisticsVisibility): StatisticsPlayer = StatisticsPlayer.create(playerId = playerId, isPublic = (visibility ?: default) == PlayerStatisticsVisibility.PUBLIC)

    /**
     * 回答擴充的一次查詢，讀取失敗時以 null 回答。
     *
     * @param T 查詢結果。
     * @param callback 擴充的回呼，用於診斷。
     * @param read 在背景讀取結果。
     * @param deliver 在伺服器主執行緒把結果交給 [callback]。
     */
    private fun <T : Any> answer(callback: Any, read: suspend () -> T?, deliver: (T?) -> Unit) {
        scope.launch {
            val result = try {
                read()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                logger.warn("Match data requested by {} could not be read", callback.javaClass.name, failure)
                null
            }
            withContext(dispatchers.main) {
                try {
                    deliver(result)
                } catch (cause: Throwable) {
                    // 回呼是同步呼叫，它丟出的取消例外不代表這個工作被取消。
                    if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
                    logger.warn("Match data callback {} failed", callback.javaClass.name, cause)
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
