package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.platform.WinRoundContinuationChain
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.MahjongCraftDevelopmentEntrypoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ServerConfirmedDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerLifecycleAppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner.StopStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.historyRecordingPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.MahjongTileCollisionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationAwareDrain
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryDatabasePath
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataLoadCause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.attachPersistenceState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.classifyDataLoadFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldAssembly
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEventRouter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldFailures
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeAttachmentKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeResources
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.StatisticsDatabasePath
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldPacketRoutes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.hasNoOtherLiveConnection
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.JdbcSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.importMatchStatistics
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import org.koin.core.Koin
import org.koin.core.scope.Scope
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 每次開啟存檔時建立 [WorldRuntime]，並登記本體在存檔中的事件、封包處理與開服、關服流程。
 *
 * - [install] 在 mod 初始化時呼叫一次：註冊建立執行環境的回呼、事件路由與封包路由。
 * - 伺服器即將啟動的回呼最先註冊，直接向載入器註冊、不經事件路由：回呼先撤除並清理殘留的執行環境，組裝成功後才發布新的。
 * - 每次開啟建立一個 [WorldScope]；這次存檔的服務都在其中建立，清理時關閉。
 *
 * @property koin 本體的 Koin 容器。
 * @property developmentTools 開發環境找到的開發工具。正式環境為空。
 * @property stopTimings 停止世界時各段等待的預設時限。開發工具在準備存檔時提供 [WorldStopTimings] 時，那次存檔改用它。
 * @property beforePublish 發布前呼叫，只供測試在發布前放入競爭者。
 */
