package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.uuid.Uuid

/**
 * 對局呈現工作的場次歸屬與開局註冊順序。
 *
 * - 每份工作屬於「場地 + 場次」。要阻擋整桌的工作在排入時同步取得忙碌標記。工作在伺服器主執行緒開始時確認場地仍是這一場，
 *   不符就略過並釋放標記。
 * - 牌牆、擲骰、發牌、桌況步驟與清牌另外屬於一個開局：帶開局世代的方法同時確認場地目前的對局仍是這個開局。
 * - 已在主執行緒通過確認的一段工作照常完成。工作掛起後恢復時，由呼叫端以 [ownedGame] 再確認一次。
 * - 開局的各段以 [registerOpening] 依發布順序在主執行緒註冊。註冊段不掛起，後發布的段不會越過先發布的段，
 *   即使後發布的呼叫本身就在主執行緒上。
 * - 初次發牌的工作以 [recordInitialDeal] 記錄所屬場次與開局世代，之後的桌況步驟以 [initialDealFor] 只取同一個開局的發牌。
 *
 * @property matchLookup 查詢場地目前的對局。
 * @property busyTracker 排入時取得的忙碌標記。
 * @property scope 承接主執行緒工作。
 * @property dispatchers 切回伺服器主執行緒用的 dispatcher。
 * @property holds 工作確認歸屬前的等待點，供開發工具固定工作之間的先後。沒有登記時不等待。
 */
