package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverRoundDeliveryState
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import kotlinx.coroutines.CompletableDeferred
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 自動測試的結果標記服務：等一位玩家的連線送出某一局結算（或不等任何一局）之後，在同一條連線送出 [AutotestMarker]。
 *
 * - 請求在每一刻結束時處理，排在正式的結果交付之後，所以讀到的是這一刻已排出的封包。
 * - 每次處理先確認請求的範圍（見 [DebugResultMarkerScope]）與連線都沒變，有變就以例外結束請求，說明哪裡變了。
 * - 有指定的局結算時，交付回報已排出（[ObserverRoundDeliveryState.PASSED]）的同一次處理就送出標記；還沒排出時留到下一刻；
 *   交付不再認得這條連線或這一局時以例外結束。沒有指定時第一次處理就送出。
 * - 存檔停止時（[stop]）以例外結束所有還沒完成的請求。
 * - 狀態以這個物件同步；[process] 在伺服器執行緒呼叫。
 *
 * @property store 讀取權威狀態的載入代數與場地目前的對局。
 * @property environment 讀取交付進度、連線與桌子來源，並送出標記。
 */
internal class DebugResultMarkers(
    private val store: AuthoritativeStateStore,
    private val environment: DebugResultMarkerEnvironment,
) {
    /** 還沒完成的請求，依請求順序。 */
    private val pending = mutableListOf<DebugResultMarkerRequest>()

    /** 下一個標記序號。 */
    private var nextSequence = 0L

    /**
     * 登記每一刻結束時的處理。
     *
     * @param events 這次存檔的伺服器事件。
     */
    fun registerTicking(events: ServerEvents) {
        events.onServerTickEnd(::process)
    }

    /**
     * 玩家目前的連線。
     *
     * @param playerId 玩家。
     * @return 連線。玩家不在線時為 null。
     */
    fun connectionOf(playerId: Uuid): ObserverConnection? = environment.currentConnection(playerId)

    /**
     * 請求一個標記。
     *
     * @param runId 自動測試執行。
     * @param connection 要送出的連線，請求當下玩家的連線。
     * @param scope 請求的範圍。
     * @param expected 要等的局結算。為 null 時不等任何一局。
     * @return 請求，完成時帶著送出的標記。
     */
    @Synchronized
    fun request(runId: String, connection: ObserverConnection, scope: DebugResultMarkerScope, expected: RoundResultKey?): DebugResultMarkerRequest {
        val request = DebugResultMarkerRequest(
            marker = AutotestMarker(runId = runId, sequence = nextSequence++),
            connection = connection,
            scope = scope,
            expected = expected,
        )
        pending += request
        return request
    }

    /**
     * 取消一個請求。已完成時什麼都不做。
     *
     * @param request 請求。
     */
    @Synchronized
    fun cancel(request: DebugResultMarkerRequest) {
        pending -= request
        request.result.cancel()
    }

    /**
     * 處理所有還沒完成的請求。
     *
     * @param server 伺服器。
     */
    @Synchronized
    internal fun process(server: MinecraftServer) {
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val request = iterator.next()
            val done = try {
                processOne(server, request)
            } catch (failure: Exception) {
                request.result.completeExceptionally(failure)
                true
            }
            if (done || request.result.isCompleted) iterator.remove()
        }
    }

    /** 以例外結束所有還沒完成的請求。 */
    @Synchronized
    internal fun stop() {
        pending.forEach { it.result.completeExceptionally(IllegalStateException("The server stopped before the marker was sent")) }
        pending.clear()
    }

    /**
     * 處理一個請求。
     *
     * @param server 伺服器。
     * @param request 請求。
     * @return 請求已結束時為 true。
     */
    private fun processOne(server: MinecraftServer, request: DebugResultMarkerRequest): Boolean {
        val mismatch = scopeMismatch(server, request.connection, request.scope)
        if (mismatch != null) {
            request.result.completeExceptionally(IllegalStateException(mismatch))
            return true
        }
        val expected = request.expected
        if (expected != null) {
            when (val state = environment.deliveryState(request.connection, request.scope.venueId, expected)) {
                ObserverRoundDeliveryState.PENDING -> {
                    val failure = environment.deliveryFailure(request.connection, request.scope.venueId) ?: return false
                    request.result.completeExceptionally(IllegalStateException("The result delivery for $expected keeps failing", failure))
                    return true
                }
                ObserverRoundDeliveryState.PASSED -> Unit
                ObserverRoundDeliveryState.NOT_REGISTERED, ObserverRoundDeliveryState.GONE -> {
                    request.result.completeExceptionally(IllegalStateException("The result delivery reports $state for $expected"))
                    return true
                }
            }
        }
        environment.send(request.connection, server, request.marker)
        request.result.complete(request.marker)
        return true
    }

    /**
     * 範圍或連線哪裡變了。在伺服器執行緒呼叫。標記送出前用它確認，案例在收到標記之後的最後一次讀取也用它確認同樣的條件。
     *
     * @param server 伺服器。
     * @param connection 玩家的連線。
     * @param scope 範圍。
     * @return 變了的地方。都沒變時為 null。
     */
    fun scopeMismatch(server: MinecraftServer, connection: ObserverConnection, scope: DebugResultMarkerScope): String? {
        val published = store.published.value
        val game = published.snapshot.games[scope.venueId]
        return when {
            published.loadGeneration != scope.loadGeneration -> "The load generation changed to ${published.loadGeneration}"
            game == null -> "The venue has no game"
            game.matchId != scope.matchId -> "The venue holds another match ${game.matchId}"
            game.openingGeneration != scope.openingGeneration -> "The opening generation changed to ${game.openingGeneration}"
            game.tableState.roundSerial !in scope.allowedRoundSerials -> "The round serial is ${game.tableState.roundSerial}"
            !environment.isCurrent(scope.source) -> "The table source is no longer current"
            environment.currentConnection(connection.observerId) !== connection -> "The player's connection was replaced"
            !environment.hasCurrentPlayer(connection, server) -> "The connection has no current player"
            else -> null
        }
    }
}

/**
 * [DebugResultMarkers] 請求的範圍：標記只在這些都沒變時送出。
 *
 * @property venueId 場地。
 * @property loadGeneration 權威狀態的載入代數。
 * @property matchId 場地目前必須仍是的這一場。
 * @property openingGeneration 場地目前必須仍是的開局世代。
 * @property allowedRoundSerials 場地目前的局可以是哪些。
 * @property source 案例開始時擷取的桌子來源，必須仍是目前的來源。
 */
internal data class DebugResultMarkerScope(
    val venueId: Uuid,
    val loadGeneration: Long,
    val matchId: Uuid,
    val openingGeneration: Long,
    val allowedRoundSerials: Set<Int>,
    val source: TableStateTicket,
)

/**
 * 一個標記請求。
 *
 * @property marker 要送出的標記。
 * @property connection 要送出的連線。
 * @property scope 請求的範圍。
 * @property expected 要等的局結算。
 * @property result 送出時完成；範圍或連線變了、交付不再認得、送出失敗、取消或停服時以例外結束。
 */
internal class DebugResultMarkerRequest(
    val marker: AutotestMarker,
    val connection: ObserverConnection,
    val scope: DebugResultMarkerScope,
    val expected: RoundResultKey?,
) {
    val result = CompletableDeferred<AutotestMarker>()
}
