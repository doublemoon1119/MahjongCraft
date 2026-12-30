package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.platform.WinRoundContinuationChain
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSession
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldRuntimeLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldStopTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.DevelopmentWorldHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.DevelopmentWorldPreparation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.MahjongCraftDevelopmentEntrypoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.provide
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner.StopStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.CommittedFactsDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.MinecraftTablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ServerThreadGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.StoolSeatServiceLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.MatchStatisticsService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldPacketRoutes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import net.minecraft.SharedConstants
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedPlayerList
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.server.players.PlayerList
import net.minecraft.util.thread.BlockableEventLoop
import net.minecraft.world.entity.Entity
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.instance.ResolutionContext
import org.koin.core.module.Module
import org.koin.core.parameter.emptyParametersHolder
import org.koin.core.qualifier.TypeQualifier
import org.koin.core.registry.ScopeRegistry
import org.koin.core.scope.Scope
import sun.misc.Unsafe
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.Queue
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlin.reflect.KClass
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 驗證正式組裝提供每次開啟存檔需要的物件，且程序常駐的物件不依賴開啟中的存檔。各正式載入器以自己的伺服器模組繼承並執行。
 *
 * 這份測試只由載入器模組編譯：伺服器模組包含載入器的服務，不使用載入器的模組無法提供。
 */
abstract class WorldRuntimeAssemblyContract {
    /** @return 載入器正式的伺服器端 Koin 模組。 */
    protected abstract fun serverModule(): Module

    /** 記錄向載入器註冊的接收器；不送出封包。 */
    protected val transport = RecordingPacketTransport()

    /** 頻道在建立時就需要收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    /** 每個測試結束後清除全域 Koin 容器。 */
    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    /**
     * 不開任何存檔時，根層的每一個定義都能建立；每次開啟存檔才有的服務在根層都無法解析。
     *
     * - 根層定義以 Koin 的定義清單逐一建立，包含之後新增的定義。
     * - 無法解析的清單涵蓋入口服務組、權威狀態與快照、設定、位置索引、時鐘、牌譜寫入器、事件交付與開發工具回呼；
     *   新增但未列入清單的存檔服務由盤點與評審負責。
     */
    @Test
    fun `the root graph builds without a world and holds no world services`() {
        val koin = startProduction()

        val failures = rootDefinitionFailures(koin)

        assertEquals(emptyMap(), failures)
        assertNull(koin.get<WorldRuntimeHolder>().findOwnedBy(allocate(DedicatedServer::class.java)))
        assertEquals(emptyList(), WORLD_ONLY_TYPES.filter { type -> rootProvides(koin, type) }.map { it.simpleName })
    }

    /** 經由實際的開存檔流程開啟後，scope 內的每一個定義與它的每一個介面別名都能建立，並且取得同一個物件。 */
    @Test
    fun `every world definition builds through the real opening`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = allocate(DedicatedServer::class.java)