class TablePresentationOwnership(
    private val matchLookup: PresentationMatchLookup,
    private val busyTracker: TablePresentationBusyTracker,
    private val scope: SessionBackgroundScope,
    private val dispatchers: CoroutineDispatchers,
    private val holds: TablePresentationHolds,
) {
    /** 記錄因場次不符而略過的工作與註冊失敗。 */
    private val logger = mahjongCraftLogger(TablePresentationOwnership::class)

    /** 各場地已發布、尚未在主執行緒執行的開局註冊，依發布順序排列。 */
    private val openingRegistrations = ConcurrentHashMap<Uuid, ConcurrentLinkedQueue<() -> Unit>>()

    /** 各場地尚在排定的初次發牌與它所屬的場次。 */
    private val initialDeals = ConcurrentHashMap<Uuid, InitialDeal>()

    /**
     * 場地目前是否就是 [matchId] 這一場。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @return 場地目前的對局屬於 [matchId] 時為 true。
     */
    fun hosts(venueId: Uuid, matchId: Uuid): Boolean = ownedGame(venueId, matchId) != null

    /**
     * 場地目前是否就是 [matchId] 這一場的 [openingGeneration] 這個開局。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @return 場地目前的對局屬於這個開局時為 true。
     */
    fun hosts(venueId: Uuid, matchId: Uuid, openingGeneration: Long): Boolean = ownedGame(venueId, matchId, openingGeneration) != null

    /**
     * 場地目前屬於 [matchId] 的對局。同一段工作只用這一份對局取桌況，不再按場地讀第二次。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @return 場地目前的對局。場地已沒有對局或換成別場時為 null。
     */
    fun ownedGame(venueId: Uuid, matchId: Uuid): Game? = matchLookup.currentGame(venueId)?.takeIf { it.matchId == matchId }

    /**
     * 場地目前屬於 [matchId] 這一場、[openingGeneration] 這個開局的對局。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @return 場地目前的對局。場地已沒有對局、換成別場或換成另一個開局時為 null。
     */
    fun ownedGame(venueId: Uuid, matchId: Uuid, openingGeneration: Long): Game? = ownedGame(venueId, matchId)?.takeIf { it.openingGeneration == openingGeneration }

    /**
     * 場地目前的對局，供不屬於特定一場的環境刷新在執行時決定要畫哪一場。
     *
     * @param venueId 場地。
     * @return 場地目前的對局。沒有對局時為 null。
     */
    fun currentGame(venueId: Uuid): Game? = matchLookup.currentGame(venueId)

    /**
     * 將屬於 [matchId] 的工作排到主執行緒。開始時場地已不是這一場就略過。
     *
     * - [blocksTable] 為 true 時，呼叫當下同步取得忙碌標記，工作完成、取消、略過或啟動失敗時釋放。
     * - [block] 收到開始時確認過的對局。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在排入至完成期間讓整桌忙碌。
     * @param block 要在主執行緒執行的工作。
     * @return 已建立的協程工作。
     * @throws Throwable 建立工作失敗時，釋放標記後重新拋出原始例外。
     */
    fun launch(
        venueId: Uuid,
        matchId: Uuid,
        operation: String,
        blocksTable: Boolean,
        block: suspend (Game) -> Unit,
    ): Job = launchOwned(venueId, matchId, operation, blocksTable, owned = { ownedGame(venueId, matchId) }, block = block)

    /**
     * 將屬於 [matchId] 這一場、[openingGeneration] 這個開局的工作排到主執行緒。開始時場地已不是這個開局就略過。
     * 其餘同 [launch]。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在排入至完成期間讓整桌忙碌。
     * @param block 要在主執行緒執行的工作。
     * @return 已建立的協程工作。
     * @throws Throwable 建立工作失敗時，釋放標記後重新拋出原始例外。
     */
    fun launch(
        venueId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        blocksTable: Boolean,
        block: suspend (Game) -> Unit,
    ): Job = launchOwned(venueId, matchId, operation, blocksTable, owned = { ownedGame(venueId, matchId, openingGeneration) }, block = block)

    /**
     * 將不屬於任何一場的工作（例如回房清桌）排到主執行緒。開始時場地已有對局（例如已開新場）就略過。
     *
     * @param venueId 場地。
     * @param operation 診斷記錄使用的名稱。
     * @param block 要在主執行緒執行的工作。
     * @return 已建立的協程工作。
     */
    fun launchWithoutGame(venueId: Uuid, operation: String, block: () -> Unit): Job = scope.launch(dispatchers.main) {
        if (currentGame(venueId) != null) {
            logger.debug("Skipped a presentation for a venue that has a match again: venueId={} operation={}", venueId, operation)
            return@launch
        }
        block()
    }

    /**
     * [launch] 的共用實作。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次，也是忙碌標記所屬的場次。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在排入至完成期間讓整桌忙碌。
     * @param owned 在主執行緒開始時取得確認過的對局。不屬於這份工作時回傳 null。
     * @param block 要在主執行緒執行的工作。
     * @return 已建立的協程工作。
     */
    private fun launchOwned(
        venueId: Uuid,
        matchId: Uuid,
        operation: String,
        blocksTable: Boolean,
        owned: () -> Game?,
        block: suspend (Game) -> Unit,
    ): Job {
        val lease = if (blocksTable) busyTracker.beginPending(venueId, matchId, operation) else null
        return try {
            scope.launch(dispatchers.main) {
                holds.await(venueId, matchId, operation)
                val game = owned()
                if (game == null) {
                    logger.debug("Skipped a presentation of another match or opening: venueId={} matchId={} operation={}", venueId, matchId, operation)
                    return@launch
                }
                block(game)
            }.also { job -> lease?.let { job.invokeOnCompletion { lease.complete() } } }
        } catch (cause: Throwable) {
            lease?.complete()
            throw cause
        }
    }

    /**
     * 排入一段開局註冊。註冊依發布順序在主執行緒執行，開始時場地已不是這一場就略過。
     *
     * - 呼叫當下同步取得忙碌標記，持有到這段註冊執行完。註冊段自己排入的工作另外取得標記，因此從發布到工作完成之間整桌都忙碌。
     * - [segment] 不可掛起。
     * - 註冊段丟出一般例外時記錄後繼續執行之後的註冊。註冊段本身的失敗不標記同批開局失敗，同批失敗由註冊段排入的開局工作標記。
     * - 註冊段丟出 [CancellationException] 時停止這次排空，尚未執行的註冊留在佇列，由下一次排空接續。
     *
     * @param venueId 場地。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局所屬的開局世代。開始時場地目前的對局不是這個開局也略過。
     * @param stage 開局階段名稱，用於診斷與忙碌標記。
     * @param segment 收到確認過的對局，在主執行緒執行的註冊。
     */
    fun registerOpening(venueId: Uuid, matchId: Uuid, openingGeneration: Long, stage: String, segment: (Game) -> Unit) {
        val lease = busyTracker.beginPending(venueId, matchId, "$stage registration")
        openingRegistrations.computeIfAbsent(venueId) { ConcurrentLinkedQueue() }.add {
            try {
                val game = ownedGame(venueId, matchId, openingGeneration)
                if (game == null) {
                    logger.debug("Skipped an opening registration of another match or opening: venueId={} matchId={} stage={}", venueId, matchId, stage)
                } else {
                    segment(game)
                }
            } finally {
                lease.complete()
            }
        }
        scope.launch(dispatchers.main) { drainOpeningRegistrations(venueId) }
    }

    /**
     * 在主執行緒依序執行場地已排入的開局註冊。同場地之後的工作開始前先呼叫，確保排在已發布的開局之後。
     * 例外的處理見 [registerOpening]。
     *
     * @param venueId 場地。
     */
    fun drainOpeningRegistrations(venueId: Uuid) {
        val queue = openingRegistrations[venueId] ?: return
        while (true) {
            val registration = queue.poll() ?: return
            try {
                registration()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cause: Exception) {
                logger.warn("An opening registration failed: venueId={}", venueId, cause)
            }
        }
    }

    /**
     * 記錄場地這次排定的初次發牌。工作完成時只移除自己。
     *
     * @param venueId 場地。
     * @param matchId 發牌所屬場次。
     * @param openingGeneration 發牌所屬的開局世代。
     * @param job 排定發牌的工作。
     */
    fun recordInitialDeal(venueId: Uuid, matchId: Uuid, openingGeneration: Long, job: Job) {
        val deal = InitialDeal(matchId, openingGeneration, job)
        initialDeals[venueId] = deal
        job.invokeOnCompletion { initialDeals.remove(venueId, deal) }
    }

    /**
     * 場地屬於 [matchId] 這一場、[openingGeneration] 這個開局且尚在排定的初次發牌。
     *
     * @param venueId 場地。
     * @param matchId 查詢者所屬場次。
     * @param openingGeneration 查詢者所屬的開局世代。
     * @return 同一個開局的發牌工作。沒有、屬於別場或另一個開局時為 null。
     */
    fun initialDealFor(venueId: Uuid, matchId: Uuid, openingGeneration: Long): Job? = initialDeals[venueId]?.takeIf { it.matchId == matchId && it.openingGeneration == openingGeneration }?.job

    /**
     * 丟棄場地上不屬於 [matchId] 的初次發牌紀錄。工作本身繼續，恢復時自行確認歸屬。
     *
     * @param venueId 場地。
     * @param matchId 場地新的場次。
     */
    fun forgetOtherMatches(venueId: Uuid, matchId: Uuid) {
        initialDeals.computeIfPresent(venueId) { _, deal -> deal.takeIf { it.matchId == matchId } }
    }

    /** 伺服器 session 結束時清除尚未執行的註冊與發牌紀錄。 */
    fun clearAll() {
        openingRegistrations.clear()
        initialDeals.clear()
    }

    /**
     * 一次排定中的初次發牌。
     *
     * @property matchId 發牌所屬場次。
     * @property openingGeneration 發牌所屬的開局世代。
     * @property job 排定發牌的工作。
     */
    private data class InitialDeal(val matchId: Uuid, val openingGeneration: Long, val job: Job)
}
