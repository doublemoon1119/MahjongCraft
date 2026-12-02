@file:OptIn(MahjongCraftInternalApi::class, ExperimentalCoroutinesApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.mojang.brigadier.suggestion.Suggestion
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/** 驗證延後回覆的閘門只在存檔就緒且仍發布時開啟，以及非同步補全一定完成。 */
class WorldReplyGateTest {
    /** 發布槽。 */
    private val holder = WorldRuntimeHolder()

    /**
     * 閘門在綁定執行環境之前、存檔未就緒、停止、或發布槽換代之後都關閉；只有綁定、就緒而且仍發布時開啟。
     * 閘門關閉時，回覆對象取不到玩家。
     */
    @Test
    fun `the gate opens only while its world is ready and published`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val source = WorldScopeSource(runtime.server)
        val gate = WorldReplyGate(source = source, holder = holder, dispatchers = UnusedDispatchers)
        holder.publish(runtime)
        assertFalse(gate.isOpen(), "open before the runtime was bound")

        source.bindRuntime(runtime)
        assertFalse(gate.isOpen(), "open before the world was ready")
        runtime.advanceAdmission(WorldAdmission.READY)
        assertTrue(gate.isOpen())
        val unbound = WorldReplyGate(source = WorldScopeSource(runtime.server), holder = holder, dispatchers = UnusedDispatchers)
        val requester = WorldRuntimeTestSupport.player(Uuid.random()).also(WorldRuntimeTestSupport::listener).withServer(runtime)
        assertNull(unbound.replyTo(requester).currentPlayer(), "an unbound gate resolved a player")

        runtime.advanceAdmission(WorldAdmission.STOPPING)
        assertFalse(gate.isOpen(), "open after stopping started")

        val replaced = WorldRuntimeTestSupport.runtime(runtime.server)
        val replacedSource = WorldScopeSource(replaced.server).also { it.bindRuntime(replaced) }
        val replacedGate = WorldReplyGate(source = replacedSource, holder = holder, dispatchers = UnusedDispatchers)
        holder.clear(runtime)
        assertFalse(replacedGate.isOpen(), "open while another runtime was published")
        holder.publish(replaced)
        assertTrue(replacedGate.isOpen())
    }

    /**
     * 仍就緒的存檔被另一個取代（舊的沒有開始停止）時，舊存檔的閘門關閉；新存檔的閘門開啟。
     */
    @Test
    fun `replacing a ready world closes its gate`() {
        val runtime = WorldRuntimeTestSupport.runtime()
        val gate = boundGate(runtime)
        holder.publish(runtime)
        assertTrue(gate.isOpen())

        holder.clear(runtime)
        val replacement = WorldRuntimeTestSupport.runtime(runtime.server)
        holder.publish(replacement)

        assertEquals(WorldAdmission.READY, runtime.admission)
        assertFalse(gate.isOpen(), "the replaced world still accepted replies")
        assertTrue(boundGate(replacement).isOpen())
    }

    /**
     * 回覆對象以建立時的連線與伺服器真的玩家表決定收件者。每種情況先確認同一個回覆對象原本可以送出，再改變狀態：
     *
     * - 同一條連線上重生後送給重生後的玩家物件。
     * - 同一個 UUID 從新的連線重新登入後，舊請求的回覆不送；新連線的請求照送。
     * - 連線關閉、玩家表還沒移除時不送。
     * - 存檔開始停止，或仍就緒的存檔被另一個取代時不送。
     */
    @Test
    fun `a reply reaches only the requesting connection`() {
        val runtime = WorldRuntimeTestSupport.runtime()
        val server = runtime.server
        val gate = boundGate(runtime)
        holder.publish(runtime)
        val requester = WorldRuntimeTestSupport.player(Uuid.random(), server)
        val connection = WorldRuntimeTestSupport.connect(requester, server)
        val reply = gate.replyTo(requester)
        val sent = mutableListOf<ServerPlayer>()

        assertTrue(reply.sendIfCurrent { sent += it })
        val respawned = WorldRuntimeTestSupport.respawn(connection, server)
        assertTrue(reply.sendIfCurrent { sent += it })
        assertEquals(listOf(requester, respawned), sent)

        val relogged = WorldRuntimeTestSupport.connect(WorldRuntimeTestSupport.player(requester.uuid.toKotlinUuid(), server), server)
        assertNull(reply.currentPlayer(), "a reply went to a newer connection of the same player")
        val newer = gate.replyTo(relogged.player)
        assertSame(relogged.player, newer.currentPlayer())
        WorldRuntimeTestSupport.disconnect(relogged)
        assertNull(newer.currentPlayer(), "a reply went to a closed connection")

        val other = WorldRuntimeTestSupport.connect(WorldRuntimeTestSupport.player(Uuid.random(), server), server).player
        val beforeReplace = gate.replyTo(other)
        assertSame(other, beforeReplace.currentPlayer())
        holder.clear(runtime)
        val replacement = WorldRuntimeTestSupport.runtime(server)
        holder.publish(replacement)
        assertNull(beforeReplace.currentPlayer(), "a reply from a replaced world was sent")

        val beforeStop = boundGate(replacement).replyTo(other)
        assertSame(other, beforeStop.currentPlayer())
        replacement.advanceAdmission(WorldAdmission.STOPPING)
        assertNull(beforeStop.currentPlayer(), "a reply was sent after stopping started")
    }

    /**
     * 從背景送出的回覆在切到主執行緒之後才重驗：切換排隊期間發生的重新登入、離線、停止與存檔換代都會擋下這次回覆；
     * 沒有改變時照送。
     */
    @Test
    fun `a background reply rechecks after switching to the main thread`() {
        val scenarios = linkedMapOf<String, (Fixture) -> Unit>(
            "unchanged" to {},
            "relogin" to { fixture ->
                WorldRuntimeTestSupport.connect(WorldRuntimeTestSupport.player(fixture.requester.uuid.toKotlinUuid(), fixture.runtime.server), fixture.runtime.server)
            },
            "disconnect" to { fixture -> WorldRuntimeTestSupport.disconnect(fixture.connection) },
            "stopping" to { fixture -> fixture.runtime.advanceAdmission(WorldAdmission.STOPPING) },
            "replaced" to { fixture ->
                holder.clear(fixture.runtime)
                holder.publish(WorldRuntimeTestSupport.runtime(fixture.runtime.server))
            },
        )
        scenarios.forEach { (name, change) ->
            val fixture = Fixture()
            val sent = mutableListOf<ServerPlayer>()
            val result = CompletableDeferred<Boolean>()
            CoroutineScope(Dispatchers.Unconfined).launch {
                result.complete(fixture.reply.send { sent += it })
            }
            assertEquals(1, fixture.main.tasks.size, "$name: the reply did not wait for the main thread")
            assertTrue(sent.isEmpty())

            change(fixture)
            fixture.main.drain()

            val expected = name == "unchanged"
            assertEquals(expected, result.getCompleted(), name)
            assertEquals(if (expected) listOf(fixture.requester) else emptyList(), sent, name)
            holder.clear(fixture.runtime)
            holder.currentForOpening()?.let(holder::clear)
        }
    }

    /** 一次背景回覆的測試環境：已發布、就緒的存檔，一位以開著的連線加入的請求者，以及排隊執行的主執行緒。 */
    private inner class Fixture {
        /** 排隊執行的主執行緒。 */
        val main = QueuedDispatcher()

        /** 存檔。 */
        val runtime: WorldRuntime = WorldRuntimeTestSupport.runtime()

        /** 請求者。 */
        val requester: ServerPlayer = WorldRuntimeTestSupport.player(Uuid.random(), runtime.server)

        /** 請求者的連線。 */
        val connection = WorldRuntimeTestSupport.connect(requester, runtime.server)

        /** 請求的回覆對象。 */
        val reply: PlayerReplyTarget

        init {
            val source = WorldScopeSource(runtime.server).also { it.bindRuntime(runtime) }
            holder.publish(runtime)
            reply = WorldReplyGate(source = source, holder = holder, dispatchers = MainOnlyDispatchers(main)).replyTo(requester)
        }
    }

    /**
     * 建立已綁定 [runtime] 的閘門。
     *
     * @param runtime 執行環境。
     * @return 閘門。
     */
    private fun boundGate(runtime: WorldRuntime): WorldReplyGate = WorldReplyGate(source = WorldScopeSource(runtime.server).also { it.bindRuntime(runtime) }, holder = holder, dispatchers = UnusedDispatchers)

    /** 補全的查詢正常完成時以它的候選完成；作用域在開始前就取消、或查詢失敗時以空的候選完成。 */
    @Test
    fun `async suggestions always complete`() {
        // 查詢失敗是預期的；吞掉例外，不讓它變成未處理的協程例外。
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })
        val completed = scope.suggestAsync(SuggestionsBuilder("", 0)) { SuggestionsBuilder("", 0).suggest("a").build() }
        assertEquals(listOf("a"), completed.get(5, TimeUnit.SECONDS).list.map(Suggestion::getText))

        val failing = scope.suggestAsync(SuggestionsBuilder("", 0)) { error("query failed") }
        assertTrue(failing.get(5, TimeUnit.SECONDS).isEmpty)

        val blocked = CompletableDeferred<Unit>()
        val cancelled = CoroutineScope(SupervisorJob() + Dispatchers.Default).apply { cancel() }
        val neverStarted = cancelled.suggestAsync(SuggestionsBuilder("", 0)) {
            blocked.await()
            SuggestionsBuilder("", 0).suggest("late").build()
        }
        assertTrue(neverStarted.get(5, TimeUnit.SECONDS).isEmpty)
        scope.cancel()
    }

    /**
     * 讓玩家屬於執行環境的伺服器。
     *
     * @param runtime 執行環境。
     * @return 這位玩家。
     */
    private fun ServerPlayer.withServer(runtime: WorldRuntime): ServerPlayer = also {
        WorldRuntimeTestSupport.put(it, ServerPlayer::class.java, "server", runtime.server)
    }

    /** 這些測試不切換執行緒。 */
    private object UnusedDispatchers : CoroutineDispatchers {
        override val main: CoroutineDispatcher get() = error("Not used in these tests")
        override val io: CoroutineDispatcher get() = error("Not used in these tests")
        override val default: CoroutineDispatcher get() = error("Not used in these tests")
        override val aiDecision: CoroutineDispatcher get() = error("Not used in these tests")
        override val aiDecisionParallelism: Int get() = error("Not used in these tests")
    }
}