        loader.fire("onServerAboutToStart", server)
        val scope = worldScope(koin, assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server)))

        assertEquals(emptyMap(), scopeDefinitionFailures(koin, scope))
        assertSame(scope.get<GameRepository>(), scope.get<GameRepositoryImpl>())
        assertSame(server, scope.get<MinecraftServer>())
    }

    /**
     * 兩個存檔的 scope 互相隔離：同一個 scope 內取得同一個物件，不同 scope 各自一份；根層的定義兩邊相同。
     * 玩家歸屬一邊寫入，另一邊看不到。
     */
    @Test
    fun `two world scopes keep their own objects`() {
        val koin = startProduction()
        val first = openScope(koin, "isolation-first")
        val second = openScope(koin, "isolation-second")

        assertSame(first.get<AuthoritativeStateStore>(), first.get<AuthoritativeStateStore>())
        assertNotSame(first.get<AuthoritativeStateStore>(), second.get<AuthoritativeStateStore>())
        assertNotSame(first.get<WorldEntryServices>(), second.get<WorldEntryServices>())
        assertSame(first.get<MahjongModuleRegistry>(), second.get<MahjongModuleRegistry>())
        assertNotSame(first.get<PlayerMembershipRepository>(), second.get<PlayerMembershipRepository>())
        assertSame(first.get<PlayerMembershipRepository>(), first.get<PlayerMembershipRepositoryImpl>())
        val firstTableId = Uuid.random()
        val secondTableId = Uuid.random()
        val playerId = Uuid.random()
        runBlocking {
            assertTrue(first.get<PlayerMembershipRepository>().claim(playerId, firstTableId))
            assertTrue(second.get<PlayerMembershipRepository>().claim(playerId, secondTableId))
            first.get<PlayerMembershipRepository>().clearAll()

            assertNull(first.get<PlayerMembershipRepository>().getVenueId(playerId))
            assertEquals(secondTableId, second.get<PlayerMembershipRepository>().getVenueId(playerId))
        }
    }

    /**
     * 呈現佇列清理用的 session 呈現狀態不依賴呈現發布器：在新的 scope 先建立它，再建立發布器與桌面物件的服務。
     * 這些服務同一個 scope 內是同一份，不同 scope 各自一份。
     */
    @Test
    fun `the presentation session state builds before the publisher`() {
        val koin = startProduction()
        val first = openScope(koin, "session-state-first")
        val second = openScope(koin, "session-state-second")

        val state = first.get<TablePresentationSessionState<*>>()
        first.get<ServerThreadGamePresentationPublisher>()

        assertSame(state, first.get<MinecraftTablePresentationSessionState>())
        assertSame(first.get<TablePropRestoration>(), first.get<TablePropRestoration>())
        assertNotSame(first.get<TablePropRestoration>(), second.get<TablePropRestoration>())
        assertNotSame(first.get<TableTileArranger>(), second.get<TableTileArranger>())
        assertNotSame(first.get<TableContextResolver>(), second.get<TableContextResolver>())
    }

    /**
     * 經由事件路由關閉存檔：stopping 與 stopped 的監聽器執行時 scope 仍在、可以取得存檔的物件；清理完成的通知送出時 scope 已關閉。
     * 清理後，組裝時延後取得依賴的 AI 顯示名稱解析器仍可使用，不再向容器取物件。停止步驟失敗時後面的步驟照常執行，失敗平鋪合併。
     */
    @Test
    fun `the world scope stays open through the stop events and closes before the notification`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = schedulingServer(ConcurrentLinkedQueue())
        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))
        val scope = worldScope(koin, runtime)
        val scopeId = scope.id
        val names = scope.get<ServerAiPlayerDisplayNameResolver>()
        val observed = mutableListOf<String>()
        runtime.events.onServerStopping { observed += "stopping open ${koin.getScopeOrNull(scopeId) != null}" }
        runtime.events.onServerStopped { observed += "stopped open ${koin.getScopeOrNull(scopeId) != null}" }
        runtime.resources.onReleased { observed += "released open ${koin.getScopeOrNull(scopeId) != null}" }
        runtime.services.serverHolder.set(server)

        // 本體部分停止處理需要真實的世界，在略過建構的伺服器上會失敗；路由仍執行其餘監聽器並清理，最後才拋出。
        val failure = assertFailsWith<InvocationTargetException> { loader.fire("onServerStopped", server) }

        assertEquals(listOf("stopping open true", "stopped open true", "released open false"), observed)
        // 關服收尾排在後面的同步步驟照常執行，不因前面的步驟失敗而跳過。
        assertNull(runtime.services.serverHolder.current())
        assertTrue(failure.targetException.suppressed.none { it is WorldFailureGroup }, "failures are flattened")
        @Suppress("UNCHECKED_CAST") // 解析器以這個型別保存查詢。
        val charactersForMatch = ServerAiPlayerDisplayNameResolver::class.java.getDeclaredField("charactersForMatch")
            .apply { isAccessible = true }.get(names) as (Uuid) -> Map<Uuid, *>
        assertEquals(emptyMap<Uuid, Any?>(), charactersForMatch(Uuid.random()))
    }

    /**
     * 組裝時附加的停止柵欄與關服步驟：
     *
     * - 停止柵欄在進入停止時、stopping 監聽器之前執行，這時停止還不可見。
     * - 一般步驟在本體收尾之前、伺服器主執行緒執行，經過背景執行緒後回到主執行緒；這時存檔的協程範圍已關閉准入，權威寫入仍開放。
     * - 最後步驟在權威寫入結束之後、伺服器解除綁定之前執行。
     * - 之後登記的 stopping 監聽器看到伺服器已解除綁定。
     * 組裝結束後不能再登記。
     */
    @Test
    fun `stop steps registered during assembly run first on the server thread`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        val tool = StopStepDevelopmentTool()
        WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(tool), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = schedulingServer(ConcurrentLinkedQueue())
        val serverThread = Thread.currentThread()
        put(server, MinecraftServer::class.java, "serverThread", serverThread)
        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))
        runtime.events.onServerStopping { tool.observed += "stopping listener: bound ${runtime.services.serverHolder.current() != null}" }
        runtime.services.serverHolder.set(server)
        val store = runtime.services.authoritativeStore

        loader.fire("onServerStopped", server)

        assertAuthorityRetired(store)
        assertEquals(
            expected = listOf(
                "fence: admission EARLY",
                "step: server thread true, bound true, app scope accepts work false, authority available true",
                "final: server thread true, bound true, app scope accepts work false, authority available false",
                "stopping listener: bound false",
            ),
            actual = tool.observed,
        )
        assertFailsWith<IllegalStateException> { checkNotNull(tool.assembly).registerStopSteps(emptyList()) }
    }

    /**
     * 停止時限依存檔決定：
     *
     * - 開發工具在準備存檔時提供的時限，就是停止流程與牌譜寫入器讀到的那一份。
     * - 沒有提供時，兩者都讀生命週期的預設時限。
     */
    @Test
    fun `a development tool's stop timings replace the default for that world`() {
        val koin = startProduction()
        val provided = WorldStopTimings(venueDrain = 3.seconds)
        val tool = StopTimingsDevelopmentTool(provided)
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(tool), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val providing = schedulingServer(ConcurrentLinkedQueue())
        loader.fire("onServerAboutToStart", providing)
        val withProvided = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(providing))
        assertSame(provided, withProvided.attachment(WorldRuntimeLifecycle.STOP_TIMINGS))
        assertSame(provided, worldSource(koin, withProvided).prepared(WorldStopTimings::class))
        loader.fire("onServerStopped", providing)

        tool.timings = null
        val plain = schedulingServer(ConcurrentLinkedQueue())
        loader.fire("onServerAboutToStart", plain)
        val withDefault = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(plain))
        assertSame(UNLIMITED_STOP_TIMINGS, withDefault.attachment(WorldRuntimeLifecycle.STOP_TIMINGS))
        assertSame(UNLIMITED_STOP_TIMINGS, worldSource(koin, withDefault).prepared(WorldStopTimings::class))
        loader.fire("onServerStopped", plain)
    }

    /**
     * 取得執行環境的存檔 scope 來源。
     *
     * @param koin 本體容器。
     * @param runtime 存檔執行環境。
     * @return 開啟這次存檔時建立的來源。
     */
    private fun worldSource(koin: Koin, runtime: WorldRuntime): WorldScopeSource = checkNotNull(koin.getScope(checkNotNull(runtime.resources.scopeId)).getSource<WorldScopeSource>())

    /**
     * 應用作用域的工作在等待與取消寬限之後仍沒有結束時：
     *
     * - 場地寫入立刻中止，沒有排空，即使沒有持有中的寫入；
     * - 權威寫入照常結束，衍生狀態不清除；
     * - 組裝時附加的步驟照常執行。
     */
    @Test
    fun `a stop whose application work never finishes aborts venue writes and keeps derived state`() {
        val timings = unlimitedStopTimings(applicationShutdown = EXPIRING_WAIT, applicationCancellationGrace = EXPIRING_WAIT)
        val outcome = stopWithApplicationWork(timings) { work ->
            work.job = work.scope.launch {
                work.started.complete(Unit)
                withContext(NonCancellable) { work.release.await() }
            }
        }

        assertFalse(outcome.venueWritesDrained, "venue writes were aborted instead of drained")
        assertTrue(outcome.authorityRetired)
        assertTrue(outcome.membershipKept, "derived state is discarded with the world scope instead of cleared")
        assertEquals(listOf("fence", "step", "final"), outcome.toolSteps)
    }

    /** 應用作用域的工作在取消寬限內結束時視為全部結束：場地寫入排空，權威寫入結束，衍生狀態清除。 */
    @Test
    fun `a stop whose application work ends within the cancellation grace clears derived state`() {
        val cancelled = CompletableDeferred<Unit>()
        val outcome = stopWithApplicationWork(unlimitedStopTimings(applicationShutdown = EXPIRING_WAIT)) { work ->
            work.job = work.scope.launch {
                try {
                    work.started.complete(Unit)
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }
        }

        assertTrue(cancelled.isCompleted, "the work ended through the cancellation")
        assertTrue(outcome.venueWritesDrained)
        assertTrue(outcome.authorityRetired)
        assertFalse(outcome.membershipKept)
        assertEquals(listOf("fence", "step", "final"), outcome.toolSteps)
    }

    /** 應用作用域沒有工作時，正常停止：場地寫入排空，權威寫入結束，衍生狀態清除。 */
    @Test
    fun `a normal stop drains venue writes, retires authority and clears derived state`() {
        val outcome = stopWithApplicationWork(UNLIMITED_STOP_TIMINGS) { work -> work.started.complete(Unit) }

        assertTrue(outcome.venueWritesDrained)
        assertTrue(outcome.authorityRetired)
        assertFalse(outcome.membershipKept)
    }

    /**
     * 停止時有發布許可在撤銷時限之後仍沒有結束：其他條件都成立（應用工作結束、場地寫入排空），權威寫入照常擋下，
     * 但退休沒有確認完成，衍生狀態不清除。
     */
    @Test
    fun `a stop whose publish permit outlives the revoke deadline keeps derived state`() {
        val outcome = stopWithApplicationWork(unlimitedStopTimings(permitRevoke = EXPIRING_WAIT)) { work ->
            work.helper = thread(isDaemon = true, name = "held publish permit") {
                work.store.withinPublishPermit {
                    work.started.complete(Unit)
                    runBlocking { work.release.await() }
                }
            }
        }

        assertTrue(outcome.venueWritesDrained)
        assertTrue(outcome.authorityRetired, "authority is retired and refuses new permits even though one was still held")
        assertTrue(outcome.membershipKept, "derived state is discarded with the world scope instead of cleared")
    }

    /**
     * 開發工具在準備存檔時提供的時限就是停止流程使用的時限：生命週期的預設不限時，工具提供的發布許可上限會逾時，
     * 結果與預設本身就是那組時限時相同。
     */
    @Test
    fun `a stop uses the timings a development tool provides for that world`() {
        val outcome = stopWithApplicationWork(
            timings = UNLIMITED_STOP_TIMINGS,
            provided = unlimitedStopTimings(permitRevoke = EXPIRING_WAIT),
        ) { work ->
            work.helper = thread(isDaemon = true, name = "held publish permit") {
                work.store.withinPublishPermit {
                    work.started.complete(Unit)
                    runBlocking { work.release.await() }
                }
            }
        }

        assertTrue(outcome.venueWritesDrained)
        assertTrue(outcome.authorityRetired)
        assertTrue(outcome.membershipKept, "the stop waited without a limit instead of using the provided permit limit")
    }

    /**
     * 以 [timings] 停止一個綁定伺服器的存檔，在停止前於應用作用域啟動 [work]，並記下玩家場地歸屬是否保留。
     *
     * @param timings 生命週期的預設停止時限；只有 [work] 擋住的那一段等待有上限，其他等待不限時。
     * @param provided 開發工具在準備存檔時提供的停止時限；為 null 時不提供，使用 [timings]。
     * @param work 停止前啟動的工作，見 [StopWork]；停止前等它開始，停止之後才放行。
     * @return 停止結果。
     */
    private fun stopWithApplicationWork(
        timings: WorldStopTimings,
        provided: WorldStopTimings? = null,
        work: (StopWork) -> Unit,
    ): StopOutcome {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        val tool = StopStepDevelopmentTool(provided)
        WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(tool), stopTimings = timings).install(loader.events)
        val server = schedulingServer(ConcurrentLinkedQueue())
        put(server, MinecraftServer::class.java, "serverThread", Thread.currentThread())
        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))
        val services = runtime.services
        services.serverHolder.set(server)
        val memberships = worldScope(koin, runtime).get<PlayerMembershipRepository>()
        val playerId = Uuid.random()
        runBlocking { memberships.claim(playerId, Uuid.random()) }
        val store = services.authoritativeStore
        // 存檔清理時的柵欄一律中止場地寫入；在清理之前的 stopped 監聽器記下停止流程留下的狀態。
        var drainedAtStopped = false
        var retiredAtStopped = false
        runtime.events.onServerStopped {
            drainedAtStopped = store.venueWritesClosedAndDrained
            retiredAtStopped = !store.isAvailable && store.withinPublishPermit { Unit } == null
        }
        val release = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val work = StopWork(services.appScope, store, release, started)
        try {
            work(work)
            runBlocking { started.await() }
            loader.fire("onServerStopped", server)
        } finally {
            release.complete(Unit)
            work.helper?.join()
            work.job?.let { job -> runBlocking { job.join() } }
        }
        return StopOutcome(
            venueWritesDrained = drainedAtStopped,
            authorityRetired = retiredAtStopped,
            membershipKept = runBlocking { memberships.getVenueId(playerId) } != null,
            toolSteps = tool.observed.map { it.substringBefore(":") },
        )
    }

    /**
     * 停止前啟動的工作可用的對象。
     *
     * @property scope 存檔的應用作用域。
     * @property store 存檔的權威狀態。
     * @property release 停止結束後完成。
     * @property started 工作開始時由工作完成。
     */
    private class StopWork(
        val scope: AppCoroutineScope,
        val store: AuthoritativeStateStore,
        val release: CompletableDeferred<Unit>,
        val started: CompletableDeferred<Unit>,
    ) {
        /** 工作另外開的執行緒；停止後放行時等它結束。 */
        var helper: Thread? = null

        /** 工作在應用作用域啟動的協程；停止後放行時等它結束。 */
        var job: Job? = null
    }

    /**
     * 一次停止的結果。
     *
     * @property venueWritesDrained 停止流程結束時（存檔清理之前），場地寫入已關閉並排空，不是中止。
     * @property authorityRetired 停止流程結束時（存檔清理之前），權威狀態已退休，不再發出發布許可。
     * @property membershipKept 玩家場地歸屬沒有被清除。
     * @property toolSteps 開發工具的柵欄與步驟依序執行的種類。
     */
    private data class StopOutcome(
        val venueWritesDrained: Boolean,
        val authorityRetired: Boolean,
        val membershipKept: Boolean,
        val toolSteps: List<String>,
    )

    /** 沒有收到 started 的存檔（主執行緒派送器沒有綁定伺服器）關服時，不執行附加的關服步驟，停止柵欄照常執行，存檔照常清理。 */
    @Test
    fun `stop steps are skipped for a world that never started`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        val tool = StopStepDevelopmentTool()
        WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(tool), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = schedulingServer(ConcurrentLinkedQueue())
        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))
        val store = runtime.services.authoritativeStore

        // 本體部分停止處理可能需要真實的世界而失敗；這裡只看附加步驟與清理，不看本體的失敗。
        runCatching { loader.fire("onServerStopped", server) }

        assertEquals(listOf("fence: admission EARLY"), tool.observed)
        assertTrue(runtime.resources.isReleased, "the world that never started was not cleaned up")
        assertAuthorityRetired(store)
    }

    /**
     * 關服時，停止前已加入呈現佇列的項目由收尾抽取播完：
     *
     * - 本體經過背景執行緒後回到伺服器主執行緒繼續，這時存檔的協程範圍已關閉准入；
     * - 項目結算一次，之後佇列不再接受加入。
     */
    @Test
    fun `stopping plays queued presentation work on the server thread before closing the queue`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = schedulingServer(ConcurrentLinkedQueue())
        val serverThread = Thread.currentThread()
        put(server, MinecraftServer::class.java, "serverThread", serverThread)
        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))
        val services = runtime.services
        // started 需要真實的世界，這裡只開始呈現佇列的 session。
        services.presentationQueue.startSession(server)
        services.serverHolder.set(server)
        val observed = Collections.synchronizedList(mutableListOf<String>())
        val accepted = services.presentationQueue.submit("observe the entry") {
            PresentationAdmission(
                body = {
                    withContext(Dispatchers.Default) { }
                    observed += "body: server thread ${Thread.currentThread() === serverThread}, " +
                        "app scope accepts work ${services.appScope.coroutineContext[Job]?.isActive}"
                },
                settlement = listOf(PresentationSettlementAction(name = "observe the settlement", worldAffine = true) { observed += "settled" }),
            )
        }

        loader.fire("onServerStopped", server)

        assertTrue(accepted)
        assertEquals(listOf("body: server thread true, app scope accepts work false", "settled"), observed)
        assertFalse(services.presentationQueue.submit("submitted after the stop") { PresentationAdmission(body = { }) })
    }

    /** Koin 把麻將凳 provider 與 [SeatProvider] 綁定到同一個物件，它的建構參數只有 [StoolSeatServiceLookup]，不含存檔的服務。 */
    @Test
    fun `the stool seat provider holds only a lookup`() {
        val koin = startProduction()

        val provider = koin.get<MahjongStoolSeatProvider>()

        assertSame(provider, koin.get<SeatProvider<*, *>>())
        val parameterTypes = MahjongStoolSeatProvider::class.java.constructors.single().parameterTypes.toList()
        assertEquals(listOf<Class<*>>(StoolSeatServiceLookup::class.java), parameterTypes)
    }

    /**
     * 解析座位 provider 與它的查找，都不會建立存檔的服務組，也不會建立凳子乘坐服務。
     *
     * 以 Koin 是否已建立這些單例判斷：查找的定義若在解析時就取用它們，測試會失敗。
     */
    @Test
    fun `the stool seat lookup never creates world services before a world opens`() {
        val koin = startProduction()

        koin.get<MahjongStoolSeatProvider>()
        koin.get<SeatProvider<*, *>>()
        koin.get<StoolSeatServiceLookup>()

        assertFalse(koin.isSingletonCreated(WorldEntryServices::class))
        assertFalse(koin.isSingletonCreated(MahjongStoolSeatService::class))
    }

    /**
     * 以測試用的事件來源觸發實際註冊的伺服器即將啟動回呼：執行環境從空的查找表建立並發布，在 started 之前手動送出的事件依准入送到這一次的執行環境。
     *
     * - 以正式服務不處理的 tick 開始事件觀察路由，避免空的區塊物件進入正式服務。
     * - started 之前只收集類的監聽器收到事件，業務類的不收到。
     * - 開啟的存檔為每個路由的頻道都登記了處理。
     */
    @Test
    fun `the about-to-start callback opens a world that receives events before started`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = allocate(DedicatedServer::class.java)
        val holder = koin.get<WorldRuntimeHolder>()
        assertNull(holder.findOwnedBy(server))

        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(holder.findOwnedBy(server))
        assertEquals(WorldPacketRoutes.serverChannels.toSet(), runtime.packets.registeredChannels())
        val received = mutableListOf<MinecraftServer>()
        val business = mutableListOf<MinecraftServer>()
        runtime.events.withEntryKind(WorldEntryKind.COLLECT).onServerTickStart { received += it }
        runtime.events.onServerTickStart { business += it }
        loader.fire("onServerTickStart", server)

        assertEquals(listOf<MinecraftServer>(server), received)
        assertTrue(business.isEmpty(), "a business listener received an event before started")
    }

    /**
     * 經由實際的開存檔流程開啟的存檔，登記了開服、關服與玩家連線的正式處理。
     *
     * - started、stopping、玩家加入與玩家離線由開存檔流程自己登記；stopped 由牌譜查詢登記。
     * - 以監聽器所屬的類別辨認，只確認登記了處理；同一類別的不同處理不分辨，也不驗證處理的內容。
     * - 這些處理用到實際的存檔、牌譜與連線服務，執行結果由伺服器自動測試在真實伺服器上確認。
     */
    @Test
    fun `the opened world registers its start, stop and connection handling`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = allocate(DedicatedServer::class.java)

        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))

        val lifecycle = WorldRuntimeLifecycle::class.java.simpleName
        listOf("started", "stopping", "playerJoin", "playerDisconnect").forEach { event ->
            assertTrue(lifecycle in listenerOwners(runtime, event), "$event has no handling from $lifecycle")
        }
        assertTrue(HistoryQueryService::class.java.simpleName in listenerOwners(runtime, "stopped"))
    }

    /**
     * 同一個程序先後開啟兩次存檔，兩次登記的處理完全相同：程序共用的服務每次開啟都在新的存檔重新登記，不會只登記第一次。
     *
     * - 第一次從查找表撤除後才開第二次。這些測試的伺服器物件沒有經過建構，無法執行關服的收尾；實際關服後再開存檔由客戶端自動測試確認。
     * - 以每種事件的監聽器所屬類別依登記順序比較，封包處理比較登記的頻道。
     */
    @Test
    fun `every opening registers the same handling`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val holder = koin.get<WorldRuntimeHolder>()
        val firstServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", firstServer)
        val first = assertNotNull(holder.findOwnedBy(firstServer))
        first.close(holder, WorldFailures())
        val secondServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", secondServer)
        val second = assertNotNull(holder.findOwnedBy(secondServer))

        val events = listenersClass.declaredFields.filter { List::class.java.isAssignableFrom(it.type) }.map { it.name }
        assertTrue("tickEnd" in events)
        events.forEach { event ->
            assertEquals(listenerOwners(first, event), listenerOwners(second, event), "$event handling differs on the second opening")
        }
        assertEquals(first.packets.registeredChannels(), second.packets.registeredChannels())
    }

    /**
     * 列出執行環境某種事件的監聽器所屬的類別，依登記順序。
     *
     * @param runtime 執行環境。
     * @param event [WorldServerEvents] 的監聽器清單中保存這種事件的欄位名稱。
     * @return 類別的簡單名稱。
     */
    private fun listenerOwners(runtime: WorldRuntime, event: String): List<String> {
        val listeners = WorldServerEvents::class.java.getDeclaredField("listeners").apply { isAccessible = true }.get(runtime.events)
        val entries = listenersClass.getDeclaredField(event).apply { isAccessible = true }.get(listeners) as List<*>
        return entries.map { entry ->
            // 一般事件的監聽器包在帶種類的項目裡；生命週期事件直接是監聽器。
            val listener = checkNotNull(entry).takeUnless { it.javaClass.simpleName == "Entry" }
                ?: entry.javaClass.getDeclaredField("listener").apply { isAccessible = true }.get(entry)
            checkNotNull(listener).javaClass.name.substringAfterLast('.').substringBefore('$')
        }
    }

    /**
     * 確認存檔的自動推進停止柵欄已執行：自動推進不再接受推進。應用作用域的准入在柵欄當下的觀察見
     * `a writer queued on a stale world is refused once the next opening fences it`；清理之後它反正已取消，這裡不另外檢查。
     *
     * @param services 那次開啟的世界服務。
     */
    private fun assertStoppingFencesRan(services: WorldEntryServices) {
        assertNull(runBlocking { services.advanceManager.runExclusive(Uuid.random()) { Unit } }, "automatic advances are still accepted")
    }

    /**
     * 確認權威寫入已經結束：權威狀態已退休，也不再發出發布許可。
     *
     * @param store 執行環境的權威狀態。
     */
    private fun assertAuthorityRetired(store: AuthoritativeStateStore) {
        assertFalse(store.isAvailable, "the authoritative state was not retired")
        assertNull(store.withinPublishPermit { Unit }, "a publish permit was still granted")
    }

    /** [WorldServerEvents] 保存各種事件監聽器的類別。 */
    private val listenersClass: Class<*> = Class.forName("${WorldServerEvents::class.java.name}\$Listeners")

    /**
     * 上一次漏收停止事件時，下一次開啟先撤除並清理殘留的執行環境；組裝在世界掛鉤的任一段失敗時，發布槽保持為空，這次的 scope
     * 已關閉，原始例外照常往外傳，之後仍能正常開啟。已建立的執行環境（第二段失敗時）經由它自己的關閉轉為 CLEANED。
     */
    @Test
    fun `a failed assembly cleans up its scope and never reaches the stale one`() {
        val koin = startProduction()
        val holder = koin.get<WorldRuntimeHolder>()
        val loader = CapturingServerEvents()
        val tool = FailingDevelopmentTool()
        WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(tool), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val staleServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", staleServer)
        val stale = assertNotNull(holder.findOwnedBy(staleServer))
        val staleScopeId = checkNotNull(stale.resources.scopeId)
        val staleTicks = mutableListOf<Unit>()
        stale.events.onServerTickEnd { staleTicks += Unit }
        val staleStore = stale.services.authoritativeStore
        val staleServices = stale.services

        FailingDevelopmentTool.Phase.entries.forEach { phase ->
            tool.failIn = phase
            val failedServer = allocate(DedicatedServer::class.java)
            tool.initialized = null
            val failure = assertFailsWith<InvocationTargetException> { loader.fire("onServerAboutToStart", failedServer) }
            assertEquals("Injected $phase failure", failure.targetException.message)
            if (phase == FailingDevelopmentTool.Phase.INITIALIZE) {
                val failed = assertNotNull(tool.initialized)
                assertEquals(WorldAdmission.CLEANED, failed.admission)
                assertStoppingFencesRan(failed.services)
            }
            assertNull(holder.findOwnedBy(failedServer))
            assertEquals(emptyList(), worldScopeIds(koin), "the $phase failure kept its scope")
            loader.fire("onServerTickEnd", failedServer)
            loader.fire("onServerStopped", failedServer)
        }
        assertTrue(staleTicks.isEmpty())
        assertTrue(stale.resources.isReleased)
        assertStoppingFencesRan(staleServices)
        assertNull(staleStore.withinPublishPermit { Unit }, "the discarded world still granted a publish permit")
        assertNull(koin.getScopeOrNull(staleScopeId))

        tool.failIn = null
        val nextServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", nextServer)
        assertNotSame(stale, assertNotNull(holder.findOwnedBy(nextServer)))
    }

    /**
     * 上一次漏收停止事件、下一次開啟撤除殘留的執行環境時：
     *
     * - 殘留存檔中已排隊等待場地寫入的寫入者被拒絕；拒絕發生的當下，權威狀態已不再發出發布許可。
     * - 正持有場地的寫入者不被等待。
     * - 停止柵欄執行時，應用作用域交給新工作的已是取消的 Job，原本的 session 還在（之後才由清理取消）。
     * - 新存檔的呈現佇列是另一個實例。
     */
    @Test
    fun `a writer queued on a stale world is refused once the next opening fences it`() {
        val koin = startProduction()
        val holder = koin.get<WorldRuntimeHolder>()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val staleServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", staleServer)
        val stale = assertNotNull(holder.findOwnedBy(staleServer))
        val staleServices = stale.services
        val staleStore = staleServices.authoritativeStore
        // 正常開服時存檔載入完成後才開放場地寫入；這裡沒有 started，直接開放。
        staleStore.openVenueWrites()
        val originalSession = checkNotNull(staleServices.appScope.coroutineContext[Job])
        var admissionAtFence: Pair<Boolean, Boolean>? = null
        stale.registerStoppingFence("observe the application admission") {
            val offered = staleServices.appScope.coroutineContext[Job]
            admissionAtFence = (offered !== originalSession && offered?.isCancelled == true) to originalSession.isActive
        }
        assertNotNull(staleStore.withinPublishPermit { Unit }, "the stale world starts with a usable lease")
        val venueId = Uuid.random()
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var queuedRan = false
        var refusal: Pair<String, Unit?>? = null
        runBlocking(Dispatchers.Default) {
            val holding = launch {
                staleStore.writeVenue(venueId) {
                    held.complete(Unit)
                    release.await()
                }
            }
            try {
                held.await()
                // 不經派送、就地登記並暫停在被持有的場地上；被拒絕時在中止的執行緒上就地記下當下的發布許可。
                val queued = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                    try {
                        staleStore.writeVenue(venueId) { queuedRan = true }
                    } catch (failure: IllegalStateException) {
                        refusal = failure.javaClass.simpleName to staleStore.withinPublishPermit { Unit }
                    }
                }
                assertTrue(queued.isActive, "the writer queued behind the holder")

                val nextServer = allocate(DedicatedServer::class.java)
                loader.fire("onServerAboutToStart", nextServer)

                assertEquals("VenueWriteSequenceClosedException" to null, refusal, "refused by the closed sequence after the lease was revoked")
                assertFalse(queuedRan)
                assertTrue(holding.isActive, "the next opening does not wait for the stale holder")
                assertEquals(true to true, admissionAtFence, "the fence closed admission before the session was cancelled")
                assertNotSame(staleServices.presentationQueue, assertNotNull(holder.findOwnedBy(nextServer)).services.presentationQueue)
            } finally {
                release.complete(Unit)
            }
            holding.join()
        }
    }

    /** 發布前有競爭者先發布時，發布失敗的這次開啟經由執行環境的關閉清理自己的 scope 並轉為 CLEANED；競爭者仍保持發布。 */
    @Test
    fun `a lost publication cleans up its own scope`() {
        val koin = startProduction()
        val holder = koin.get<WorldRuntimeHolder>()
        val competitor = WorldRuntime(server = allocate(DedicatedServer::class.java), services = allocate(WorldEntryServices::class.java))
        val scopeIds = mutableListOf<String>()
        val lost = mutableListOf<WorldRuntime>()
        val lifecycle = WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS) { runtime ->
            scopeIds += checkNotNull(runtime.resources.scopeId)
            lost += runtime
            holder.publish(competitor)
        }
        val loader = CapturingServerEvents()
        lifecycle.install(loader.events)

        assertFailsWith<InvocationTargetException> { loader.fire("onServerAboutToStart", allocate(DedicatedServer::class.java)) }

        assertSame(competitor, holder.findOwnedBy(competitor.server))
        assertNull(koin.getScopeOrNull(scopeIds.single()))
        assertEquals(WorldAdmission.CLEANED, lost.single().admission)
        assertStoppingFencesRan(lost.single().services)
        assertEquals(WorldAdmission.EARLY, competitor.admission)
    }

    /** 同一個伺服器的第二次開啟被拒絕，原本的執行環境不受影響。 */
    @Test
    fun `a second opening for the same server is ignored`() {
        val koin = startProduction()
        val holder = koin.get<WorldRuntimeHolder>()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val server = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", server)
        val opened = assertNotNull(holder.findOwnedBy(server))

        loader.fire("onServerAboutToStart", server)

        assertSame(opened, holder.findOwnedBy(server))
        assertTrue(!opened.resources.isReleased)
    }

    /** 每次開啟存檔的事件登記、封包處理與服務都是新的，不與上一次共用。 */
    @Test
    fun `each world runtime gets its own registrations and services`() {
        val koin = startProduction()
        val holder = koin.get<WorldRuntimeHolder>()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList(), stopTimings = UNLIMITED_STOP_TIMINGS).install(loader.events)
        val firstServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", firstServer)
        val first = assertNotNull(holder.findOwnedBy(firstServer))
        first.close(holder, WorldFailures())
        val secondServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", secondServer)
        val second = assertNotNull(holder.findOwnedBy(secondServer))

        assertNotSame(first.events, second.events)
        assertNotSame(first.packets, second.packets)
        assertNotSame(first.services, second.services)
        assertNotSame(first.services.gameRepository, second.services.gameRepository)
    }

    /**
     * 逐一建立根層的每一個定義。直接走 Koin 的定義表建立，不經以型別查找的入口：要逐一列出的型別只在執行時才知道。
     *
     * @param koin 容器。
     * @return 建立失敗的項目與原因。全部成功時為空。
     */
    @OptIn(KoinInternalApi::class)
    private fun rootDefinitionFailures(koin: Koin): Map<String, String> {
        val root = koin.scopeRegistry.rootScope
        return koin.instanceRegistry.instances
            .filterValues { it.beanDefinition.scopeQualifier == root.scopeQualifier }
            .mapNotNull { (key, factory) ->
                val definition = factory.beanDefinition
                runCatching { factory.get(ResolutionContext(koin.logger, root, definition.primaryType, definition.qualifier, emptyParametersHolder())) }
                    .exceptionOrNull()?.let { key to it.toString() }
            }
            .toMap()
    }

    /**
     * 判斷根層是否以主要型別或介面別名提供某個型別。
     *
     * @param koin 容器。
     * @param type 型別。
     * @return 根層有提供時為 true。
     */
    @OptIn(KoinInternalApi::class)
    private fun rootProvides(koin: Koin, type: KClass<*>): Boolean = koin.instanceRegistry.instances.values
        .map { it.beanDefinition }
        .filter { it.scopeQualifier == koin.scopeRegistry.rootScope.scopeQualifier }
        .any { it.primaryType == type || type in it.secondaryTypes }

    /**
     * 逐一建立 scope 內的每一個定義，包含以介面別名登記的每一個項目；同一個定義在這個 scope 內只建立一個物件。
     *
     * 直接走 Koin 的定義表建立，不經以型別查找的入口：要逐一列出的型別只在執行時才知道。
     *
     * @param koin 容器。
     * @param scope 這次開啟的 scope。
     * @return 建立失敗或同一個定義得到不同物件的項目與原因。全部成功時為空。
     */
    @OptIn(KoinInternalApi::class)
    private fun scopeDefinitionFailures(koin: Koin, scope: Scope): Map<String, String> {
        val created = mutableMapOf<Any, Any?>()
        return koin.instanceRegistry.instances
            .filterValues { it.beanDefinition.scopeQualifier == TypeQualifier(WorldScope::class) }
            .mapNotNull { (key, factory) ->
                runCatching {
                    val definition = factory.beanDefinition
                    val instance = factory.get(ResolutionContext(koin.logger, scope, definition.primaryType, definition.qualifier, emptyParametersHolder()))
                    val earlier = created.getOrPut(definition) { instance }
                    check(earlier === instance) { "the definition built two objects in one scope" }
                }.exceptionOrNull()?.let { key to it.toString() }
            }
            .toMap()
    }

    /**
     * 不經開存檔流程建立一個 scope，來源物件已寫入胡牌後續判定。
     *
     * @param koin 容器。
     * @param id scope ID。
     * @return 新的 scope。
     */
    private fun openScope(koin: Koin, id: String): Scope {
        val source = WorldScopeSource(allocate(DedicatedServer::class.java))
        source.completeWinRoundContinuation(
            resolution = WinRoundContinuationChain.of(registry = koin.get<WinRoundContinuationResolverRegistry>(), additional = emptyList()),
        )
        // 開存檔流程在建立服務之前一定提供這次存檔的停止時限。
        source.prepare(WorldStopTimings::class, UNLIMITED_STOP_TIMINGS)
        return koin.createScope<WorldScope>(scopeId = id, source = source)
    }

    /**
     * 列出容器中仍保留的存檔 scope。
     *
     * @param koin 容器。
     * @return 存檔 scope 的 ID。
     */
    @OptIn(KoinInternalApi::class)
    private fun worldScopeIds(koin: Koin): List<String> {
        // Koin 不公開保留中的 scope 清單，以它內部的欄位讀取。
        @Suppress("UNCHECKED_CAST")
        val scopes = ScopeRegistry::class.java.getDeclaredField("_scopes").apply { isAccessible = true }.get(koin.scopeRegistry) as Map<String, Scope>
        return scopes.values.filter { it.scopeQualifier == TypeQualifier(WorldScope::class) }.map { it.id }
    }

    /**
     * 取得開存檔流程為這次開啟建立的 scope。
     *
     * @param koin 容器。
     * @param runtime 這次開啟的執行環境。
     * @return 它的 scope。
     */
    private fun worldScope(koin: Koin, runtime: WorldRuntime): Scope = checkNotNull(koin.getScopeOrNull(checkNotNull(runtime.resources.scopeId)))

    /** @return 以正式伺服器模組啟動的 Koin。胡牌後續的擴充登記已凍結，與本體初始化完成擴充登記後的狀態相同。 */
    protected fun startProduction(): Koin = startKoin {
        allowOverride(false)
        modules(serverModule())
    }.koin.also { it.get<WinRoundContinuationResolverRegistry>().freeze() }

    /**
     * 讓伺服器類別可以初始化。預設執行原版的初始化。
     *
     * - Forge 的原版初始化需要載入器的事件系統，測試中無法執行；不初始化也能配置這些測試用到的伺服器物件，所以 Forge 覆寫成不做事。
     * - NeoForge 的初始化會讀取載入器的模組清單，所以 NeoForge 先放一份空的清單再初始化。
     */
    protected open fun bootstrapMinecraft() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    /**
     * 配置一個不執行建構子的物件。這些測試只轉交它、不使用它。
     *
     * @param T 物件型別。
     * @param type 物件類別。
     * @return 空的物件。
     */
    protected fun <T> allocate(type: Class<T>): T {
        bootstrapMinecraft()
        return type.cast(unsafe().allocateInstance(type))
    }

    /** @return JDK 內部用來略過建構子配置物件的工具。 */
    private fun unsafe(): Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

    /**
     * 寫入略過建構子配置的物件的欄位。
     *
     * @param target 物件。
     * @param owner 宣告欄位的類別。
     * @param name 欄位名稱。
     * @param value 欄位值。
     */
    protected fun put(target: Any, owner: Class<*>, name: String, value: Any) {
        val unsafe = unsafe()
        @Suppress("DEPRECATION") // 測試以 JDK 內部工具寫入略過建構子的物件，沒有其他方式。
        unsafe.putObject(target, unsafe.objectFieldOffset(owner.getDeclaredField(name)), value)
    }

    /**
     * 配置一個工作佇列由測試控制的伺服器：排到伺服器執行緒的工作放進 [queue]，由測試決定何時執行。
     *
     * @param queue 伺服器的工作佇列。
     * @return 伺服器。
     */
    protected fun schedulingServer(queue: Queue<Runnable>): MinecraftServer {
        val server = allocate(DedicatedServer::class.java)
        put(server, BlockableEventLoop::class.java, "pendingRunnables", queue)
        return server
    }

    /**
     * 配置一個屬於 [server] 的玩家，只有識別碼。
     *
     * @param id 玩家識別碼。
     * @param server 玩家所在的伺服器。
     * @return 玩家。
     */
    protected fun player(id: Uuid, server: MinecraftServer): ServerPlayer {
        val player = allocate(ServerPlayer::class.java)
        put(player, Entity::class.java, "uuid", id.toJavaUuid())
        put(player, ServerPlayer::class.java, "server", server)
        return player
    }

    /**
     * 給 [server] 一個空的玩家表，並回傳它的 UUID 對照表，測試可以直接放入目前的玩家。
     *
     * @param server 伺服器。
     * @return 玩家表的 UUID 對照表。
     */
    protected fun playerTable(server: MinecraftServer): MutableMap<UUID, ServerPlayer> {
        val table = HashMap<UUID, ServerPlayer>()
        val playerList = allocate(DedicatedPlayerList::class.java)
        put(playerList, PlayerList::class.java, "playersByUUID", table)
        put(server, MinecraftServer::class.java, "playerList", playerList)
        return table
    }

    /**
     * 建立 [player] 的遊玩連線處理器，並把它設為玩家目前的連線。
     *
     * @param player 玩家。
     * @return 連線處理器。
     */
    protected fun listener(player: ServerPlayer): ServerGamePacketListenerImpl {
        val listener = allocate(ServerGamePacketListenerImpl::class.java)
        put(listener, ServerGamePacketListenerImpl::class.java, "player", player)
        put(player, ServerPlayer::class.java, "connection", listener)
        return listener
    }

    /** 記錄頻道宣告與接收器註冊的收送方式；不送出封包。 */
    protected class RecordingPacketTransport : PacketTransport {
        /** 以頻道識別碼為鍵的接收器。 */
        private val receivers = mutableMapOf<ResourceLocation, (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 這個測試替身不支援送出伺服器封包，呼叫時立即丟錯。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf): Nothing = error("Not used in these tests")

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
            check(receivers.put(channelId, receiver) == null) { "$channelId registered more than one receiver" }
        }

        /**
         * 取得頻道註冊的接收器。
         *
         * @param channel 頻道。
         * @return 接收器。
         */
        fun receiver(channel: C2SChannel<*>): (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit = receivers.getValue(channel.channelId)
    }

    /** 開發工具的世界掛鉤；[failIn] 指定的那一段丟例外。 */
    private class FailingDevelopmentTool : MahjongCraftDevelopmentEntrypoint {
        /** 組裝的兩段。 */
        enum class Phase {
            /** 第一段。 */
            PREPARE,

            /** 第二段。 */
            INITIALIZE,
        }

        /** 下一次組裝要失敗的那一段。不失敗時為 null。 */
        var failIn: Phase? = null

        /** 最近一次第二段收到的執行環境。 */
        var initialized: WorldRuntime? = null

        override fun koinModules(): List<Module> = emptyList()

        override fun initialize(koin: Koin, events: ServerEvents) = Unit

        override fun prepareWorld(preparation: DevelopmentWorldPreparation): DevelopmentWorldHook {
            check(failIn != Phase.PREPARE) { "Injected PREPARE failure" }
            return DevelopmentWorldHook { runtime, _ ->
                initialized = runtime
                check(failIn != Phase.INITIALIZE) { "Injected INITIALIZE failure" }
            }
        }
    }

    /**
     * 準備存檔時提供停止時限的開發工具。
     *
     * @property timings 下一次準備時提供的時限；為 null 時不提供。
     */
    private class StopTimingsDevelopmentTool(var timings: WorldStopTimings?) : MahjongCraftDevelopmentEntrypoint {
        override fun koinModules(): List<Module> = emptyList()

        override fun initialize(koin: Koin, events: ServerEvents) = Unit

        override fun prepareWorld(preparation: DevelopmentWorldPreparation): DevelopmentWorldHook {
            timings?.let { preparation.provide(it) }
            return DevelopmentWorldHook { _, _ -> }
        }
    }

    /**
     * 組裝時登記一個停止柵欄、一個一般與一個最後關服步驟的開發工具，記下執行當下的執行緒、伺服器綁定、存檔協程範圍與權威寫入。
     *
     * @property provided 準備存檔時提供的停止時限；為 null 時不提供。
     */
    private class StopStepDevelopmentTool(private val provided: WorldStopTimings? = null) : MahjongCraftDevelopmentEntrypoint {
        /** 依序記下的觀察。 */
        val observed: MutableList<String> = Collections.synchronizedList(mutableListOf())

        /** 組裝時收到的入口。 */
        var assembly: WorldAssembly? = null

        override fun koinModules(): List<Module> = emptyList()

        override fun initialize(koin: Koin, events: ServerEvents) = Unit

        override fun prepareWorld(preparation: DevelopmentWorldPreparation): DevelopmentWorldHook {
            provided?.let { preparation.provide(it) }
            val serverThread = Thread.currentThread()
            return DevelopmentWorldHook { runtime, assembly ->
                this.assembly = assembly
                runtime.registerStoppingFence("observe the fence") { observed += "fence: admission ${runtime.admission}" }
                val step = StopStep("observe the step") {
                    withContext(Dispatchers.Default) { }
                    observed += "step: ${describe(runtime, serverThread)}"
                }
                assembly.registerStopSteps(
                    steps = listOf(step),
                    finalSteps = listOf(StopStep("observe the final step") { observed += "final: ${describe(runtime, serverThread)}" }),
                )
            }
        }

        /**
         * 描述步驟執行當下的狀態。
         *
         * @param runtime 存檔執行環境。
         * @param serverThread 伺服器主執行緒。
         * @return 描述。
         */
        private fun describe(runtime: WorldRuntime, serverThread: Thread): String {
            val services = runtime.services
            return "server thread ${Thread.currentThread() === serverThread}, bound ${services.serverHolder.current() != null}, " +
                "app scope accepts work ${services.appScope.coroutineContext[Job]?.isActive}, " +
                "authority available ${services.authoritativeStore.isAvailable}"
        }
    }

    /** 記錄註冊到載入器的監聽器，讓測試以方法名稱觸發。 */
    protected class CapturingServerEvents {
        /** 以方法名稱分組的監聽器。 */
        private val listeners = mutableMapOf<String, MutableList<Any>>()

        /** 交給被測物件的載入器事件。 */
        val events: ServerEvents = Proxy.newProxyInstance(
            ServerEvents::class.java.classLoader,
            arrayOf(ServerEvents::class.java),
        ) { _, method, arguments ->
            listeners.getOrPut(method.name) { mutableListOf() } += checkNotNull(arguments).single()
            null
        } as ServerEvents

        /**
         * 以參數呼叫某個事件的全部監聽器。
         *
         * @param name 事件方法名稱。
         * @param arguments 監聽器參數。
         */
        fun fire(name: String, vararg arguments: Any) {
            listeners[name].orEmpty().forEach { listener ->
                listener::class.java.methods.first { it.name == "invoke" && it.parameterCount == arguments.size }
                    .apply { isAccessible = true }
                    .invoke(listener, *arguments)
            }
        }
    }

    /** 只屬於每次開啟存檔的型別與測試用的停止時限。 */
    private companion object {
        /** [WorldStopTimings] 的每一段等待都不限時的停止時限：機器多慢都不會讓預期完成的等待逾時。 */
        val UNLIMITED_STOP_TIMINGS = unlimitedStopTimings()

        /** 預期會逾時的等待使用的上限。擋住它的工作在停止之後才放行，所以逾時與機器速度無關，長度只影響測試時間。 */
        val EXPIRING_WAIT: Duration = 100.milliseconds

        /**
         * 建立只有指定的等待有上限、其他等待都不限時的停止時限。
         *
         * @param applicationShutdown 等待應用作用域的工作自行結束的上限。
         * @param applicationCancellationGrace 要求取消應用作用域的工作之後，再等它們結束的上限。
         * @param permitRevoke 結束權威寫入時等待進行中發布許可的上限。
         * @return 停止時限。
         */
        fun unlimitedStopTimings(
            applicationShutdown: Duration = Duration.INFINITE,
            applicationCancellationGrace: Duration = Duration.INFINITE,
            permitRevoke: Duration = Duration.INFINITE,
        ): WorldStopTimings = WorldStopTimings(
            applicationShutdown = applicationShutdown,
            applicationCancellationGrace = applicationCancellationGrace,
            ordinaryGroup = Duration.INFINITE,
            historyGroup = Duration.INFINITE,
            statisticsGroup = Duration.INFINITE,
            presentationGroup = Duration.INFINITE,
            finalStep = Duration.INFINITE,
            runnerCancellationGrace = Duration.INFINITE,
            venueDrain = Duration.INFINITE,
            permitRevoke = permitRevoke,
            decisionTimerSettlement = Duration.INFINITE,
            decisionTimerCancellationGrace = Duration.INFINITE,
            historyFinalWrite = Duration.INFINITE,
        )

        /** 在根層必須無法解析的存檔服務，含介面別名。 */
        val WORLD_ONLY_TYPES: List<KClass<*>> = listOf(
            WorldEntryServices::class,
            AuthoritativeStateStore::class,
            GameRepository::class,
            ServerSession::class,
            ServerSessionAuthority::class,
            MinecraftServerConfigState::class,
            TableLocationRegistry::class,
            MonotonicClock::class,
            AppCoroutineScope::class,
            ServerHolder::class,
            HistoryOutboxWriter::class,
            CommittedFactsDispatcher::class,
            MatchStatisticsService::class,
            TableEndListeners::class,
            TablePresentationHolds::class,
            WinCelebrationRequestAdjusters::class,
            MinecraftServer::class,
        )
    }
}
