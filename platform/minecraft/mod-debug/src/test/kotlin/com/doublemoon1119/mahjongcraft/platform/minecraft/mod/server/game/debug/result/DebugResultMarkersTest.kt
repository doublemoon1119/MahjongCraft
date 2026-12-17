package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDeliveryState
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.completionCause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import sun.misc.Unsafe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugResultMarkers] 只在範圍與連線都沒變、指定的局結算已排出時送出標記，其他情況以說明原因的例外結束請求。 */
class DebugResultMarkersTest {
    /** 場地。 */
    private val venueId = Uuid.random()

    /** 場地的對局。 */
    private val game = Game(
        tableState = FakeRiichiTableStateFactory.create(id = venueId, config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(),
        matchId = Uuid.random(),
        openingGeneration = 2,
    )

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore().apply { runBlocking { load(AuthoritativeStateSnapshot(games = mapOf(venueId to game))) } }

    /** 本機玩家的連線。 */
    private val connection = TestConnection(Uuid.random())

    /** 案例開始時擷取的桌子來源。 */
    private val source = allocate(TableStateTicket::class.java)

    /** 測試決定的環境。 */
    private val environment = FakeEnvironment()

    /** 受測物件。 */
    private val markers = DebugResultMarkers(store, environment)

    /** 要等的局結算。 */
    private val key = RoundResultKey(ResultMatchKey(store.published.value.loadGeneration, game.matchId), sequence = 0)

    /**
     * 這個場地目前這一局的範圍。
     *
     * @param roundSerials 允許的局。
     * @return 範圍。
     */
    private fun scope(roundSerials: Set<Int> = setOf(game.tableState.roundSerial)) = DebugResultMarkerScope(
        venueId = venueId,
        loadGeneration = store.published.value.loadGeneration,
        matchId = game.matchId,
        openingGeneration = game.openingGeneration,
        allowedRoundSerials = roundSerials,
        source = source,
    )

    /**
     * 請求失敗的原因。
     *
     * @param request 已結束的請求。
     * @return 例外的訊息。
     */
    private fun failureOf(request: DebugResultMarkerRequest): String = assertIs<IllegalStateException>(completionCause(request)).message.orEmpty()

    /**
     * 已結束的請求結束的原因，即以例外結束時的那個例外本身。
     *
     * @param request 已結束的請求。
     * @return 原因。正常送出時為 null。
     */
    private fun completionCause(request: DebugResultMarkerRequest): Throwable? = request.result.completionCause()

    /**
     * 已送出的請求的標記。
     *
     * @param request 已送出的請求。
     * @return 標記。
     */
    private fun sentMarker(request: DebugResultMarkerRequest): AutotestMarker {
        assertTrue(request.result.isCompleted)
        return runBlocking { request.result.await() }
    }

    /** 沒有指定局結算時，第一次處理就在請求的連線送出標記；請求的序號遞增。 */
    @Test
    fun `a request without a round sends at the first tick`() {
        val first = markers.request(RUN_ID, connection, scope(), expected = null)
        val second = markers.request(RUN_ID, connection, scope(), expected = null)
        markers.process(server)

        assertEquals(AutotestMarker(RUN_ID, 0), sentMarker(first))
        assertEquals(AutotestMarker(RUN_ID, 1), sentMarker(second))
        assertEquals(listOf<Pair<ObserverConnection, AutotestMarker>>(connection to first.marker, connection to second.marker), environment.sent)
    }

    /** 指定的局結算還在待處理時留到下一刻，排出之後的那一刻送出。 */
    @Test
    fun `a request waits until the round is passed`() {
        environment.state = ObserverResultDeliveryState.PENDING
        val request = markers.request(RUN_ID, connection, scope(), expected = DebugResultMarkerTarget.Round(key))
        markers.process(server)
        assertFalse(request.result.isCompleted)
        assertTrue(environment.sent.isEmpty())

        environment.state = ObserverResultDeliveryState.PASSED
        markers.process(server)
        assertEquals(request.marker, sentMarker(request))
        assertEquals(listOf<Pair<ObserverConnection, AutotestMarker>>(connection to request.marker), environment.sent)
    }

    /** 待處理時交付記下卡住的錯誤就以那個錯誤結束，不再等。 */
    @Test
    fun `a stuck delivery fails the request with its cause`() {
        environment.state = ObserverResultDeliveryState.PENDING
        val stuck = IllegalStateException("identity dispatch failure")
        environment.failure = stuck
        val request = markers.request(RUN_ID, connection, scope(), expected = DebugResultMarkerTarget.Round(key))
        markers.process(server)

        assertSame(stuck, completionCause(request)?.cause)
        assertTrue(environment.sent.isEmpty())
    }

    /** 交付不再認得連線或這一局時結束請求。 */
    @Test
    fun `a delivery that no longer knows the connection or round fails the request`() {
        for (state in listOf(ObserverResultDeliveryState.NOT_REGISTERED, ObserverResultDeliveryState.GONE)) {
            environment.state = state
            val request = markers.request(RUN_ID, connection, scope(), expected = DebugResultMarkerTarget.Round(key))
            markers.process(server)
            assertTrue(failureOf(request).contains(state.name), state.name)
        }
        assertTrue(environment.sent.isEmpty())
    }

    /** 連線被取代、沒有玩家、桌子來源換掉、局不在允許的範圍、對局換場或重新載入時結束請求，不送出。 */
    @Test
    fun `a changed scope or connection fails the request`() {
        fun failure(scope: DebugResultMarkerScope = scope(), prepare: () -> Unit = {}): String {
            val request = markers.request(RUN_ID, connection, scope, expected = null)
            prepare()
            markers.process(server)
            return failureOf(request).also { environment.reset() }
        }

        assertTrue(failure { environment.current = TestConnection(connection.observerId) }.contains("replaced"))
        assertTrue(failure { environment.hasPlayer = false }.contains("no current player"))
        assertTrue(failure { environment.currentSource = false }.contains("source"))
        assertTrue(failure(scope(roundSerials = setOf(game.tableState.roundSerial + 1))).contains("round serial"))
        assertTrue(failure(scope().copy(matchId = Uuid.random())).contains("another match"))
        assertTrue(failure(scope().copy(openingGeneration = game.openingGeneration + 1)).contains("opening"))
        assertTrue(failure(scope().copy(loadGeneration = store.published.value.loadGeneration + 1)).contains("load generation"))
        assertTrue(environment.sent.isEmpty())
    }

    /** 送出時丟錯（例如連線不能收標記的頻道）時以那個錯誤結束，不當成已送出。 */
    @Test
    fun `a send failure fails the request`() {
        environment.sendFailure = IllegalStateException("channel unavailable")
        val request = markers.request(RUN_ID, connection, scope(), expected = null)
        markers.process(server)

        assertEquals("channel unavailable", failureOf(request))
    }

    /** 取消的請求不再送出；停服時結束所有還沒完成的請求。 */
    @Test
    fun `cancel and stop end pending requests without sending`() {
        environment.state = ObserverResultDeliveryState.PENDING
        val cancelled = markers.request(RUN_ID, connection, scope(), expected = DebugResultMarkerTarget.Round(key))
        val stopped = markers.request(RUN_ID, connection, scope(), expected = DebugResultMarkerTarget.Round(key))
        markers.cancel(cancelled)
        markers.stop()
        environment.state = ObserverResultDeliveryState.PASSED
        markers.process(server)

        assertIs<CancellationException>(completionCause(cancelled))
        assertTrue(failureOf(stopped).contains("stopped"))
        assertTrue(environment.sent.isEmpty())
    }

    /**
     * 只有玩家身分的連線。
     *
     * @property observerId 玩家。
     */
    private class TestConnection(override val observerId: Uuid) : ObserverConnection

    /** 測試決定回傳值的環境，記下送出的標記。 */
    private inner class FakeEnvironment : DebugResultMarkerEnvironment {
        /** 交付進度。 */
        var state = ObserverResultDeliveryState.PASSED

        /** 卡住的交付錯誤。 */
        var failure: Throwable? = null

        /** 玩家目前的連線。 */
        var current: ObserverConnection = connection

        /** 連線上是否有玩家。 */
        var hasPlayer = true

        /** 桌子來源是否仍是目前的來源。 */
        var currentSource = true

        /** 送出時丟出的錯誤。 */
        var sendFailure: Throwable? = null

        /** 送出的標記。 */
        val sent = mutableListOf<Pair<ObserverConnection, AutotestMarker>>()

        /** 回到預設值。 */
        fun reset() {
            current = connection
            hasPlayer = true
            currentSource = true
        }

        override fun deliveryState(connection: ObserverConnection, venueId: Uuid, target: DebugResultMarkerTarget) = state

        override fun deliveryFailure(connection: ObserverConnection, venueId: Uuid): Throwable? = failure

        override fun currentConnection(observerId: Uuid): ObserverConnection = current

        override fun isCurrent(source: TableStateTicket): Boolean = currentSource

        override fun hasCurrentPlayer(connection: ObserverConnection, server: MinecraftServer): Boolean = hasPlayer

        override fun send(connection: ObserverConnection, server: MinecraftServer, marker: AutotestMarker) {
            sendFailure?.let { throw it }
            sent += connection to marker
        }
    }

    /** 測試用的常數與略過建構的物件所在的伴生物件。 */
    private companion object {
        /** 自動測試執行。 */
        const val RUN_ID = "run"

        /** 配置略過建構的物件。 */
        val unsafe: Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

        /** 略過建構的伺服器，只用來傳給環境。 */
        val server: MinecraftServer by lazy {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            unsafe.allocateInstance(DedicatedServer::class.java) as DedicatedServer
        }

        /**
         * 建立略過建構的物件，只用來比較身分。
         *
         * @param type 類別。
         * @return 物件。
         */
        fun <T> allocate(type: Class<T>): T = type.cast(unsafe.allocateInstance(type))
    }
}
