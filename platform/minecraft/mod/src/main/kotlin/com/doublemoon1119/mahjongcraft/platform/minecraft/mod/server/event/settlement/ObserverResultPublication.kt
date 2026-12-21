package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFact
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamesPayload
import kotlin.uuid.Uuid

/**
 * 把局結算揭曉與終局事實交給 [ObserverResultDelivery]。
 *
 * 局結算：呈現層排定結算時以 [capture] 記下載入代數，以及產生結算的提交的場次、開局世代與局，結算呈現在主執行緒開始時以
 * [revealWin] 或 [revealDraw] 揭曉。這些與目前的權威狀態不同、或排定時捕捉的桌子來源已換成別的時不揭曉；揭曉成功時記下該場的
 * 名稱描述。
 *
 * 終局：權威狀態登記終局事實時，以 [capture] 在交易內記下當下的桌子來源與名稱描述。交易鎖釋放後，[available] 在擷取時的
 * 桌子工作階段仍是目前的、而且有運行中的伺服器時排一次取用。
 * 取用（[drain]）在主執行緒依序處理每筆事實：
 * - 擷取時的工作階段或事實的載入代數已不是目前的：確認並丟棄。
 * - 擷取本身失敗、原始桌子來源不明：記錄錯誤，確認並丟棄，不改用目前的桌子。
 * - 登記時場地沒有物理桌子：確認並丟棄。
 * - 原始桌子正在移除：先不處理，下次再看；移除回復後照常處理，完成移除後丟棄。
 * - 原始桌子已換成別的或已刪除：確認並丟棄。
 * - 其他情況先記下凍結的名稱描述，再交給 [ObserverResultDelivery.admitMatch]（已收下過時不重複收下），之後確認並排定交付。結果交付
 *   沒有保存這一場時移除剛記下的描述。
 * 一筆處理時發生可以隔離的失敗時保留在收件匣，下次重試。取用不依賴喚醒：每一刻送出結果之前與每次揭曉局結算之前也會取用。
 *
 * @property store 房間與對局的權威狀態，也保存待取用的終局事實。
 * @property delivery 保存並送出結果。
 * @property names 各場的名稱描述。
 * @property tableStateDelivery 捕捉與確認桌子來源。
 * @property moduleRegistry 由規則設定取得規則模組 ID。
 * @property serverHolder 目前伺服器，用來排定取用。
 * @property failurePolicy 判斷取用時的失敗能否隔離。
 */