@MahjongCraftPlatformApi
class WorldRuntimeLifecycle(
    private val koin: Koin,
    private val developmentTools: List<MahjongCraftDevelopmentEntrypoint>,
    private val stopTimings: WorldStopTimings = WorldStopTimings(),
    private val beforePublish: (WorldRuntime) -> Unit = {},
) {
    /** 存檔生命週期的記錄器。 */
    private val logger = mahjongCraftLogger(WorldRuntimeLifecycle::class)

    /** 保存目前執行環境的 [WorldRuntimeHolder]。 */
    private val holder: WorldRuntimeHolder = koin.get()

    /**
     * 向載入器註冊建立執行環境的回呼、事件路由、封包路由、需要伺服器確認的實體在停止追蹤時的確認重設（[ServerConfirmedDisplay]），
     * 並設定受管理實體判斷擁有者時讀取的存檔狀態來源（[ManagedEntityOwnership]）。
     *
     * @param events 載入器的伺服器事件。
     */
    fun install(events: ServerEvents) {
        events.onServerAboutToStart(::open)
        koin.get<WorldEventRouter>().install(events)
        ServerConfirmedDisplay.installTrackingReset(events)
        WorldPacketRoutes.install(koin.get<NetworkJson>(), holder)
        ManagedEntityOwnership.attach { server -> holder.find(server, WorldEntryKind.BUSINESS)?.services?.let(::ServicesManagedEntityWorld) }
    }

    /**
     * 為即將啟動的伺服器建立這個存檔的 [WorldRuntime]。
     *
     * - 發布中的執行環境已屬於這個伺服器時，拒絕重複開啟並記錄錯誤。
     * - 發布槽還留有其他伺服器的執行環境時，先撤除並清理它；清理失敗只記錄，新的開啟照常繼續。
     * - 組裝順序：建立 scope、登記協程 scope 的補償、開發工具的第一段、決定這次存檔的停止時限、組成胡牌後續判定、建立服務（牌譜寫入器
     *   讀取已決定的停止時限）、登記世界事件與封包、開發工具的第二段、發布。
     * - 全部組裝成功後才發布；scope 建立後組裝或發布失敗時，釋放這次的資源並重新拋出原始例外，清理的例外為它的 suppressed。
     * - 已建立執行環境之後的失敗以 [WorldRuntime.close] 清理，准入因此轉為 [WorldAdmission.CLEANED]；建立之前的失敗直接釋放資源。
     *
     * @param server 即將啟動的伺服器。
     */
    fun open(server: MinecraftServer) {
        holder.currentForOpening()?.let { stale ->
            if (stale.server === server) {
                logger.error("Ignored a second world opening for the same server {}", server)
                return
            }
            logger.warn("Discarded a world runtime that never received its stopped event (server {})", stale.server)
            val failures = WorldFailures()
            stale.close(holder, failures)
            failures.all.forEach { logger.error("Cleaning up the discarded world runtime failed", it) }
        }
        val source = WorldScopeSource(server)
        val scope = koin.createScope<WorldScope>(scopeId = "world-${UUID.randomUUID()}", source = source)
        val resources = WorldRuntimeResources(koin = koin, scope = scope)
        var created: WorldRuntime? = null
        try {
            assemble(server = server, source = source, scope = scope, resources = resources) { created = it }
        } catch (failure: Throwable) {
            val failures = WorldFailures()
            failures.add(failure)
            created?.close(holder, failures) ?: resources.release(removedFromHolder = false, failures = failures)
            failures.throwIfAny()
        }
    }

    /**
     * 組裝並發布這次開啟的執行環境。
     *
     * @param server 即將啟動的伺服器。
     * @param source 這次開啟的 scope 來源物件。
     * @param scope 這次開啟的 Koin scope。
     * @param resources 這次開啟的清理資源。
     * @param onCreated 建立執行環境後立即呼叫，讓失敗時的清理改走執行環境的關閉。
     */
    private fun assemble(
        server: MinecraftServer,
        source: WorldScopeSource,
        scope: Scope,
        resources: WorldRuntimeResources,
        onCreated: (WorldRuntime) -> Unit,
    ) {
        val appScope = scope.get<ServerLifecycleAppCoroutineScope>()
        resources.registerCompensation("cancel application scope") { appScope.cancel() }
        val backgroundScope = scope.get<SessionBackgroundScope>()
        resources.registerCompensation("cancel background scope") { backgroundScope.cancel() }
        val preparation = DevelopmentWorldPreparationCollector(source)
        val hooks = try {
            developmentTools.map { it.prepareWorld(preparation) }
        } finally {
            preparation.close()
        }
        // 這次存檔的停止時限：開發工具沒有提供時用預設值。牌譜寫入器與停止流程讀同一份。
        val timings = source.preparedOrNull(WorldStopTimings::class) ?: stopTimings.also { source.prepare(WorldStopTimings::class, it) }
        source.completeWinRoundContinuation(
            resolution = WinRoundContinuationChain.of(registry = koin.get<WinRoundContinuationResolverRegistry>(), additional = preparation.collected),
        )
        val services = scope.get<WorldEntryServices>()
        registerServiceCompensations(services, resources)
        val presentationQueue = services.presentationQueue
        resources.registerFence("retire presentation queue") { presentationQueue.dispose(clearSession = false) }
        resources.registerCompensation("retire presentation queue") { presentationQueue.dispose(clearSession = false) }
        resources.registerFence("close presentation busy registry") { services.presentationBusyTracker.close() }
        // 漏收停止事件的執行環境直接關閉時不經停止流程，這道柵欄仍擋下權威寫入並凍結保存容器；不等待、不通知訂閱者，
        // 在補償（含牌譜寫入器）之前執行。先擋下寫入再中止場地寫入：被拒絕的排隊寫入可能直接在這條執行緒上恢復，那時已無法寫入。
        resources.registerFence("fence authority") {
            services.statePersistence.fenceWithoutWaiting()
            services.authoritativeStore.abortVenueWrites()
        }
        val runtime = WorldRuntime(server = server, services = services, resources = resources)
        runtime.attach(STOP_TIMINGS, timings)
        // 第一次進入停止時、停止對外可見之前，關閉新工作的准入：之後才開始的權威工作不會在計時器結算之後寫入。
        // 已經開始的工作由停止流程等待。
        runtime.registerStoppingFence("close application admission") { appScope.closeAdmission() }
        runtime.registerStoppingFence("close automatic advance") { services.advanceManager.close() }
        onCreated(runtime)
        registerWorldEvents(runtime)
        registerWorldPackets(runtime)
        val assembly = WorldAssembly(scope = scope, stopSteps = runtime.stopSteps)
        try {
            hooks.forEach { it.initialize(runtime, assembly) }
        } finally {
            assembly.close()
        }
        source.completeAssembly()
        source.bindRuntime(runtime)
        beforePublish(runtime)
        holder.publish(runtime)
    }

    /**
     * 登記服務在開服時才取得、清理時必須釋放的東西。每一項都可從任何執行緒呼叫，只做失效、取消與解除，正常停止已處理過時不重複動作。
     *
     * - 事件交付：撤銷這次的交付 session 與它安裝的事件情境綁定，之後不再發布 session。
     * - 空席查詢：解除這次安裝的查詢，之後不再安裝。
     * - 牌譜寫入器：使 session 失效、取消背景工作並要求關閉資料庫，之後不再開始或發布 session。
     * - 對局數據：停止寫入並要求關閉資料庫，之後不再接上。
     *
     * @param services 這個存檔的伺服器端服務。
     * @param resources 這次開啟的清理資源。
     */
    private fun registerServiceCompensations(services: WorldEntryServices, resources: WorldRuntimeResources) {
        resources.registerCompensation("retire committed facts dispatch") { services.committedFactsDispatcher.retire() }
        resources.registerCompensation("retire room query") { services.seatedParticipants.retire() }
        resources.registerCompensation("retire history writer") { services.historyWriter.retire() }
        resources.registerCompensation("retire match data totals") { services.statisticsTotals.retire() }
        resources.registerCompensation("retire match statistics") { services.matchStatistics.retire() }
    }

    /**
     * 在存檔登記本體的世界事件。開發工具的世界掛鉤在這之後執行。
     *
     * @param runtime 正在組裝的存檔執行環境。
     */
    private fun registerWorldEvents(runtime: WorldRuntime) {
        val services = runtime.services
        val worldEvents = runtime.events
        services.characterSnapshots.registerEvents(worldEvents)
        services.aiCharacters.registerEvents(worldEvents)
        services.participantPresence.registerEvents(worldEvents)
        services.seatedParticipants.registerEvents(worldEvents)
        services.aiSeatPlacement.registerEvents(worldEvents)
        services.tableLifecycle.registerEvents(worldEvents)
        services.tableLocationValidation.registerEvents(worldEvents)
        services.tableSources.registerEvents(worldEvents)
        services.tablePropRefresh.registerEvents(worldEvents)
        services.tableSpaceObstruction.registerEvents(worldEvents)
        services.lobbyInfoLifecycle.registerEvents(worldEvents)
        services.simulationTicks.registerEvents(worldEvents)
        services.tickClock.registerEvents(services.simulationTicks)
        // 各桌的決策處理在遊戲時間前進之後執行。
        services.decisionTimerScheduler.registerEvents(events = worldEvents, simulationTicks = services.simulationTicks)
        services.serverLoopTicks.registerEvents(worldEvents)
        services.tickWaiter.registerEvents(worldEvents)
        worldEvents.onServerTickEnd { server -> services.presentationQueue.onTickEnd(server) }
        services.winCelebrationEffects.registerEvents(worldEvents)
        services.tileCollisionService.registerEvents(worldEvents)
        services.loadedManagedEntities.registerEvents(worldEvents)
        services.presentationBusySources.registerEvents(worldEvents)
        services.observerReplication.registerEvents(worldEvents)
        worldEvents.onServerStarted { server -> startWorld(runtime, server) }
        worldEvents.onServerStopping { stopWorld(runtime) }
        registerPlayerConnectionEvents(services, worldEvents)
        services.historyQueries.register(worldEvents, runtime.packets)
        services.statisticsQueries.register(worldEvents, runtime.packets)
        services.statisticsTotals.registerEvents(worldEvents)
        services.configRequests.register(runtime.packets)
    }

    /**
     * 在 started 載入存檔的設定與權威狀態，並開始各服務的 session。
     *
     * - 權威狀態可用時才接上牌桌位置索引、牌譜寫入器與對局數據；後兩者接不上時記錄資料問題並繼續啟動。
     * - 房間與對局無法讀取時不中斷啟動：世界照常進入，權威狀態拒絕寫入，依賴它的服務本次不啟動。
     * - 權威狀態接上成功後，在執行環境記下這次開啟的權威資料已成功載入（停止期間的清理據此判斷，見 [WorldRuntime.authorityLoaded]）。
     * - 場地寫入在接上的過程中都在初始化階段，只有還原與接上本身能寫入。接上成功才開放一般寫入；接不上、失敗或被取消時關閉，
     *   排隊中的寫入一律失敗，並結束權威寫入（[retireAuthority]）：世界照常進入，權威狀態讀到空狀態、之後的寫入一律失敗。
     *
     * @param runtime 這次開啟的執行環境。
     * @param server 啟動完成的伺服器。
     */
    private fun startWorld(runtime: WorldRuntime, server: MinecraftServer) {
        val services = runtime.services
        val timings = runtime.stopTimings()
        val statePersistence = services.statePersistence
        services.dataStatus.clear()
        val store = services.authoritativeStore
        val mahjongAvailable = try {
            initializeServerConfig(services.configManager, services.tileCollisionService, server)
            runBlocking {
                store.initializeVenueWrites {
                    statePersistence.attachOrDisable(server, timings.permitRevoke) && attachSessionStorage(services, server, timings.permitRevoke)
                }
            }.also { available ->
                if (available) {
                    store.openVenueWrites()
                    store.setVenueAvailability(services.tableSourceRegistry)
                }
            }
        } catch (failure: Throwable) {
            // 接上路徑失敗時已經結束權威寫入；這裡也涵蓋設定載入、取消與接上之後的失敗，重複結束沒有作用。結束本身的失敗附在原始例外上。
            runCatching { withWaitThread { waits -> retireAuthority(services, waitDispatcher = waits, permitRevoke = timings.permitRevoke) } }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        if (!mahjongAvailable) withWaitThread { waits -> retireAuthority(services, waitDispatcher = waits, permitRevoke = timings.permitRevoke) }
        if (mahjongAvailable) runtime.markAuthorityLoaded()
        if (mahjongAvailable) services.tableSources.startSession(server)
        if (mahjongAvailable) services.tableLocationValidation.startSession(server)
        if (mahjongAvailable) services.tablePropRefresh.startSession(server)
        if (mahjongAvailable) services.tableSpaceObstruction.startSession(server)
        if (mahjongAvailable) services.gamePresentationPublisher.startTablePropSession()
        if (mahjongAvailable) services.loadedManagedEntities.startSession(server)
        if (mahjongAvailable) services.presentationBusySources.startSession(server)
        services.serverHolder.set(server)
        services.playerIdentityStore.refresh()
        services.appScope.startSession()
        services.backgroundScope.startSession()
        services.presentationQueue.startSession(server)
        if (mahjongAvailable) {
            services.advanceManager.startSession()
            services.observerReplication.startSession()
            services.committedFactsDispatcher.startSession(server)
            services.lobbyInfoLifecycle.startSession()
            services.aiCharacters.startSession(server)
            services.participantPresence.startSession(server)
            services.seatedParticipants.startSession(server)
            services.statisticsTotals.startSession()
            services.matchStatistics.startImport(scope = services.backgroundScope, enabled = services.configState.updates.map { it.statistics.enabled }) { statistics, evaluator, moduleRegistry ->
                services.historyWriter.importMatchStatistics(statistics, evaluator, moduleRegistry)
            }
            services.warmUp.start(scope = services.backgroundScope, configs = services.selectableRules::openRuleDefaultConfigs)
        }
    }

    /**
     * 權威狀態接上之後，接上牌桌位置索引、牌譜寫入器與對局數據。後兩者接不上時記錄資料問題並繼續。
     *
     * 牌桌位置接不上時先結束權威寫入（撤銷、拆下存檔、退休），再解除其餘接線並清除衍生記憶體：權威狀態不會在之後被當成存檔內容繼續使用。
     *
     * @param services 這次開啟的世界服務。
     * @param server 啟動完成的伺服器。
     * @param permitRevoke 結束權威寫入時等待進行中發布許可的上限。
     * @return 一律為 true；接不上時丟出原本的例外。
     */
    private suspend fun attachSessionStorage(services: WorldEntryServices, server: MinecraftServer, permitRevoke: Duration): Boolean {
        val dataStatus = services.dataStatus
        val historyWriter = services.historyWriter
        val tableLocationPersistence = services.tableLocationPersistence
        attachPersistenceState(
            load = { Unit },
            initialize = {
                services.authoritativeStore.applyHistoryRecordingPolicy(services.configManager.current.historyRecordingPolicy())
                tableLocationPersistence.attach(server)
                services.tableAdoptionPersistence.attach(server)
                if (!historyWriter.attach(JdbcSqliteConnections(HistoryDatabasePath.resolve(server)), world = server)) {
                    dataStatus.report(
                        problem = MahjongDataProblem(
                            source = MahjongDataSource.HISTORY_DATABASE,
                            file = HistoryDatabasePath.displayPath,
                            cause = MahjongDataLoadCause.Unreadable(historyWriter.lastError ?: "unknown"),
                        ),
                    )
                }
                val savedRevisions = services.authoritativeStore.snapshot().games.values.associate { it.matchId to it.decisionRevision }
                services.matchStatistics.attach(JdbcSqliteConnections(StatisticsDatabasePath.resolve(server)), savedRevisions)?.let { failure ->
                    dataStatus.report(
                        problem = MahjongDataProblem(
                            source = MahjongDataSource.STATISTICS_DATABASE,
                            file = StatisticsDatabasePath.displayPath,
                            cause = classifyDataLoadFailure(failure),
                        ),
                    )
                }
            },
            cleanupFailedAttach = {
                // 先結束權威寫入，之後才做可能卡住的解除接線；清理不會寫進存檔。
                withContext(NonCancellable) {
                    services.authoritativeStore.closeVenueWrites()
                    if (!services.statePersistence.retire(permitRevoke)) reportUnrevokedPermits(permitRevoke)
                    historyWriter.detach()
                    services.matchStatistics.detach()
                    tableLocationPersistence.detach()
                    services.tableAdoptionPersistence.detach()
                    services.statePersistence.authority.clearDerivedStateIfDrained()
                }
            },
        )
        return true
    }

    /**
     * 在 stopping 停止存檔的各服務並解除存檔接線，最後清空 ServerHolder。
     *
     * - 新工作的准入在第一次進入停止時已由停止柵欄關閉（應用作用域與自動推進），這裡只等待已經開始的工作。
     * - 同步的停止與解除接線各自執行，前一步失敗不跳過後一步。
     * - 等待中的收尾由 [ServerStopRunner] 執行：
     *   - 步驟丟出取消以外的 [Exception]，或收尾本身仍有效時步驟自己丟出取消，只記錄，同一組後面的步驟照常執行；
     *   - 一組一般步驟逾時時取消並跳過同組剩下的步驟，之後的組照常執行；
     *   - 最後步驟各自計時，前一步逾時也照樣執行下一步。
     * - 同步步驟的失敗與等待本身拋出的例外在全部執行後一次拋出，由事件路由與其他失敗一起平鋪合併；收尾步驟的失敗與逾時只記錄。
     * - 每一步對沒有開始 session 或沒有接上的服務不做事或冪等，因此沒收到 started 的存檔也能安全執行。
     * - 順序：
     *   1. 組裝時附加的一般步驟，再等呈現佇列閒置；主執行緒派送器沒有綁定伺服器時不執行；
     *   2. 同步停止各服務，關閉呈現佇列，取消背景工作；
     *   3. 本體的一般步驟：等應用作用域的工作結束，停止事件，解除牌桌位置，確認工作全部結束時才結算計時器；
     *   4. 沒有確認應用工作全部結束時，立刻關閉並中止場地寫入，不等排空；
     *   5. 牌譜寫入器在權威寫入結束前，以自己的時限做最後寫入並解除接線；沒有寫入的事件留在存檔的待寫佇列，之後開啟時可以再寫；
     *   6. 寫完對局數據並關閉資料庫，自己的時限；
     *   7. 等已認領的呈現工作結算，處置佇列並清除呈現狀態；
     *   8. 關閉場地寫入並等待排空（第 4 步已中止時略過）；
     *   9. 不論前面的步驟逾時、失敗或伺服器是否綁定，都結束權威寫入（[retireAuthority]）；
     *   10. 組裝時附加的最後步驟，只做清理：這時權威寫入已經結束，它們的寫入一律失敗；
     *   11. 每一項確認都成立時清除衍生狀態，最後釋放牌譜寫入器。
     *
     * @param runtime 要停止的存檔執行環境。
     */
    private fun stopWorld(runtime: WorldRuntime) {
        // 等待工作結束、結算計時器與等場地寫入排空都以現實時間計時，在只用來等待的專屬執行緒上：主執行緒的計時跟著不再前進的
        // 遊戲 tick；共用執行緒池可能被卡住的工作佔滿，時限就無法接續。
        withWaitThread { stopWaits -> stopWorld(runtime, stopWaits) }
    }

    /**
     * 以只用來等待的專屬執行緒執行 [block]，結束後關閉它。
     *
     * @param block 使用這條執行緒的步驟。
     */
    private inline fun withWaitThread(block: (CoroutineDispatcher) -> Unit) {
        val waits = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, STOP_WAIT_THREAD_NAME).apply { isDaemon = true } }
            .asCoroutineDispatcher()
        try {
            block(waits)
        } finally {
            waits.close()
        }
    }

    /**
     * [stopWorld] 的步驟。
     *
     * @param runtime 要停止的存檔執行環境。
     * @param stopWaits 只用來等待的專屬執行緒。
     */
    private fun stopWorld(runtime: WorldRuntime, stopWaits: CoroutineDispatcher) {
        val services = runtime.services
        val timings = runtime.stopTimings()
        val serverThread = services.dispatchers.main
        val presentationQueue = services.presentationQueue
        val stopRunner = ServerStopRunner(
            mainDispatcher = serverThread,
            drain = PresentationAwareDrain(serverThread, presentationQueue),
            cancellationGrace = timings.runnerCancellationGrace,
        )
        val historyWriter = services.historyWriter
        val store = services.authoritativeStore
        val failures = WorldFailures()
        val serverBound = services.serverHolder.current() != null
        val extensionFinalSteps = if (serverBound) runtime.stopSteps.final else emptyList()
        // 只有關閉場地寫入那一步親自確認排空才設定；那一步逾時、被取消、還沒恢復或被略過都不算，之後不清除衍生狀態。
        val venueWritesDrained = AtomicBoolean(false)
        val stopProgress = SessionStopProgress(waitDispatcher = stopWaits)
        if (serverBound) {
            failures.attempt {
                stopRunner.runReporting(
                    steps = runtime.stopSteps.ordinary + StopStep("drain presentation queue") { presentationQueue.awaitIdle() },
                    timeout = timings.ordinaryGroup,
                    onWaitFailure = failures::add,
                )
            }
        }
        // 呈現佇列排空之後、任何清除之前，固定存檔時的桌面紀錄；之後的最後存檔寫出這份內容。
        if (serverBound) failures.attempt { services.serverHolder.current()?.let(services.tableAdoptionPersistence::freeze) }
        failures.attempt { services.characterSnapshots.clear() }
        failures.attempt { services.seatedParticipants.stopSession() }
        failures.attempt { services.participantPresence.stopSession() }
        failures.attempt { services.aiCharacters.stopSession() }
        failures.attempt { services.tableLocationValidation.stopSession() }
        failures.attempt { services.tablePropRefresh.stopSession() }
        failures.attempt { services.tableSpaceObstruction.stopSession() }
        // 呈現佇列先關閉：不再接受加入，排隊中的項目改為結算，已認領的工作被取消，之後由收尾等待結算。
        failures.attempt { presentationQueue.close() }
        // 直接捨棄不需要等待的背景工作（狀態訂閱、呈現、斷線倒數、歷史查詢）。
        failures.attempt { services.backgroundScope.cancel() }
        // 收尾以主執行緒協程執行，等待期間主執行緒持續處理排入的工作：在途協程能完成，被取消的協程也能
        // 回到主執行緒釋放持有的鎖。超過時限時記錄停在哪一步並繼續關服。
        failures.attempt {
            stopRunner.runReporting(
                onWaitFailure = failures::add,
                timeout = timings.ordinaryGroup,
                steps = listOf(
                    // 應用作用域的工作必須先結束：已開始的權威工作（例如等鎖中的摸牌或反應結果）完成後，
                    // 才結算計時器，之後才結束權威寫入，避免該次權威狀態變更在中途被取消而遺失。
                    // 各步驟共用時限，逾時時跳過後面的一般步驟；權威寫入在這組步驟之外另外結束。
                    StopStep("shutdown application scope") {
                        stopProgress.shutdownApplicationWork(
                            scope = services.appScope,
                            admissionClosed = !runtime.stoppingFenceFailed,
                            timeout = timings.applicationShutdown,
                            cancellationGrace = timings.applicationCancellationGrace,
                        )
                    },
                    StopStep("stop observer replication") { services.observerReplication.stopSession() },
                    StopStep("stop committed facts dispatch") { services.committedFactsDispatcher.stopSession() },
                    StopStep("stop match data totals") { services.statisticsTotals.retire() },
                    // 已開始的權威工作結束並停止事件接收後，才清除事件投影使用的位置索引。
                    StopStep("detach table locations") {
                        services.tableLocationPersistence.detach()
                        services.tableAdoptionPersistence.detach()
                    },
                    StopStep("stop lobby info") { services.lobbyInfoLifecycle.stopSession() },
                    // 每一場的結算在 I/O 執行緒上，不在停止流程所在的主執行緒。
                    StopStep("settle decision timers") {
                        stopProgress.settleTimers {
                            services.decisionTimerManager.settleAll(
                                perVenueTimeout = timings.decisionTimerSettlement,
                                cancellationGrace = timings.decisionTimerCancellationGrace,
                                venueContext = services.dispatchers.io,
                            )
                        }
                    },
                ),
            )
        }
        // 桌子來源在計時結算之後才清除：結算寫回仍以桌子在場判斷是否可寫。
        failures.attempt { services.tableSources.stopSession() }
        // 沒有確認應用工作全部結束時，不讓之後的步驟繼續寫入場地：立刻關閉並中止，不等排空。
        val applicationWorkQuiescent = stopProgress.isApplicationWorkQuiescent
        if (!applicationWorkQuiescent) failures.attempt { abortVenueWrites(store) }
        // 權威寫入結束前的最後寫入，自己一組、自己的時限：前一組逾時也一定執行，全域的牌譜確認這時仍能寫入存檔。
        failures.attempt {
            stopRunner.runReporting(
                onWaitFailure = failures::add,
                timeout = timings.historyGroup,
                steps = listOf(StopStep("detach history writer") { detachHistoryWriter(historyWriter) }),
            )
        }
        // 提交事實的分派已停止，寫完已經收下的內容。自己一組、自己的時限，卡住時不影響權威狀態的收尾。
        failures.attempt {
            stopRunner.runReporting(
                onWaitFailure = failures::add,
                timeout = timings.statisticsGroup,
                steps = listOf(StopStep("detach match statistics") { services.matchStatistics.detach() }),
            )
        }
        // 呈現佇列已關閉，只等已認領的工作結算。自己一組、自己的時限，卡住時不影響權威狀態的收尾。
        failures.attempt {
            stopRunner.runReporting(
                onWaitFailure = failures::add,
                timeout = timings.presentationGroup,
                steps = listOf(StopStep("settle presentation queue") { presentationQueue.awaitClaimedSettled() }),
            )
        }
        // 前一組逾時也一定執行：退休佇列並清除呈現狀態，與發布已處置在同一個處置交易內。
        failures.attempt { presentationQueue.dispose(clearSession = true) }
        failures.attempt { services.presentationBusyTracker.close() }
        if (applicationWorkQuiescent) {
            failures.attempt {
                stopRunner.runReporting(
                    onWaitFailure = failures::add,
                    steps = emptyList(),
                    // 前面的步驟逾時也一定執行，而且有自己的時限：同一程序之後開啟的世界需要重新接上存檔。
                    finalSteps = listOf(StopStep("close venue writes") { if (closeVenueWrites(store, stopWaits, timings.venueDrain)) venueWritesDrained.set(true) }),
                    finalTimeout = timings.finalStep,
                )
            }
        }
        // 不經步驟執行器：前面的步驟失敗或被取消也一定執行。權威存檔不依賴牌譜資料庫，在釋放牌譜寫入器之前結束，
        // 牌譜寫入器即使卡在資料庫 I/O 也不影響它。
        failures.attempt { if (retireAuthority(services, waitDispatcher = stopWaits, permitRevoke = timings.permitRevoke)) stopProgress.markAuthorityRetired() }
        failures.attempt {
            stopRunner.runReporting(
                onWaitFailure = failures::add,
                steps = emptyList(),
                finalSteps = extensionFinalSteps + listOf(
                    StopStep("clear session state") { if (stopProgress.canClearInPlace(venueWritesDrained.get())) clearSessionStateIfDrained(services) },
                    StopStep("release history writer") { historyWriter.releaseSession() },
                ),
                finalTimeout = timings.finalStep,
            )
        }
        failures.attempt { services.configManager.detach() }
        failures.attempt { services.serverHolder.clear() }
        failures.attempt { services.playerIdentityStore.refresh() }
        failures.attempt { services.dataStatus.clear() }
        failures.throwGroupIfAny()
    }

    /**
     * 牌譜寫入器做最後寫入並解除接線。最後寫入沒有在時限內正常結束時記錄；沒有寫入的事件留在權威存檔的待寫佇列，之後開啟時可以再寫。
     *
     * @param historyWriter 這個世界的牌譜寫入器。
     */
    private suspend fun detachHistoryWriter(historyWriter: HistoryOutboxWriter) {
        if (!historyWriter.detach()) {
            logger.warn("History writer final flush did not complete; pending events stay in the authoritative save and can be written in a later session")
        }
    }

    /**
     * 沒有確認應用工作全部結束時，立刻關閉並中止場地寫入：排隊中的寫入一律失敗，不再等持有中的寫入。之後不清除衍生狀態。
     *
     * @param store 這個世界的權威狀態。
     */
    private fun abortVenueWrites(store: AuthoritativeStateStore) {
        store.closeVenueWrites()
        store.abortVenueWrites()
        logger.error("Application work was not confirmed finished; venue writes are aborted without waiting and session state is discarded with the world scope")
    }

    /**
     * 停止接受場地寫入，並有上限地等待已開始的寫入結束。
     *
     * - 等待以現實時間計時，不依賴停止期間不再前進的遊戲 tick。
     * - 沒有確認排空時（逾時、或這一步被停止流程取消）中止：之後不清除衍生狀態，隨世界作用域丟棄。
     *
     * @param store 這個世界的權威狀態。
     * @param dispatcher 以現實時間計時等待的調度器。
     * @param venueDrain 等待已開始的寫入結束的上限。
     * @return 這一步確認排空時為 true。
     */
    private suspend fun closeVenueWrites(store: AuthoritativeStateStore, dispatcher: CoroutineDispatcher, venueDrain: Duration): Boolean {
        store.closeVenueWrites()
        var drained = false
        try {
            drained = withContext(dispatcher) { store.awaitVenueWritesDrained(venueDrain) }
        } finally {
            if (!drained) {
                store.abortVenueWrites()
                logger.error("Venue writes were not confirmed drained within {}; session state is discarded with the world scope instead of cleared", venueDrain)
            }
        }
        return drained
    }

    /**
     * 結束這個執行階段的權威寫入，依序：
     * 1. 關閉場地寫入；還沒確認排空時中止。
     * 2. 撤銷寫入租約，有上限地等待進行中的發布許可；逾時時回報可能遺失的存檔。
     * 3. 拆下存檔接線並凍結保存容器。
     * 4. 讓權威狀態退休。
     *
     * 不取權威交易鎖，可重複呼叫。等待在 [waitDispatcher] 上以現實時間計時；退休也從那裡呼叫，伺服器執行緒上的訂閱者經派送恢復。
     * 等待在開始之前或途中被中斷時，改在呼叫端執行緒不等待地做第 2、3 步，不退休：權威狀態讀取照舊，寫入一律失敗。
     *
     * @param services 這次開啟的世界服務。
     * @param waitDispatcher 等待與退休使用的調度器，不是伺服器執行緒。
     * @param permitRevoke 等待進行中發布許可的上限。
     * @return 每一個發布許可都在時限內撤銷、權威狀態已退休時為 true。
     */
    private fun retireAuthority(services: WorldEntryServices, waitDispatcher: CoroutineDispatcher, permitRevoke: Duration): Boolean {
        val store = services.authoritativeStore
        val persistence = services.statePersistence
        store.closeVenueWrites()
        if (!store.venueWritesClosedAndDrained) store.abortVenueWrites()
        var revoked: Boolean? = null
        try {
            revoked = runBlocking(waitDispatcher) { persistence.retire(permitRevoke) }
        } finally {
            // 等待在開始之前或途中被中斷時，在這條執行緒上擋下寫入並凍結保存容器；不在這裡退休，避免在伺服器執行緒上直接通知訂閱者。
            persistence.fenceWithoutWaiting()
            when (revoked) {
                true -> Unit
                false -> reportUnrevokedPermits(permitRevoke)
                null -> logger.error("Waiting for authoritative publish permits was interrupted; writes are fenced and the save frozen, but a change in flight may be missing from the world save")
            }
        }
        return revoked == true
    }

    /**
     * 回報撤銷時仍有發布許可沒有結束：之後才醒來的寫入碰上已凍結的保存容器，那次變更可能沒有存進世界。
     *
     * @param permitRevoke 等待發布許可的上限。
     */
    private fun reportUnrevokedPermits(permitRevoke: Duration) {
        logger.error("Authoritative publish permits were still in flight after {}; a change may be missing from the world save", permitRevoke)
    }

    /** @return 組裝時決定的這次存檔的停止時限。 */
    private fun WorldRuntime.stopTimings(): WorldStopTimings = checkNotNull(attachment(STOP_TIMINGS)) { "The stop timings of this world were not attached" }

    /**
     * 結束權威寫入之後呼叫：場地寫入仍是已關閉並排空時清除衍生的 session 狀態；否則不清除，隨世界作用域丟棄。
     *
     * @param services 這次開啟的世界服務。
     */
    private suspend fun clearSessionStateIfDrained(services: WorldEntryServices) {
        services.statePersistence.authority.clearDerivedStateIfDrained()
    }

    /**
     * 在存檔登記本體的封包處理。
     *
     * @param runtime 正在組裝的存檔執行環境。
     */
    private fun registerWorldPackets(runtime: WorldRuntime) {
        val services = runtime.services
        val packets = runtime.packets
        val json = koin.get<NetworkJson>()
        // RoomScreen 的受控操作交給桌級房間服務執行。
        packets.on(MahjongChannels.roomAction) { _, player, action -> services.roomService.handleRoomAction(player, action) }
        // 房主邀請玩家與查詢不能邀請的玩家；身分與房間由邀請服務以目前的狀態核對。
        packets.on(MahjongChannels.roomInvitationRequest) { _, player, request ->
            if (!services.dataStatus.rejectIfUnavailable(player)) {
                val reply = services.replyGate.replyTo(player)
                services.coroutineScope.launch {
                    services.roomInvitations.handle(reply.playerId, request)?.let { obstacles ->
                        reply.send { current -> MahjongChannels.roomInvitationObstacles.sendTo(current, json, obstacles) }
                    }
                }
            }
        }
        packets.on(MahjongChannels.acceptRoomInvitations) { _, player, accepts -> services.roomInvitations.setAcceptsInvitations(player.uuid.toKotlinUuid(), accepts) }
        // 操作 HUD 的候選選擇，實際合法性仍由伺服器目前 prompt 與正式流程驗證。
        packets.on(MahjongChannels.decisionSelection) { _, player, selection -> services.gameActionService.select(player, selection) }
        // 右鍵受牌局管理的牌，例如自己回合直接點手牌捨牌。
        packets.on(MahjongChannels.managedTileClick) { _, player, click -> services.gameActionService.clickManagedTile(player, click) }
        // 滑鼠模式中點擊結算面板空白處；麻將停用時直接略過、不提示玩家。
        packets.on(MahjongChannels.settlementPageConfirmation) { _, player, confirmation ->
            if (services.dataStatus.isMahjongAvailable) services.settlementPageAdvancer.confirm(player, confirmation)
        }
        // 客戶端加入世界後主動送出的快照補送請求；麻將停用時直接略過、不提示玩家。
        packets.on(MahjongChannels.requestSnapshot) { _, player, _ ->
            if (services.dataStatus.isMahjongAvailable) services.playerConnections.onSnapshotRequested(services.replyGate.replyTo(player))
        }
        // 排序偏好由客戶端自動同步，麻將停用時直接略過、不提示玩家。
        WorldPacketRoutes.handSortModes.forEach { (channel, mode) ->
            packets.on(channel) { _, player, enabled ->
                if (services.dataStatus.isMahjongAvailable) {
                    services.coroutineScope.launch { services.setHandSortPreference(player.uuid.toKotlinUuid(), enabled, mode) }
                }
            }
        }
        // 本局自動操作集合更新只使用連線玩家身分並回覆可配對的權威結果；也接收等不到回覆時的重新同步要求。
        packets.on(MahjongChannels.automaticControlUpdate) { _, player, request ->
            val reply = services.replyGate.replyTo(player)
            services.coroutineScope.launch {
                services.automaticControlUpdates(reply.playerId, request)?.let { result ->
                    reply.send { current -> MahjongChannels.automaticControlUpdateResult.sendTo(current, json, result) }
                }
            }
        }
        packets.on(MahjongChannels.requestAutomaticControlSnapshot) { _, player, request ->
            if (services.dataStatus.isMahjongAvailable) {
                val reply = services.replyGate.replyTo(player)
                services.coroutineScope.launch { services.automaticControlResync.reply(reply, request) }
            }
        }
    }

    /**
     * 載入 server TOML。失敗時 manager 會保留程式預設值並記錄詳細錯誤。
     *
     * @param configManager 伺服器設定載入器與持久化管理器。
     * @param mahjongTileCollisionService 將設定套用至已載入麻將牌的服務。
     * @param server 目前 Minecraft server。
     */
    private fun initializeServerConfig(
        configManager: ServerConfigManager,
        mahjongTileCollisionService: MahjongTileCollisionService,
        server: MinecraftServer,
    ) {
        when (val result = configManager.attach(server)) {
            is MinecraftServerConfigUpdateResult.Success -> {
                mahjongTileCollisionService.applyToLoaded(server, result.config)
                // 使用 SLF4J 參數化訊息，避免對應 log level 關閉時先建立字串。
                if (result.createdDefaultFile) {
                    logger.info("Created and loaded default server config at {}", configManager.path)
                } else {
                    logger.debug("Loaded server config from {}", configManager.path)
                }
            }

            is MinecraftServerConfigUpdateResult.Failure -> {
                mahjongTileCollisionService.applyToLoaded(server, MinecraftServerConfig())
                logger.warn("Using built-in MahjongCraft server config defaults because loading failed")
            }
        }
    }

    /**
     * 登記玩家加入與離線的處理。
     *
     * - 加入時通知玩家麻將資料狀態。
     * - 麻將資料可用時，另通知玩家連線服務：加入時取消舊的離線工作，離線時套用離線政策。
     * - 離線政策是業務：只在就緒時收到，所以關服時原版登出玩家不會觸發它。同一個 UUID 已有另一條仍在玩家表中的連線時不套用。
     *
     * @param services 這個存檔的伺服器端服務。
     * @param worldEvents 這個存檔的伺服器事件登記。
     */
    private fun registerPlayerConnectionEvents(services: WorldEntryServices, worldEvents: ServerEvents) {
        worldEvents.onPlayerJoin { player ->
            services.dataStatus.notifyOnJoin(player)
            if (services.dataStatus.isMahjongAvailable) services.playerConnections.onConnected(player.uuid.toKotlinUuid())
        }
        worldEvents.onPlayerDisconnect { player ->
            if (services.dataStatus.isMahjongAvailable && player.hasNoOtherLiveConnection()) {
                services.playerConnections.onDisconnected(player.uuid.toKotlinUuid())
                services.roomInvitations.onDisconnected(player.uuid.toKotlinUuid())
            }
        }
    }

    internal companion object {
        /** 停止流程中只用來等待的專屬執行緒名稱。 */
        private const val STOP_WAIT_THREAD_NAME = "MahjongCraft Stop Waits"

        /** 組裝時附加在執行環境上的這次存檔的停止時限。 */
        val STOP_TIMINGS: WorldRuntimeAttachmentKey<WorldStopTimings> = WorldRuntimeAttachmentKey("mahjongcraft:stop_timings")
    }
}

/**
 * 以一個存檔的服務回答 [ManagedEntityOwnership] 的判斷。
 *
 * @property services 存檔的服務。
 */
private class ServicesManagedEntityWorld(private val services: WorldEntryServices) : ManagedEntityWorld {
    override val publishedState: AuthoritativeStateSnapshot?
        get() = if (services.dataStatus.isMahjongAvailable) services.authoritativeStore.state.value else null

    override fun awaitsAdoption(tableId: Uuid): Boolean = services.tableAdoptionCandidates.get(tableId) != null
}
