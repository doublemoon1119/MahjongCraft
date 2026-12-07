package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.server.game.service.MatchResultAnnouncer
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 把局結算揭曉與終局公告交給 [ObserverResultDelivery]，並當場送出。
 *
 * - 局結算：呈現層排定結算時以 [capture] 記下載入代數，以及產生結算的提交的場次、開局世代與局，結算呈現在主執行緒開始時以
 *   [revealWin] 或 [revealDraw] 揭曉。這些與目前的權威狀態不同、或排定時捕捉的桌子來源已換成別的時不揭曉。
 * - 終局：終局提交之後在主執行緒公告，之後才排定終局演出。場地沒有物理桌子時不公告。
 * - 揭曉或公告成功時記下該場的名稱描述，再送出。
 *
 * @property store 房間與對局的權威狀態。
 * @property delivery 保存並送出結果。
 * @property names 各場的名稱描述。
 * @property tableStateDelivery 捕捉公告當下的桌子來源。
 * @property moduleRegistry 由規則設定取得規則模組 ID。
 * @property dispatchers 切回伺服器主執行緒用的 dispatcher。
 */
class ObserverResultPublication(
    private val store: AuthoritativeStateStore,
    private val delivery: ObserverResultDelivery,
    private val names: ResultNameDescriptors,
    private val tableStateDelivery: TableStateDelivery,
    private val moduleRegistry: MahjongModuleRegistry,
    private val dispatchers: CoroutineDispatchers,
) : MatchResultAnnouncer {
    /** 記錄沒有揭曉的結算。 */
    private val logger = mahjongCraftLogger(ObserverResultPublication::class)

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
     * 揭曉一次和牌結算並送出。在伺服器主執行緒呼叫。
     *
     * @param identity 排定結算時記下的身分。
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算呈現開始時確認的對局。
     * @param request 和牌結算呈現請求。
     * @param roundContinues 本局是否在這次和牌之後仍然繼續。
     */
    fun revealWin(identity: RevealIdentity?, ticket: TableStateTicket, game: Game, request: WinSettlementPresentationRequest, roundContinues: Boolean) = reveal(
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

    /**
     * 揭曉一次流局結算（包含途中流局）並送出。在伺服器主執行緒呼叫。
     *
     * @param identity 排定結算時記下的身分。
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算呈現開始時確認的對局。
     * @param request 流局結算呈現請求。
     */
    fun revealDraw(identity: RevealIdentity?, ticket: TableStateTicket, game: Game, request: ExhaustiveDrawSettlementPresentationRequest) = reveal(
        identity = identity,
        ticket = ticket,
        game = game,
        result = RoundResult(
            ruleModuleId = moduleRegistry.getModule(game.tableState.config).id,
            outcomeId = request.reasonId,
            kind = RoundResultKind.DRAW,
            roundContinues = false,
            ranking = request.scoreRanking,
        ),
    )

    override suspend fun announce(venueId: Uuid, matchId: Uuid) = withContext(dispatchers.main) {
        val ticket = tableStateDelivery.capture(venueId) ?: return@withContext
        delivery.publishMatch(venueId, matchId, ticket) ?: return@withContext
        val published = store.published.value
        published.snapshot.games[venueId]?.takeIf { it.matchId == matchId }?.let { game ->
            names.remember(ResultMatchKey(published.loadGeneration, matchId), game, published.snapshot.venueIds())
        }
        delivery.deliver(venueId)
    }

    /**
     * 揭曉一筆局結算，成功時記下名稱描述並送出。排定時的桌子來源已換成別的時不揭曉。
     *
     * @param identity 排定結算時記下的身分。
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算呈現開始時確認的對局。
     * @param result 局結算內容。
     */
    private fun reveal(identity: RevealIdentity?, ticket: TableStateTicket, game: Game, result: RoundResult) {
        val sequence = identity?.takeIf { tableStateDelivery.hasSameSource(ticket) }?.let {
            delivery.reveal(game.id, it.loadGeneration, it.matchId, it.openingGeneration, it.roundSerial, ticket, result)
        }
        if (identity == null || sequence == null) {
            logger.debug("Skipped a round result that no longer belongs to the current round: venueId={} matchId={}", game.id, game.matchId)
            return
        }
        names.remember(ResultMatchKey(identity.loadGeneration, identity.matchId), game, store.published.value.snapshot.venueIds())
        delivery.deliver(game.id)
    }
}

/**
 * 權威狀態中存在的場地。
 *
 * @return 對局與房間的場地。
 */
private fun AuthoritativeStateSnapshot.venueIds(): Set<Uuid> = games.keys + rooms.keys