class ObserverResultPublication(
    private val store: AuthoritativeStateStore,
    private val delivery: ObserverResultDelivery,
    private val names: ResultNameDescriptors,
    private val tableStateDelivery: TableStateDelivery,
    private val moduleRegistry: MahjongModuleRegistry,
    private val serverHolder: ServerHolder,
    private val failurePolicy: ExtensionFailurePolicy,
) : MatchResultFactSink {
    /** 記錄沒有揭曉的結算與取用的失敗。 */
    private val logger = mahjongCraftLogger(ObserverResultPublication::class)

    /** 最近一次取得桌子來源的擷取所在的工作階段，供之後的喚醒比對。擷取可能在其他執行緒進行。 */
    @Volatile
    private var capturedSession: Uuid? = null

    /** 已以 error 記錄過取用失敗的事實序號。同一筆之後的失敗以 debug 記錄。 */
    private val reportedFailures = mutableSetOf<Long>()

    /**
     * 排定結算時記下的身分。
     *
     * @property loadGeneration 權威狀態的載入代數。
     * @property matchId 場次。
     * @property openingGeneration 產生結算的提交的開局世代。
     * @property roundSerial 產生結算的提交的局（`TableState.roundSerial`）。
     */
    data class RevealIdentity(val loadGeneration: Long, val matchId: Uuid, val openingGeneration: Long, val roundSerial: Int)

    /**
     * 終局事實登記當下擷取的資料。
     *
     * @property source 當下的桌子來源，包括正在移除的桌子。場地沒有物理桌子或沒有工作階段時為 `null`。
     * @property aiPlayerIds 對局的 AI，依對局保存的順序。
     * @property names 當下的名稱描述。建立失敗時為 `null`，改用 [aiPlayerIds] 而不含角色描述的名稱。
     */
    class MatchResultCapture(val source: TableStateTicket?, val aiPlayerIds: List<Uuid>, val names: ResultNamesPayload?)

    /**
     * 記下排定結算當下的載入代數，與產生結算的提交的身分一起作為揭曉的身分。
     *
     * @param venueId 場地。
     * @param matchId 結算所屬場次。
     * @param openingGeneration 產生結算的提交的開局世代。
     * @param roundSerial 產生結算的提交的局。
     * @return 身分。場地已不是這一場時為 `null`，之後的揭曉略過。
     */
    fun capture(venueId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int): RevealIdentity? {
        val published = store.published.value
        published.snapshot.games[venueId]?.takeIf { it.matchId == matchId } ?: return null
        return RevealIdentity(published.loadGeneration, matchId, openingGeneration, roundSerial)
    }

    /**
     * 揭曉一次和牌結算。在伺服器主執行緒呼叫。
     *
     * @param identity 排定結算時記下的身分。
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算呈現開始時確認的對局。
     * @param request 和牌結算呈現請求。
     * @param roundContinues 本局是否在這次和牌之後仍然繼續。
     */
    fun revealWin(identity: RevealIdentity?, ticket: TableStateTicket, game: Game, request: WinSettlementPresentationRequest, roundContinues: Boolean) {
        reveal(
            identity = identity,
            ticket = ticket,
            game = game,
            result = RoundResult(
                ruleModuleId = moduleRegistry.getModule(game.tableState.config).id,
                outcomeId = request.outcomeId,
                kind = RoundResultKind.WIN,
                roundContinues = roundContinues,
                ranking = request.ranking,
            ),
        )
    }

    /**
     * 揭曉一次流局結算（包含途中流局）。在伺服器主執行緒呼叫。
     *
     * @param identity 排定結算時記下的身分。
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算呈現開始時確認的對局。
     * @param request 流局結算呈現請求。
     * @return 結果交付接受的局結算。沒有揭曉時為 null。
     */
    fun revealDraw(identity: RevealIdentity?, ticket: TableStateTicket, game: Game, request: ExhaustiveDrawSettlementPresentationRequest) = reveal(
        identity = identity,
        ticket = ticket,
        game = game,
        result = RoundResult(
            ruleModuleId = moduleRegistry.getModule(game.tableState.config).id,
            outcomeId = request.reasonId,
            kind = if (request.afterWins) RoundResultKind.WALL_EXHAUSTED_AFTER_WINS else RoundResultKind.DRAW,
            roundContinues = false,
            ranking = request.scoreRanking,
        ),
    )

    /**
     * 在權威交易內記下桌子來源與名稱描述。只讀取目前的工作階段、位置條目與角色資料，可在任何執行緒呼叫。
     *
     * @param venueId 場地。
     * @param game 剛結束的對局。
     * @return [MatchResultCapture]。
     */
    override fun capture(venueId: Uuid, game: Game): Any {
        val source = tableStateDelivery.identify(venueId)
        val names = try {
            names.describe(game)
        } catch (failure: Exception) {
            logger.warn("Failed to freeze result names; AI names will use defaults: venueId={} matchId={}", venueId, game.matchId, failure)
            null
        }
        source?.let { capturedSession = it.sessionId }
        return MatchResultCapture(source, game.aiPlayerIds.toList(), names)
    }

    /** 在目前伺服器的執行緒排一次取用，規則見 [wake]。沒有運行中的伺服器時不排。 */
    override fun available() {
        val server = serverHolder.current() ?: return
        wake(MinecraftPresentationServerThread(server))
    }

    /**
     * 以最近一次擷取時的工作階段排一次取用，在伺服器下一次處理工作時執行。工作階段已不是那一個時不排，排了的那次取用執行時
     * 工作階段已換掉也不做事。
     *
     * @param thread 排定取用的伺服器執行緒。
     */
    internal fun wake(thread: PresentationServerThread) {
        val sessionId = capturedSession?.takeIf { it == tableStateDelivery.sessionId } ?: return
        thread.post {
            if (tableStateDelivery.sessionId == sessionId) drain()
        }
    }

    /** 取用收件匣中的終局事實，規則見類別說明。只在伺服器主執行緒呼叫。 */
    fun drain() {
        store.pendingMatchResultFacts(DRAIN_LIMIT).forEach { fact ->
            try {
                take(fact)
            } catch (failure: Throwable) {
                if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
                if (reportedFailures.add(fact.sequence)) {
                    logger.error("Failed to take a match result; it will be retried: venueId={} sequence={}", fact.venueId, fact.sequence, failure)
                } else {
                    logger.debug("Failed again to take a match result: venueId={} sequence={}", fact.venueId, fact.sequence, failure)
                }
            }
        }
    }

    /** 清除取用的失敗記錄與擷取時的工作階段。換伺服器工作階段時呼叫。 */
    fun clear() {
        reportedFailures.clear()
        capturedSession = null
    }

    /**
     * 處理一筆終局事實。
     *
     * @param fact 終局事實。
     */
    private fun take(fact: MatchResultFact) {
        if (fact.loadGeneration != store.published.value.loadGeneration) {
            logger.debug("Dropped a match result from another load: venueId={} matchId={}", fact.venueId, fact.result.matchId)
            return acknowledge(fact)
        }
        val capture = fact.attachment as? MatchResultCapture
        if (capture == null) {
            logger.error("Dropped a match result whose table could not be captured: venueId={} matchId={}", fact.venueId, fact.result.matchId)
            return acknowledge(fact)
        }
        val source = capture.source
        if (source == null || source.sessionId != tableStateDelivery.sessionId) {
            logger.debug("Dropped a match result without its table: venueId={} matchId={}", fact.venueId, fact.result.matchId)
            return acknowledge(fact)
        }
        when {
            tableStateDelivery.isCurrent(source) -> Unit
            tableStateDelivery.hasSameSource(source) -> return
            else -> {
                logger.debug("Dropped a match result whose table was replaced: venueId={} matchId={}", fact.venueId, fact.result.matchId)
                return acknowledge(fact)
            }
        }
        val key = ResultMatchKey(fact.loadGeneration, fact.result.matchId)
        names.pin(fact.venueId, key, capture.names ?: ResultNameDescriptors.withoutCharacters(capture.aiPlayerIds))
        val admitted = delivery.admitMatch(fact, source)
        if (!admitted && !delivery.retainsMatch(fact.venueId, fact.result.matchId, fact.arrivalSequence)) names.forget(fact.venueId, key)
        acknowledge(fact)
    }

    /**
     * 確認一筆事實並排定場地的交付。
     *
     * @param fact 終局事實。
     */
    private fun acknowledge(fact: MatchResultFact) {
        store.acknowledgeMatchResult(fact.sequence)
        reportedFailures -= fact.sequence
        delivery.deliver(fact.venueId)
    }

    /**
     * 揭曉一筆局結算，成功時記下名稱描述。排定時的桌子來源已換成別的時不揭曉。揭曉前先取用一批終局事實；較早一場仍有沒確認的事實時，由結果交付維持送出順序。
     *
     * @param identity 排定結算時記下的身分。
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算呈現開始時確認的對局。
     * @param result 局結算內容。
     * @return 結果交付接受的局結算。沒有揭曉時為 null。
     */
    private fun reveal(identity: RevealIdentity?, ticket: TableStateTicket, game: Game, result: RoundResult): RoundResultKey? {
        drain()
        val index = identity?.takeIf { tableStateDelivery.hasSameSource(ticket) }?.let {
            delivery.reveal(game.id, it.loadGeneration, it.matchId, it.openingGeneration, it.roundSerial, ticket, result)
        }
        if (identity == null || index == null) {
            logger.debug("Skipped a round result that no longer belongs to the current round: venueId={} matchId={}", game.id, game.matchId)
            return null
        }
        val match = ResultMatchKey(identity.loadGeneration, identity.matchId)
        names.remember(match, game)
        return RoundResultKey(match, index)
    }

    /** 取用上限。 */
    private companion object {
        /** 每次取用最多處理的事實數。 */
        const val DRAIN_LIMIT = 16
    }
}
