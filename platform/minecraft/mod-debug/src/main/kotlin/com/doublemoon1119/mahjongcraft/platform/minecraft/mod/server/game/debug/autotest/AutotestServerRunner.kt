@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.api.event.MatchCompletion
import com.doublemoon1119.mahjongcraft.flow.api.event.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionOutcome
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiGameLength
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.MahjongCraftEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.MatchEndedListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.DisconnectedPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.event.GameEventContexts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestAiSegment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestAiSegmentEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestArrivalEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestOutcomeEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPhaseState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReplayEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReplayFingerprint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReportEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReportIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReportRetention
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestRestoreState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestRunEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestStepResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWindowEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWindowState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.TableHelperWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.VenueSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.autotestReportMarkdown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.seatOrderedScores
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.performCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverDirectory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverFrozen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverSprinting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverTickRate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.setServerLoopSampleListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.setServerTickRate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongLobbyInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileSelectionConfirmEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable.Companion.playerId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryReplayDocumentRead
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomMemberCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldAssembly
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.get
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.toTableLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.phys.AABB
import org.koin.core.Koin
import java.lang.ref.WeakReference
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.LocalDateTime
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 專用伺服器的自動測試，分兩段在兩次開機中執行。
 *
 * 第一段：
 *
 * - 機器人玩家照玩家的流程擺三張牌桌（日麻、台麻、三人麻將），開房並補上 AI。
 * - 第一場開自動操作打完，並確認封存進牌譜。
 * - 由等待室或對局管理的物件指派給不存在的牌桌時，在第一個遊戲刻移除自己；擁有者還在時保留。第一場打完後的等待室與第二場
 *   進行中的對局各檢查一次。
 * - 第二場開局後，等各桌機器人的決策時間開始倒數。
 * - 一位沒有入座的機器人站到牌桌旁旁觀，各桌房主機器人離線：確認各桌暫停、局況顯示暫停提示，牌局與決策時間都不前進。房主重新
 *   加入後確認各桌從暫停前的剩餘時間繼續。
 * - 記下各桌的牌局進度後正常關機。
 *
 * 第二段：
 *
 * - 開服前刪除牌桌位置索引：確認牌桌在開服前就載入，開服後由這些載入補回索引。
 * - 讀回世界，比對牌局進度、房間成員與剩下的決策時間。
 * - 房主機器人還沒加入時，旁觀的機器人確認各桌仍在暫停；房主重新加入後確認各桌繼續。
 * - 房主開自動操作把牌局打完。
 * - 情境指定的牌桌再開一場，暫停時限縮短後房主離線，確認這一場以所有玩家離線過久中止，並把終局寫進報告。
 * - 負責無人操作結束的牌桌（三人麻將）換成三位機器人玩家，改打東風場，連續無人操作的局數設為 1、思考時間 1 秒，都不操作，確認這一場打完一局就以
 *   連續無人操作正常結束並封存進牌譜。
 * - 重新載入資料包後，以新的指令分派器確認指令仍查到這個存檔。
 * - 一位專用的機器人保持在線並正常關機：確認存檔在關服途中收到它的離線，關服完成後才撤除。
 *
 * 其他：
 *
 * - 兩段都檢查關機時間，以及本 mod 沒有記錄錯誤。
 * - 報告寫在伺服器資料夾的 `autotest/<開始時間>/`。第一段寫出後，由第二段接著寫進同一份報告；第二段開始時先把第一段的報告複製成
 *   `start-report.json` 與 `start-report.md`。
 * - 兩段都在這一輪的紀錄（[AutotestRunEvidence]）記下進度；第二段從同一輪第一段的紀錄找到報告資料夾，第一段沒有完成時不執行。
 *   `autotest/latest.txt` 記錄最近一次的資料夾名稱，只供人查看。
 * - 伺服器自動測試不分步驟選擇，開發執行帶自動測試設定時一律執行全部步驟。
 *
 * @property koin 取得 mod 的服務。
 */
internal class AutotestServerRunner(private val koin: Koin) {
    /** 記錄自動測試進度的 logger。 */
    private val logger = mahjongCraftLogger(AutotestServerRunner::class)

    /** 這一次開機是第幾段。只有指定了階段才會建立這個執行者。 */
    private val phase = checkNotNull(requestedPhase()) { "The server autotest phase is not set" }

    /** 測試情境的定義：牌桌、用途與兩段的步驟。 */
    private val scenario = AutotestServerScenario.load(reservedBots = RESERVED_BOTS)

    /** 打牌用的牌桌，依定義的順序。 */
    private val tables = scenario.tables.map(AutotestServerScenario.Table::toServerTable)

    /** 打牌用的牌桌，以定義中的名稱索引。 */
    private val tablesByName = scenario.tables.map { it.name }.zip(tables).toMap()

    /** 各張打牌用牌桌的定義。 */
    private val definitions = tables.zip(scenario.tables).toMap()

    /** 第一場最後一筆交易留到關服才寫入的牌桌。 */
    private val stopFlushTable = role(scenario.roles.stopFlush)

    /** 已加入的機器人玩家，以名稱索引。 */
    private val bots = mutableMapOf<String, ServerPlayer>()

    /** 這一段已完成的步驟結果。 */
    private val results = mutableListOf<AutotestStepResult>()

    /** 報告所在的資料夾。 */
    private lateinit var outputDirectory: Path

    /** 這一段在這一輪的紀錄。伺服器自動測試只由 Gradle 啟動，一定有這一輪的清單。 */
    private val evidence = checkNotNull(AutotestRunEvidence.open(target = target(), phase = "server-$phase", clock = Clock.systemUTC())) {
        "The server autotest has no run manifest (${AutotestRunEvidence.MANIFEST_PROPERTY})"
    }

    /** 這一段的等待紀錄，步驟開始前開始寫出，寫報告前停止。 */
    private val pendingWaits = evidence.pendingWaits()

    /** 前一段已經寫進報告的步驟。 */
    private var earlierResults: List<AutotestStepResult> = emptyList()

    /** 報告的開始時間。 */
    private var startedAt: String = LocalDateTime.now().toString()

    /** 這一段開始時的單調時間。 */
    private val startMark = TimeSource.Monotonic.markNow()

    /**
     * 第二段的重開紀錄：第一次需要時讀出並驗證（[readRecord]），之後整段沿用同一份結果，包括驗證失敗的原因。紀錄在第二段中途被
     * 換掉也不影響。只在第二段使用。
     */
    private val restart: Result<AutotestServerRestartRecord?> by lazy { runCatching { readRecord(startPhaseFolder()) } }

    /** 關服重開交接的識別碼：第一段寫進重開紀錄時產生，第二段從通過驗證的重開紀錄讀出（[restart]）。沒有交接時為 null。 */
    private var handoffId: String? = null

    /** 第二段開機時立刻取得的牌局，在牌局繼續進行前保留讀回的樣子。 */
    private var restoredGames: Map<String, Game?> = emptyMap()

    /** 第二段開機時立刻取得的決策時間。 */
    private var restoredDecision: Pair<Duration, Duration>? = null

    /** 第二段旁觀的機器人，加入前為 null。 */
    private var spectator: ServerPlayer? = null

    /** 第二段房主重新加入前，各桌暫停時房主剩下的決策時間。暫停的檢查沒通過時為 null。 */
    private var pausedAfterRestart: Map<String, Pair<Duration, Duration>>? = null

    /** 目前開啟的存檔中這一段測試使用的物件。沒有開啟中的存檔時為 null，存檔清理時解除；只用來判斷事件屬於哪個存檔。 */
    @Volatile private var currentWorld: AutotestWorld? = null

    /** 這一段測試開始時綁定的存檔物件。測試的每一步都讀它。開始前與它的存檔清理後為 null；清理後不再綁定其他存檔。 */
    @Volatile private var runWorld: AutotestWorld? = null

    /** 這一段測試綁定的伺服器，只用來比對關服事件屬於哪次開啟，不延長伺服器的壽命。開始前與報告完成後為 null。 */
    @Volatile private var boundServer: WeakReference<MinecraftServer>? = null

    /** 這個程序是否已經綁定過存檔。伺服器自動測試一個程序只測一次開啟，之後的開啟不綁定。只在持有 [worldLock] 時讀寫。 */
    private var worldBound = false

    /** 保護存檔的綁定、測試工作的登記與存檔撤除。 */
    private val worldLock = Any()

    /** 要求關機的時間，還沒要求時為 null。 */
    private var stopRequestedAt: TimeMark? = null

    /** 非預設碰撞設定在開服前載入與讀完設定後新放的牌上都生效。 */
    private val collisionConfig = AutotestCollisionConfig()

    /** 第一段最後讓機器人坐在等待室的牌桌。 */
    private val waitingSeat = scenario.waitingSeat.toServerTable()

    /** 坐在等待室的機器人的識別碼。第一段加入前為 null。只存識別碼，存檔清理後不保有玩家物件。 */
    private var waitingSeatBotId: Uuid? = null

    /** 第二段確認存檔中的牌桌在開服前載入，並由這些載入補回位置索引。 */
    private val earlyLoads = AutotestEarlyTableLoads()

    /** 量測專用伺服器牌局步驟的時間花在哪裡。系統屬性 [PROFILE_PROPERTY] 為 `false` 時關閉；客戶端的分段計時不受影響。 */
    private val profiling = System.getProperty(PROFILE_PROPERTY) != "false"

    /**
     * 系統屬性 [SPRINT_PROPERTY] 為 `true` 時要求試驗：第一場對局以原版 `/tick sprint` 加速，只用來估以刻計時的等待能省多少；兩段的報告都註明有要求。
     * 這個版本沒有 sprint 或無法開始時，第一場對局的檢查失敗。
     */
    private val sprintTrial = System.getProperty(SPRINT_PROPERTY) == "true"

    /** 第一場對局正在進行的 sprint 試驗。沒有在加速時為 null。只在伺服器主執行緒讀寫。 */
    private var activeSprint: AutotestSprint? = null

    /** 關服時才停下的 sprint 試驗結果與量測值。沒有時為 null。 */
    private var sprintAtShutdown: Pair<AutotestSprint.StopResult, AutotestTiming>? = null

    /**
     * 系統屬性 [ACCELERATE_PROPERTY] 為 `true` 時，三個牌局步驟（第一場對局、重開後打完、無人操作結束）在等各桌回到房間期間以
     * [AutotestAcceleration] 提高刻速，有牌局在推進時改回原速；以伺服器刻計的玩家決策倒數也一起加快。兩段的報告都註明有要求。這個版本不能調整刻速時，這些步驟的檢查失敗；
     * 與 sprint 試驗同時要求時，第一場對局的檢查失敗。
     */
    private val accelerationRequested = System.getProperty(ACCELERATE_PROPERTY) == "true"

    /** 牌局步驟正在進行的刻加速。沒有在加速時為 null；改回原速失敗時保留到關服再試。只在伺服器主執行緒讀寫。 */
    private var activeAcceleration: ActiveAcceleration? = null

    /** 受測牌桌上每次有結果的 AI 決策累計。 */
    private val aiDecisions = AutotestAiDecisionCounter()

    /** 第二場對局開局前的讀數，第一段關服時以它結算第二場在重啟前的 AI 決策。沒有開到第二場時為 null。 */
    private var secondMatchAiStart: AutotestAiDecisionCounter.Count? = null

    /** 這一段開服時伺服器權威工作所屬的工作；關服時確認它自行結束，才採用這一段的 AI 決策次數。 */
    private var appJob: Job? = null

    /** 這一段要寫進報告的每場 AI 決策區段，依登記順序。只在伺服器主執行緒讀寫。 */
    private val plannedAiSegments = mutableListOf<PlannedAiSegment>()

    /** 這一段的每場終局證據，依記錄順序。只在伺服器主執行緒讀寫。 */
    private val outcomeEvidence = mutableListOf<AutotestOutcomeEvidence>()

    /** 這一段的牌譜指紋證據，依記錄順序。只在伺服器主執行緒讀寫。 */
    private val replayEvidence = mutableListOf<AutotestReplayEvidence>()

    /** 這一段結束觀察的等待，依結束順序。只在伺服器主執行緒讀寫。 */
    private val closedWindows = mutableListOf<ClosedArrivalWindow>()

    /** 在步驟中加速控制器成功改回原速的觀察窗口；關服時的重試不算。只在伺服器主執行緒讀寫。 */
    private val restoredWindows = mutableSetOf<Uuid>()

    /** 關服後記下的每場 AI 決策區段；決策沒有結算或場次沒有登記時為空。 */
    private var aiSegmentEvidence = emptyList<AutotestAiSegmentEvidence>()

    /** 第二段開服時的讀數，第二場重啟後的 AI 決策從這裡算起。 */
    private var resumedAiStart = AutotestAiDecisionCounter.Count.NONE

    /** 關服時還在加速或還沒改回原速的刻加速。沒有時為 null。 */
    private var accelerationAtShutdown: ActiveAcceleration? = null

    /** 伺服器主迴圈的觀察：三個牌局步驟的每場「抵達的快刻」與加速後回到原速的確認。只在伺服器主執行緒讀寫。 */
    private val arrivals = AutotestArrivalObservation()

    /** 伺服器是否掛上主迴圈的通知。開服之前為 false。 */
    private var arrivalsInstalled = false

    /** 觀察中的等待的說明，以它的計數為鍵。只在伺服器主執行緒讀寫。 */
    private val arrivalWindows = HashMap<AutotestFastArrivals, ArrivalWindow>()

    /** 關服時還在觀察中的等待，由關機那一步記錄。沒有時為 null。 */
    private var interruptedArrivals: ArrivalWindow? = null

    /** 刻結束時這一刻讀到的各場回房判斷，供加速控制器與主迴圈的觀察共用。不在刻結束的處理中時為 null。 */
    private var tickReturns: HashMap<Uuid, AutotestWaitOutcome<Unit>>? = null

    /** [profiling] 開啟時量測牌局步驟。 */
    private val profiler = AutotestMatchProfiler(enabled = profiling)

    /** 第二段確認最後一次關服時，存檔在關服途中仍收得到玩家離線，關服完成後才撤除。 */
    private val shutdownOrder = AutotestShutdownOrder(koin.get())

    /** 第一段把一場已結束對局的最後一筆交易留到關服才寫入，第二段確認它封存。 */
    private val stopFlush = AutotestStopFlush()

    /** 第一段把事件編碼成與封存相同的牌譜；只做編碼，關服後仍可使用。存檔開啟之前為 null。 */
    @Volatile
    private var replayEncoder: ((List<HistoryOutboxEvent>) -> JsonObject)? = null

    /**
     * 掛上伺服器事件：專用伺服器開好後開始，關機完成後寫出報告。
     *
     * @param events 登記伺服器事件用的事件來源。
     */
    fun register(events: ServerEvents) {
        evidence.launched()
        MahjongCraftEvents.MATCH_ENDED.register(
            listener = MatchEndedListener { event, context ->
                val world = currentWorld ?: return@MatchEndedListener
                // 只收屬於目前存檔交付 session 的事件；舊存檔晚到的事件不寫進這次的測試物件。
                val owner = runCatching { GameEventContexts.server(context) }.getOrNull()
                if (owner === world.server) {
                    world.endedMatches[event.matchId] = event
                    profiler.mark(event.matchId, AutotestMatchProfiler.ENDED)
                }
            },
        )
        // 開服前準備只對這個程序綁定的那次開啟執行；其他開啟不讀也不改它的牌桌位置索引。
        events.onServerAboutToStart { server ->
            if (!server.isDedicatedServer || phase != PHASE_RESUME) return@onServerAboutToStart
            val owned = synchronized(worldLock) { currentWorld?.let { it.server === server && !it.released } == true }
            if (owned) earlyLoads.prepare(server) { readRun() }
        }
        events.onServerStarted { server ->
            if (server.isDedicatedServer) start(server)
        }
        // 關服觀測與報告只屬於這一段測試綁定的那次開啟；其他伺服器的事件不寫進這份報告。
        events.onServerStopping { server ->
            if (!server.isDedicatedServer || server !== boundServer?.get()) return@onServerStopping
            shutdownOrder.onStopping(server)
            // 第一場對局在加速中被取消時，步驟沒有留下結果；在這裡停下 sprint，把結果寫進關機那一步的報告。
            activeSprint?.let { sprint ->
                activeSprint = null
                sprintAtShutdown = sprint.stop() to sprint.timing()
            }
            // 加速中、或改回原速失敗時關服：在這裡改回原速，關機那一步的報告在停止後再讀一次最新結果。
            activeAcceleration?.let { active ->
                active.acceleration.stop()
                active.awaitRestore(arrivals)
                accelerationAtShutdown = active
            }
            arrivals.interrupt(SERVER_STOPPING)?.let { tracker -> interruptedArrivals = arrivalWindows.remove(tracker) }
        }
        events.onServerStopped { server ->
            if (!server.isDedicatedServer || server !== boundServer?.get()) return@onServerStopped
            shutdownOrder.onStopped(server)
            setServerLoopSampleListener(server, null)
            if (::outputDirectory.isInitialized) finish()
            boundServer = null
        }
    }

    /**
     * 綁定這次開啟的存檔，並登記這一段需要的監聽器。每次開啟存檔時由 debug 的世界掛鉤呼叫，排在本體的登記之後。
     *
     * - 一個程序只綁定第一次開啟的存檔：兩段都把它的服務綁定到一個測試物件，之後的開啟不綁定，測試不會讀到其他存檔。
     * - 存檔清理時解除事件歸屬並取消它的測試工作。
     * - 兩段都登記關服順序的監聽器；第二段另外登記開服前載入與碰撞設定的監聽器。
     *
     * @param runtime 正在組裝的存檔執行環境。
     * @param assembly 這次存檔的受限取得入口。
     */
    fun attachWorld(runtime: WorldRuntime, assembly: WorldAssembly) {
        if (!runtime.server.isDedicatedServer) return
        val world = AutotestWorld(server = runtime.server, services = runtime.services, candidates = assembly.get())
        val bound = synchronized(worldLock) {
            (!worldBound).also { first ->
                if (first) {
                    worldBound = true
                    currentWorld = world
                }
            }
        }
        if (!bound) {
            logger.error("Server autotest tests only the first world opened in this process; ignoring server {}", runtime.server)
            return
        }
        // 第一次進入停止時取消測試工作，之後也不再登記：測試工作直接寫入世界的權威狀態，不經應用作用域，關服不會等它。
        // 柵欄在伺服器主執行緒或直接關閉的執行緒執行，只設定旗標與要求取消。
        runtime.registerStoppingFence("stop server autotest") {
            stopFlush.onStopping(runtime.services.authoritativeStore)
            synchronized(worldLock) {
                world.stopped = true
                world.job
            }?.cancel()
        }
        // 存檔清理時解除事件歸屬並取消它的測試工作；登記與撤除互斥，清理之後才登記的工作不會啟動。
        runtime.resources.onReleased {
            val job = synchronized(worldLock) {
                world.released = true
                if (currentWorld === world) currentWorld = null
                if (runWorld === world) runWorld = null
                world.job
            }
            job?.cancel()
            // 清理後不保留這次開啟的玩家物件；報告只需要已記下的結果。
            bots.clear()
            spectator = null
            AutotestBotPlayer.forget(runtime.server)
        }
        shutdownOrder.attach(runtime)
        profiler.attach(runtime)
        // 寫入觀察須在牌譜寫入器接上之前設定：第一段一開始就記下每場在待寫佇列看到的事件；第二段只在第一段通過關服寫入的檢查時觀察那一場。
        if (phase == PHASE_START) {
            runtime.services.historyWriter.writeProbe = stopFlush
            replayEncoder = runtime.services.historyWriter::encodeReplay
        } else {
            readStopFlush(readRun().outputDirectory)?.let { (matchId, _) ->
                stopFlush.watch(matchId)
                runtime.services.historyWriter.writeProbe = stopFlush
            }
        }
        // 牌局恢復推進之前就開始計數；存檔清理時撤除。
        val aiRegistration = runtime.services.aiDecisionObservers.register(aiDecisions)
        runtime.resources.onReleased { aiRegistration.close() }
        // 刻加速每刻結束時依是否有牌局在推進決定之後的刻速；排在本體的推進排程之後，看得到在此之前登記的推進。
        runtime.events.onServerTickEnd {
            // 這一刻的回房判斷只讀一次，加速控制器與主迴圈的觀察看到同一個結果。
            tickReturns = HashMap()
            try {
                activeAcceleration?.let { active ->
                    active.acceleration.onTick(advancing = active.gameIds.any(runtime.services.advanceManager::isAdvancing), outcome = active.outcome())
                    // 控制器要求改回原速的那一刻就開始等主迴圈以原速排程，不等等待的一方停止加速。
                    if (!active.acceleration.isAccelerating) active.awaitRestore(arrivals)
                }
                arrivals.onTickEnd()
            } finally {
                tickReturns = null
            }
        }
        if (phase != PHASE_RESUME) return
        earlyLoads.attach(runtime)
        // 在實體載入時才取值；重開紀錄驗證失敗時不拋出，原因由還原步驟記為失敗的檢查。
        collisionConfig.attach(runtime) { restart.getOrNull()?.collisionTile?.let { runCatching { UUID.fromString(it) }.getOrNull() } }
    }

    /**
     * 同一輪第一段的報告資料夾。
     *
     * @return 報告資料夾。
     * @throws IllegalStateException 同一輪第一段沒有紀錄、紀錄屬於別輪或別的模組、第一段沒有完成或沒有報告資料夾時拋出。
     */
    private fun startPhaseFolder(): Path {
        val start = checkNotNull(AutotestRunEvidence.readPhase(target(), "server-$PHASE_START")) { "The start phase left no record in this run" }
        check(start.runId == evidence.runId) { "The start phase record belongs to run ${start.runId}, not ${evidence.runId}" }
        check(start.target == target() && start.phase == "server-$PHASE_START") { "The start phase record is for ${start.target} ${start.phase}" }
        check(start.state == AutotestPhaseState.FINISHED) { "The start phase did not finish (${start.state})" }
        return Path.of(checkNotNull(start.reportFolder) { "The start phase record has no report folder" })
    }

    /**
     * 讀取第二段開服前的本輪報告。
     *
     * @return 本輪報告的資料夾、第一段記下的狀態，以及報告是否已經有第二段的結果。
     */
    private fun readRun(): AutotestEarlyTableLoads.Run {
        val folder = startPhaseFolder()
        val report = JSON.decodeFromString(AutotestReport.serializer(), Files.readString(folder.resolve(REPORT_JSON)))
        return AutotestEarlyTableLoads.Run(
            outputDirectory = folder,
            record = restart.getOrThrow(),
            resumed = report.steps.any { it.id == AutotestServerScenario.shutdownStep(PHASE_RESUME) },
        )
    }

    /**
     * 取得這一段測試開始時綁定的存檔服務。
     *
     * @return 所屬存檔的伺服器端服務。
     */
    private fun world(): WorldEntryServices = worldTest().services

    /**
     * 取得這一段測試開始時綁定的存檔物件。
     *
     * @return 這一段測試的存檔物件。
     */
    private fun worldTest(): AutotestWorld = checkNotNull(runWorld) { "The autotest world is not started or was already released" }

    /**
     * 準備報告並在伺服器主執行緒上執行這一段的步驟。
     *
     * @param server 目前伺服器。
     */
    private fun start(server: MinecraftServer) {
        val world = synchronized(worldLock) {
            currentWorld?.takeIf { it.server === server && !it.released && runWorld == null }?.also { runWorld = it }
        }
        if (world == null) {
            logger.error("Server autotest has no bound world for the started server {}", server)
            return
        }
        boundServer = WeakReference(server)
        arrivalsInstalled = setServerLoopSampleListener(server, arrivals)
        AutotestErrorLog.install()
        val root = serverDirectory(server).resolve("autotest")
        if (phase == PHASE_START) {
            val now = LocalDateTime.now()
            startedAt = now.toString()
            outputDirectory = root.resolve(now.format(AutotestReportRetention.FOLDER_FORMAT)).toAbsolutePath().normalize()
            Files.createDirectories(outputDirectory)
            Files.writeString(root.resolve("latest.txt"), outputDirectory.fileName.toString())
            AutotestReportRetention.prune(root, AutotestReportRetention.keepCount(System.getProperty(AutotestReportRetention.KEEP_PROPERTY)))
        } else {
            outputDirectory = startPhaseFolder()
            // 第二段把兩段的結果寫回同一份報告；先保留第一段寫完的報告，第二段中途被終止時仍看得到第一段的原樣。
            for (file in listOf(REPORT_JSON, "report.md")) {
                val kept = outputDirectory.resolve("start-$file")
                if (!Files.exists(kept)) Files.copy(outputDirectory.resolve(file), kept)
            }
            val earlier = JSON.decodeFromString(AutotestReport.serializer(), Files.readString(outputDirectory.resolve(REPORT_JSON)))
            startedAt = earlier.startedAt
            earlierResults = earlier.steps
            earlyLoads.onStarted()
            // 先登記讀回的第二場，計數才認得它們；之後才讀起算點，第二場重啟後的決策都從這裡算起。
            // 重開紀錄不屬於這一輪時不使用它的內容；原因在還原步驟記為失敗的檢查。
            val restart = runCatching { readRecord() }.getOrNull()
            restart?.tables?.forEach { record ->
                val tableId = Uuid.parse(record.tableId)
                // 讀回紀錄時已確認規則與定義的牌桌相同。
                tables.first { it.rule == record.rule }.tableId = tableId
                // 第二場在第一個刻推進之前重新登記，重開後的決策從這裡分開累計。
                val matchId = Uuid.parse(record.matchId)
                aiDecisions.track(tableId, matchId)
                plannedAiSegments += PlannedAiSegment(record.rule, ordinal = 1, matchId, step = "finish", AutotestAiSegment.AFTER_RESTART)
            }
            handoffId = restart?.handoffId
            resumedAiStart = aiDecisions.read()
            // 牌局在第一個遊戲刻就可能繼續進行，開機後立刻取得讀回的樣子。
            captureRestored()
        }
        appJob = world().appScope.coroutineContext[Job]
        evidence.running(outputDirectory)
        pendingWaits.start()
        logger.info("Server autotest {} phase started; report folder {}", phase, outputDirectory)
        val job = CoroutineScope(SupervisorJob() + (server as Executor).asCoroutineDispatcher()).launch(start = CoroutineStart.LAZY) {
            // 任何測試動作之前確認仍是這次開啟登記的工作，而且存檔還沒開始停止、還沒清理；停止或清理先取得鎖時直接結束。
            val self = coroutineContext[Job]
            if (!synchronized(worldLock) { !world.released && !world.stopped && world.job === self }) return@launch
            if (phase == PHASE_START) runStart(server) else runResume(server)
            logger.info("Server autotest {} phase finished; stopping the server", phase)
            stopRequestedAt = TimeSource.Monotonic.markNow()
            server.halt(false)
        }
        val registered = synchronized(worldLock) { (!world.released && !world.stopped).also { if (it) world.job = job } }
        if (registered) job.start() else job.cancel()
    }

    /**
     * 第一段：擺桌開房、打完第一場、第二場打到一半記下狀態。
     *
     * @param server 目前伺服器。
     */
    private suspend fun runStart(server: MinecraftServer) = runSteps(
        ids = scenario.steps.start,
        bodies = mapOf(
            "bots" to { joinBots(server) },
            "tables" to { setUpTables() },
            "first-match" to { playFirstMatch() },
            "room-owned-cleanup" to { checkRoomOwnedCleanup(server) },
            "second-match" to { startSecondMatch() },
            "game-owned-cleanup" to { checkGameOwnedCleanup(server) },
            "offline-pause" to { pauseWhileOffline(server) },
            "waiting-seat" to { sitInWaitingRoom(server) },
            "collision-config" to { with(collisionConfig) { disableCollisionInFile(server, world()) } },
            "interrupt" to { interruptSecondMatch() },
        ),
    )

    /**
     * 第二段：比對讀回的狀態，機器人重新加入後把牌局打完。
     *
     * @param server 目前伺服器。
     */
    private suspend fun runResume(server: MinecraftServer) = runSteps(
        ids = scenario.steps.resume,
        bodies = mapOf(
            // 定義必須把它排在任何機器人登入或碰到世界之前：機器人登入會載入牌桌附近的區塊。
            "early-table-loads" to { with(earlyLoads) { verify(server) } },
            "restore" to { checkRestored() },
            "stop-flush" to { checkStopFlushArchived() },
            "waiting-seat-kept" to { checkWaitingSeatKept() },
            "collision-config-applied" to { with(collisionConfig) { verify(server, world(), readRecord()?.collisionTile?.let(UUID::fromString)) } },
            "restart-pause" to { checkPausedAfterRestart(server) },
            "rejoin" to { joinBots(server) },
            "resume" to { checkResumedAfterRestart(server) },
            "finish" to { finishMatches() },
            "offline-timeout" to { abortAfterOfflineLimit(server) },
            "inactive-end" to { endInactiveMatch(server) },
            "commands" to { checkCommands(server) },
            "shutdown-bot" to { with(shutdownOrder) { joinBot(server, tables) } },
        ),
    )

    /**
     * 依情境定義的順序執行這一段的步驟，遇到沒通過的步驟就停下；最後的關服步驟（[AutotestServerScenario.shutdownStep]）由關服時記錄。
     *
     * 定義的步驟與這裡的步驟內容不一一對應時，不執行任何內容，第一個步驟記為失敗並列出差異。
     *
     * @param ids 情境定義的這一段步驟，以關服步驟結束。
     * @param bodies 各步驟的內容。
     */
    private suspend fun runSteps(ids: List<String>, bodies: Map<String, suspend AutotestServerContext.() -> Unit>) {
        val running = ids.dropLast(1)
        if (running.toSet() != bodies.keys) {
            val detail = "only defined ${running.toSet() - bodies.keys}; only implemented ${bodies.keys - running.toSet()}"
            step(ids.first()) { check("The steps of the scenario definition match the implemented steps", passed = false, detail = detail) }
            return
        }
        for (id in running) {
            if (!step(id, bodies.getValue(id))) return
        }
    }

    /**
     * 情境定義中負責一種用途的牌桌。
     *
     * @param name 牌桌名稱。
     * @return 牌桌。
     */
    private fun role(name: String): AutotestServerTable = tablesByName.getValue(name)

    /**
     * 重新載入資料包之後，以新的指令分派器確認指令仍查到這個存檔：台麻桌房主的 AI 補全、主控台的設定與牌譜狀態，以及權限不同時的
     * debug 子指令。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.checkCommands(server: MinecraftServer) {
        val table = role(scenario.roles.commands)
        with(AutotestCommandChecks(server = server, world = ::world, candidates = worldTest().candidates)) {
            if (!reload()) return
            checkAiTargetSuggestions(host = bots.getValue(table.botName), tableId = checkNotNull(table.tableId))
            checkConsoleCommands()
            checkDebugPermission()
        }
    }

    /**
     * 等放下的牌桌登記位置，記為一項檢查。登記前牌桌方塊不見或換成別張牌桌時失敗。
     *
     * @param name 檢查名稱。
     * @param table 牌桌。
     * @param tableId 放下的牌桌識別碼。
     * @return 登記時為 true。
     */
    private suspend fun AutotestServerContext.awaitTableLocated(name: String, table: AutotestServerTable, tableId: Uuid): Boolean = awaitCheck(name, "the location of table $tableId") {
        val placed = (worldTest().server.overworld().getBlockEntity(table.position) as? MahjongTableController)?.mahjongTableState?.tableId
        when {
            world().tableLocationRegistry.get(tableId) != null -> AutotestWaitOutcome.Ready(Unit)
            placed != tableId -> AutotestWaitOutcome.Failed("The table block at ${table.position} holds $placed")
            else -> AutotestWaitOutcome.Pending("Not registered yet")
        }
    } != null

    /**
     * 等排入的房間操作結束，再讀一次房間確認結果，記為一項檢查。操作結束時已經提交或被拒絕，之後的讀取就是它的結果。
     *
     * @param name 檢查名稱。
     * @param job 房間服務排入的工作。沒有排入時為 null。
     * @param applied 讀房間，結果符合時為 true。
     * @return 操作結束而且結果符合時為 true。
     */
    private suspend fun AutotestServerContext.awaitRoomOperation(name: String, job: Job?, applied: suspend () -> Boolean): Boolean {
        if (!awaitJob(name, job)) return false
        return check(name, applied(), "The room does not show the result after the operation ended")
    }

    /**
     * 等開局工作結束，再讀一次牌桌確認是要求的那一場，失敗時記為一項檢查。
     *
     * @param name 檢查名稱。
     * @param tableId 牌桌識別碼。
     * @param matchId 要求的場次。
     * @param job 房間服務排入的開局工作。沒有排入時為 null。
     * @return 開始的牌局。沒有開局時為 null。
     */
    private suspend fun AutotestServerContext.startedMatch(name: String, tableId: Uuid, matchId: Uuid, job: Job?): Game? {
        if (!awaitJob(name, job)) return null
        return when (val outcome = TableHelperWaits.startedMatch(VenueSnapshot.read(world(), tableId), matchId)) {
            is AutotestWaitOutcome.Ready -> outcome.value
            is AutotestWaitOutcome.Failed -> null.also { check(name, passed = false, detail = outcome.reason) }
            is AutotestWaitOutcome.Pending -> null.also { check(name, passed = false, detail = outcome.observation) }
        }
    }

    /**
     * 讀 [game] 那一場是否回到房間，見 [TableHelperWaits.matchReturn]。
     *
     * @param game 開局時的牌局。
     * @return 判斷結果。
     */
    private fun matchReturn(game: Game): AutotestWaitOutcome<Unit> = TableHelperWaits.matchReturn(VenueSnapshot.read(world(), game.id), game.matchId)

    /**
     * 與 [matchReturn] 相同；在刻結束的處理中，同一場只讀一次，之後回傳這一刻讀到的結果。
     *
     * @param game 開局時的牌局。
     * @return 判斷結果。
     */
    private fun tickMatchReturn(game: Game): AutotestWaitOutcome<Unit> = tickReturns?.getOrPut(game.matchId) { matchReturn(game) } ?: matchReturn(game)

    /**
     * 在 [block] 期間觀察這些場次的「抵達的快刻」，結束後記下每場的計數並檢查是否符合這段等待的模式。
     *
     * - 加速時每一場都要有快刻抵達；原速時每一場都必須是 0；sprint 試驗只記錄不檢查，報告註明是 sprint 試驗。
     * - 一場回到房間或不可能回房時停止觀察；[block] 結束、失敗或被取消時停止觀察其餘場次。
     * - 伺服器沒有掛上主迴圈的通知時檢查失敗，不把沒有觀察當成 0。
     *
     * @param label 牌局步驟名稱。
     * @param games 要觀察的牌桌與開局時的牌局。
     * @param ordinal 這些牌局是各自牌桌的第幾場，從 0 起算。
     * @param sprint 這段等待是否為 sprint 試驗。
     * @param block 等待，參數為這段等待的識別碼，供加速控制器連結回到原速的確認。
     * @return [block] 的結果。
     */
    private inline fun <T> AutotestServerContext.observeArrivals(
        label: String,
        games: List<Pair<AutotestServerTable, Game>>,
        ordinal: Int,
        sprint: Boolean = false,
        block: (windowId: Uuid) -> T,
    ): T {
        val windowId = Uuid.random()
        if (!check("The server loop is observed for the $label", arrivalsInstalled)) return block(windowId)
        val byMatch = games.associate { (_, game) -> game.matchId to game }
        val tracker = arrivals.begin(byMatch.keys) { matchId ->
            when (val outcome = tickMatchReturn(byMatch.getValue(matchId))) {
                is AutotestWaitOutcome.Ready -> "Returned to its room"
                is AutotestWaitOutcome.Failed -> outcome.reason
                is AutotestWaitOutcome.Pending -> null
            }
        }
        val mode = when {
            sprint -> AutotestTickMode.SPRINT_TRIAL
            accelerationRequested -> AutotestTickMode.ACCELERATED
            else -> AutotestTickMode.NORMAL
        }
        arrivalWindows[tracker] = ArrivalWindow(
            windowId = windowId,
            step = stepId,
            label = label,
            mode = mode,
            ordinal = ordinal,
            rules = games.associate { (table, game) -> game.matchId to table.rule },
            tracker = tracker,
        )
        try {
            return block(windowId)
        } finally {
            // 關服時已由關機那一步拿走的不在這裡記錄。存檔已開始停止時，不論等待的一方或關機那一步先執行，都交給關機那一步記為中斷。
            if (waitLifetime() != null) {
                arrivals.interrupt(SERVER_STOPPING)?.let { interruptedArrivals = arrivalWindows.remove(it) }
            } else if (arrivals.finish(tracker, WAIT_ENDED)) {
                recordArrivals(checkNotNull(arrivalWindows.remove(tracker)), AutotestWindowState.COMPLETED, WAIT_ENDED)
            }
        }
    }

    /**
     * 記下一段等待每場的「抵達的快刻」，並檢查是否符合這段等待的模式（sprint 試驗只記錄）。報告的每場證據在寫報告時產生。
     *
     * @param window 結束觀察的等待。
     * @param state 等待的一方結束觀察，還是關服時中斷。
     * @param reason 結束觀察時其餘場次的關閉原因。
     */
    private fun AutotestServerContext.recordArrivals(window: ArrivalWindow, state: AutotestWindowState, reason: String) {
        closedWindows += ClosedArrivalWindow(window, state, reason)
        val tracker = window.tracker
        val counts = tracker.counts()
        val modeName = window.mode.name.lowercase().replace('_', ' ')
        timings += AutotestTiming(
            name = "fast arrivals ($modeName): ${window.label}",
            values = counts.entries.associate { (matchId, count) -> "${window.rules.getValue(matchId)}:fastArrivals" to count } +
                ("loopSamples" to tracker.samplesWhileOpen),
        )
        val summary = counts.keys.joinToString(prefix = "loop samples ${tracker.samplesWhileOpen}; ") { matchId ->
            "${window.rules.getValue(matchId)} $matchId: ${counts.getValue(matchId)} (${tracker.closeReason(matchId)})"
        }
        when (window.mode) {
            AutotestTickMode.SPRINT_TRIAL -> check("The fast arrivals of the ${window.label} sprint trial are recorded", true, summary)
            AutotestTickMode.ACCELERATED, AutotestTickMode.NORMAL -> {
                val accelerated = window.mode == AutotestTickMode.ACCELERATED
                val mismatch = tracker.mismatch(accelerated = accelerated)
                val name = if (accelerated) {
                    "Every match of the ${window.label} had fast ticks arrive while it was observed"
                } else {
                    "No match of the ${window.label} had fast ticks arrive at normal speed"
                }
                check(name, mismatch == null, listOfNotNull(mismatch, summary).joinToString(" | "))
            }
        }
    }

    /**
     * 等 [game] 那一場回到房間，記為一項檢查。
     *
     * @param name 檢查名稱。
     * @param game 開局時的牌局。
     * @return 回到房間時為 true。
     */
    private suspend fun AutotestServerContext.awaitReturn(name: String, game: Game): Boolean = awaitCheck(name, "match ${game.matchId} to return to its room") { matchReturn(game) } != null

    /**
     * 等 [game] 那一場收到結束事件，記為一項檢查。結束事件已不可能送到時失敗：
     * - 牌桌換成別的場次；
     * - 那一場已回到房間或場地已不可能回房，而所有已提交的遊戲事件都已交付，仍沒有它的結束事件。結束事件與離開對局同一筆或更早
     *   提交；看到這個結果後先做一次不改變狀態的寫入，那筆提交的事件就已排入交付，之後交付清空即代表已經交付過。
     *
     * @param name 檢查名稱。
     * @param game 開局時的牌局。
     * @param observe 每次檢查前執行，例如記下牌局狀態。
     * @return 收到結束事件時為 true。
     */
    private suspend fun AutotestServerContext.awaitMatchEnded(name: String, game: Game, observe: suspend () -> Unit = {}): Boolean {
        var leftCommitted = false
        return awaitCheck(name, "the end of match ${game.matchId}") {
            observe()
            val current = world().gameRepository.getGame(game.id)
            val left = matchReturn(game)
            when {
                worldTest().endedMatches[game.matchId] != null -> AutotestWaitOutcome.Ready(Unit)
                current != null && current.matchId != game.matchId -> AutotestWaitOutcome.Failed("Match ${current.matchId} replaced match ${game.matchId}")
                left is AutotestWaitOutcome.Pending -> AutotestWaitOutcome.Pending("match ${current?.matchId}, over ${current?.isMatchOver}")
                !leftCommitted -> {
                    world().authoritativeStore.update { state -> AuthoritativeStateUpdate(state = state, result = Unit) }
                    leftCommitted = true
                    AutotestWaitOutcome.Pending("The match left the venue; its end event is queued for delivery")
                }
                world().committedFactsDispatcher.hasUndeliveredEvents() -> AutotestWaitOutcome.Pending("The match left the venue; game events are being delivered")
                else -> AutotestWaitOutcome.Failed(
                    reason = "Every committed game event was delivered without the end event; the venue: " +
                        ((left as? AutotestWaitOutcome.Failed)?.reason ?: "returned to the room"),
                )
            }
        } != null
    }

    /**
     * 等 [game] 那一場中某位玩家的決策時間開始倒數，記為一項檢查。那一場結束或被換掉時失敗。
     *
     * @param name 檢查名稱。
     * @param game 開局時的牌局。
     * @param playerId 玩家識別碼。
     * @return 開始倒數時為 true。
     */
    private suspend fun AutotestServerContext.awaitDecisionTimer(name: String, game: Game, playerId: Uuid): Boolean = awaitWhileMatch(name, game.id, game.matchId) {
        world().decisionTimerManager.getStatuses(game.id)[playerId] != null
    }

    /**
     * 在 [matchId] 那一場還在進行時等 [condition] 成立，記為一項檢查。那一場結束或被換掉時失敗。
     *
     * @param name 檢查名稱。
     * @param tableId 牌桌識別碼。
     * @param matchId 場次。
     * @param condition 要等的條件。
     * @return 條件成立時為 true。
     */
    private suspend fun AutotestServerContext.awaitWhileMatch(name: String, tableId: Uuid, matchId: Uuid, condition: suspend () -> Boolean): Boolean = awaitCheck(name, name) {
        val current = world().gameRepository.getGame(tableId)
        when {
            current == null || current.matchId != matchId -> AutotestWaitOutcome.Failed("Match $matchId left the table; now ${current?.matchId}")
            current.isMatchOver -> AutotestWaitOutcome.Failed("Match $matchId is over")
            condition() -> AutotestWaitOutcome.Ready(Unit)
            else -> AutotestWaitOutcome.Pending("Match $matchId is running")
        }
    } != null

    /**
     * 測試的等待已不可能結束的原因：存檔已經開始停止或已經清理。
     *
     * @return 原因。還可以等時為 null。
     */
    private fun waitLifetime(): String? {
        val world = runWorld ?: return "The autotest world was released"
        return when {
            synchronized(worldLock) { world.stopped } -> "The server is stopping"
            else -> null
        }
    }

    /**
     * 執行一個步驟並記錄結果。步驟拋出的例外記為失敗。
     *
     * @param id 步驟識別碼。
     * @param body 步驟內容。
     * @return 步驟通過時為 true。
     */
    private suspend fun step(id: String, body: suspend AutotestServerContext.() -> Unit): Boolean {
        logger.info("Server autotest step {} started", id)
        val context = AutotestServerContext(stepId = id, pendingWaits = pendingWaits, lifetime = ::waitLifetime, gameTime = { runWorld?.server?.overworld()?.gameTime })
        val mark = TimeSource.Monotonic.markNow()
        val error = try {
            context.body()
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            failure
        }
        val errors = AutotestErrorLog.drain()
        context.check("MahjongCraft logged no errors", errors.isEmpty(), errors.joinToString(" | ").takeIf(String::isNotEmpty))
        val passed = error == null && context.checks.all { it.passed }
        results += result(id, if (passed) AutotestStatus.PASSED else AutotestStatus.FAILED, mark.elapsedNow(), context, error)
        logger.info("Server autotest step {} {}", id, if (passed) "passed" else "failed")
        return passed
    }

    /**
     * 讓各打牌用牌桌的房主機器人加入伺服器，並站到各自牌桌的前方。加入時的出生點是隨機的，可能落在牌桌要放的位置。
     *
     * @param server 目前伺服器。
     */
    private fun AutotestServerContext.joinBots(server: MinecraftServer) {
        tables.forEach { table ->
            val bot = AutotestBotPlayer.join(server, table.botName)
            table.approach(bot)
            bots[table.botName] = bot
        }
        check("The bots are online like players", bots.values.all { server.playerList.getPlayer(it.uuid) === it })
    }

    /** 每張牌桌由機器人放下、開房、改成這張牌桌的規則並補滿 AI。 */
    private suspend fun AutotestServerContext.setUpTables() {
        for (table in tables) {
            val bot = bots.getValue(table.botName)
            val tableId = table.place(bot)
            if (!check("${table.botName} places a table for ${table.rule}", tableId != null)) return
            val id = checkNotNull(tableId)
            // 放下的牌桌登記位置後，房間服務才找得到它。
            if (!awaitTableLocated("The ${table.rule} table location is registered", table, id)) return
            if (!awaitRoomOperation("${table.botName} opens a room", AutotestServerTable.rooms(world()).createFromScreen(id, bot)) { world().roomRepository.getRoom(id)?.playerIds?.contains(bot.playerId()) == true }) return
            val config = table.gameConfig(koin, checkNotNull(world().roomRepository.getRoom(id)).gameConfig)
            val seats = definitions.getValue(table).seats
            if (!check("The ${table.rule} table has the ${config.ruleConfig.maxPlayers} seats of its rule", config.ruleConfig.maxPlayers == seats, "defined $seats")) return
            if (!awaitRoomOperation("The room uses ${table.rule}", AutotestServerTable.rooms(world()).updateConfig(bot, config)) { AutotestServerTable.hasConfig(world(), id, config) }) return
            for (count in 2..config.ruleConfig.maxPlayers) {
                val added = awaitRoomOperation("AI player ${count - 1} joins the ${table.rule} room", AutotestServerTable.rooms(world()).addAi(bot, AutotestServerTable.AI_STRATEGY)) {
                    world().roomRepository.getRoom(id)?.playerIds?.size == count
                }
                if (!added) return
            }
        }
    }

    /** 三張牌桌同時開局，機器人開自動操作，等三場都打完並封存進牌譜。 */
    private suspend fun AutotestServerContext.playFirstMatch() {
        val aiBefore = aiDecisions.read()
        val games = startMatches(matchIndex = 0) ?: return
        planAiSegments(games, ordinal = 0, step = stepId, segment = AutotestAiSegment.WHOLE)
        stopFlush.hold(games.getValue(stopFlushTable.rule).matchId)
        for (table in tables) {
            val game = games.getValue(table.rule)
            check("${table.botName} turns on automatic controls", AutotestServerTable.enableAutomaticControls(world(), game, bots.getValue(table.botName)))
        }
        profiled(tables.map { it to games.getValue(it.rule) }) {
            if (!check("Only one of the sprint trial and the tick acceleration is requested", !(sprintTrial && accelerationRequested))) return@profiled
            // 先記下伺服器：關服時存檔解除綁定後，停止仍要送到同一個伺服器。
            val server = worldTest().server
            val sprint = if (sprintTrial) {
                AutotestSprint(runCommand = { command -> runServerCommand(server, command) }, sprinting = { serverSprinting(server) }, budgetTicks = SPRINT_BUDGET_TICKS)
            } else {
                null
            }
            if (sprint != null) {
                val started = sprint.start()
                if (!check("The first match runs under /tick sprint", started == AutotestSprint.StartResult.STARTED, "$started")) {
                    timings += sprint.timing()
                    return@profiled
                }
                activeSprint = sprint
            }
            observeArrivals(label = "first match", games = tables.map { it to games.getValue(it.rule) }, ordinal = 0, sprint = sprint != null) { windowId ->
                if (accelerationRequested && !accelerateUntilReturned(server, tables.map { it to games.getValue(it.rule) }, label = "first match", windowId = windowId)) return@profiled
                try {
                    waitForMatchesToFinish(games, matchIndex = 0, heldForStopFlush = stopFlushTable.rule)
                } finally {
                    sprint?.let {
                        activeSprint = null
                        val stopped = it.stop()
                        timings += it.timing()
                        check("The /tick sprint of the first match is no longer running", stopped != AutotestSprint.StopResult.STOP_FAILED, "$stopped")
                    }
                }
            }
        }
        recordOutcomes(games, ordinal = 0, expectedReason = BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED)
        // sprint 試驗刻意縮短 AI 的等待時間，只記錄不檢查。
        checkAiDecisions(label = "first match", count = aiDecisions.read() - aiBefore, required = !sprintTrial)
    }

    /**
     * 記下一組牌局期間的 AI 決策次數；[required] 時另外檢查沒有任何決策改用固定命令。
     *
     * @param label 這組牌局的說明。
     * @param count 這組牌局期間的次數。
     * @param required 是否檢查。
     */
    private fun AutotestServerContext.checkAiDecisions(label: String, count: AutotestAiDecisionCounter.Count, required: Boolean = true) {
        timings += count.timing("$label AI decisions")
        if (required) check("No AI decision of the $label fell back to a fixed command", count.anomalies == 0L, "${count.byOutcome}")
    }

    /**
     * 牌局進行中（各桌已開局並要求自動操作，或等無人操作的牌局結束時），以刻加速等 [games] 的各桌回到房間，之後改回原速；
     * 牌譜封存收據由呼叫端在改回原速後等待。呼叫端確保沒有同時進行 sprint 試驗。
     *
     * @param server 這一段的伺服器；關服時存檔解除綁定後，改回刻速仍設定到同一個伺服器。
     * @param games 要等待的牌桌與它們進行中的牌局；任一桌推進中時以原速執行。
     * @param label 檢查名稱中的步驟說明，例如 `first match`。
     * @param windowId 所在的觀察窗口，回到原速的確認記在它底下。
     * @param observe 每次檢查是否回房前呼叫，供步驟記錄診斷資料。檢查以約 50 毫秒的實際時間輪詢，加速時兩次之間可能跨過許多刻。
     * @return 加速有開始、至少有一個刻間隔以加速刻速排程、沒有提早結束、各桌在時限內回到房間，而且確認改回原速時為 `true`；
     *   否則已記下失敗的檢查，呼叫端不再等待封存。
     */
    private suspend fun AutotestServerContext.accelerateUntilReturned(
        server: MinecraftServer,
        games: List<Pair<AutotestServerTable, Game>>,
        label: String,
        windowId: Uuid,
        observe: suspend () -> Unit = {},
    ): Boolean {
        val acceleration = AutotestAcceleration(
            vanilla = object : AutotestAcceleration.VanillaTickRate {
                override fun tickRate(): Float? = serverTickRate(server)

                override fun setTickRate(ticksPerSecond: Float): Boolean = setServerTickRate(server, ticksPerSecond)

                override fun sprinting(): Boolean? = serverSprinting(server)

                override fun frozen(): Boolean? = serverFrozen(server)
            },
            fastTicksPerSecond = ACCELERATED_TICKS_PER_SECOND,
            tickBudget = ACCELERATION_TICK_BUDGET,
        )
        val started = acceleration.start()
        if (!check("The $label runs with tick acceleration", started == AutotestAcceleration.StartResult.STARTED, "$started")) {
            timings += acceleration.timing()
            return false
        }
        activeAcceleration = ActiveAcceleration(
            acceleration = acceleration,
            gameIds = games.map { (_, game) -> game.id },
            label = label,
            windowId = windowId,
            outcome = {
                val outcomes = games.map { (table, game) -> table.rule to tickMatchReturn(game) }
                val failed = outcomes.firstNotNullOfOrNull { (rule, outcome) -> (outcome as? AutotestWaitOutcome.Failed)?.let { "$rule: ${it.reason}" } }
                when {
                    failed != null -> AutotestWaitOutcome.Failed(failed)
                    outcomes.all { it.second is AutotestWaitOutcome.Ready } -> AutotestWaitOutcome.Ready(Unit)
                    else -> AutotestWaitOutcome.Pending("Not returned: ${outcomes.filter { it.second is AutotestWaitOutcome.Pending }.map { it.first }}")
                }
            },
        )
        var returned = false
        var restored = false
        // 最後一次檢查時還沒回房的桌。
        var waiting = emptyList<String>()
        // 沒有回房的原因：回房途中被別場取代、牌桌不見等不可能再回房的情況。
        var failure: String? = null
        try {
            val result = awaitOutcome("every table of the $label back to its room") {
                observe()
                // 只供失敗時的說明；結果以刻結束時記下的為準，不取決於這裡在刻結束之前或之後檢查。
                waiting = games.filter { (_, game) -> matchReturn(game) !is AutotestWaitOutcome.Ready }.map { (table, _) -> table.rule }
                acceleration.waitOutcome()
            }
            returned = result is AutotestWaitResult.Ready
            failure = (result as? AutotestWaitResult.Failed)?.reason
        } finally {
            val stopped = acceleration.stop()
            activeAcceleration?.takeIf { it.acceleration === acceleration }?.awaitRestore(arrivals)
            restored = stopped == AutotestAcceleration.StopResult.RESTORED
            if (restored) restoredWindows += windowId
            // 改回失敗時保留，關服時再試一次並寫進關機那一步的報告。
            if (restored) activeAcceleration = null
            timings += acceleration.timing()
            check("The tick rate is back to normal after the $label", restored, "$stopped")
        }
        // 每一場是否真的有快刻抵達由主迴圈的觀察檢查（observeArrivals）；這裡只確認加速沒有提早結束。
        val ran = check("The $label acceleration did not end early", !acceleration.endedEarly, acceleration.timing().values.toString().takeIf { acceleration.endedEarly })
        return check("Every table of the $label returns to its room while accelerated", returned, "not returned at the last check $waiting: $failure".takeIf { !returned }) && ran && restored
    }

    /**
     * 以伺服器權限執行一道指令，不送出回饋。結果值的意義依指令而定；這裡只給 sprint 試驗使用，結果以原版的加速狀態確認。
     *
     * @param server 執行指令的伺服器。
     * @param command 指令，不含開頭的 `/`。
     * @return 原版的結果值。
     */
    private fun runServerCommand(server: MinecraftServer, command: String): Int = performCommand(server, server.createCommandSourceStack().withSuppressedOutput(), command)

    /**
     * 記下各桌這一場的終局（完成方式、原因、最後一局的局數與依座位順序的分數），供加速前後的執行互相比對。
     *
     * - 沒有終局事件、終局沒有局數、或有座位對不到分數時，記錄的檢查失敗。
     * - 指定 [expectedReason] 時，另檢查終局為正常完成且原因相同。
     *
     * @param games 各規則開局時的牌局。
     * @param ordinal 這些牌局是各自牌桌的第幾場，從 0 起算。
     * @param expectedReason 預期的終局原因；只記錄、不要求原因時為 null。
     */
    private fun AutotestServerContext.recordOutcomes(games: Map<String, Game>, ordinal: Int, expectedReason: String?) {
        for (table in tables) {
            val game = games.getValue(table.rule)
            val event = worldTest().endedMatches[game.matchId]
            val recorded = event?.let { recordOutcome(table, game, ordinal, it) }
            val complete = recorded?.round != null && recorded.scores != null
            val summary = recorded?.let { "${it.completion} ${it.reason} round ${it.round ?: "missing"} seat scores ${it.scores ?: "unmatched"}" }
            if (expectedReason == null) {
                check("The ${table.rule} match outcome is recorded for comparison", complete, summary)
            } else {
                check(
                    name = "The ${table.rule} match completes with $expectedReason; its outcome is recorded for comparison",
                    passed = complete && recorded.completion == MatchCompletion.COMPLETED.name && recorded.reason == expectedReason,
                    detail = summary,
                )
            }
        }
    }

    /**
     * 把一場的終局加進報告的每場證據。分數依開局座位（[MahjongPlayer.initialSeatIndex]）的順序排列，不受換位影響；
     * 名次清單有重複或缺少的玩家時沒有分數。
     *
     * @param table 牌桌。
     * @param game 開局或讀回時的牌局，提供座位順序。
     * @param ordinal 這是這張牌桌的第幾場，從 0 起算。
     * @param event 這一場的結束事件。
     * @return 記下的終局。
     */
    private fun AutotestServerContext.recordOutcome(table: AutotestServerTable, game: Game, ordinal: Int, event: MatchEndedEvent): AutotestOutcomeEvidence {
        val seats = game.tableState.players.map { it.initialSeatIndex to it.id }
        val outcome = AutotestOutcomeEvidence(
            rule = table.rule,
            ordinal = ordinal,
            matchId = game.matchId.toString(),
            step = stepId,
            completion = event.completion.name,
            reason = event.reasonId,
            round = event.roundContext?.roundNumber,
            scores = seatOrderedScores(seats, event.standings.map { it.playerId to it.score }),
        )
        outcomeEvidence += outcome
        return outcome
    }

    /**
     * 登記這些牌局要寫進報告的 AI 決策區段。場次已在開局前以 [AutotestAiDecisionCounter.track] 登記。
     *
     * @param games 各規則開局時的牌局，可以只有部分牌桌。
     * @param ordinal 這些牌局是各自牌桌的第幾場，從 0 起算。
     * @param step 區段所屬的步驟。
     * @param segment 區段涵蓋的期間。
     */
    private fun planAiSegments(games: Map<String, Game>, ordinal: Int, step: String, segment: AutotestAiSegment) {
        for ((rule, game) in games) plannedAiSegments += PlannedAiSegment(rule, ordinal, game.matchId, step, segment)
    }

    /**
     * 等待室管理的物件：日麻桌的房間提示指派給不存在的牌桌時移除自己，指派給這張還在等待的牌桌時保留。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.checkRoomOwnedCleanup(server: MinecraftServer) {
        val table = role(scenario.roles.ownership)
        checkOwnership(server, table, matchId = null, ownedEntities = { tableId, _ -> listOf("lobby info" to lobbyInfo(server, table, tableId)) })
    }

    /**
     * 對局管理的物件：指派給不存在的牌桌，或同一張牌桌已換掉的場次時移除自己；指派給日麻桌進行中的那一場時保留。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.checkGameOwnedCleanup(server: MinecraftServer) {
        val table = role(scenario.roles.ownership)
        val matchId = world().authoritativeStore.state.value.games[checkNotNull(table.tableId)]?.matchId
        if (!check("${table.botName} has a running match", matchId != null)) return
        checkOwnership(server, table, matchId = matchId) { tableId, ownerMatchId ->
            val level = server.overworld()
            listOf(
                "tile" to ManagedTileEntityIds.create(level, tableId, ownerMatchId, Uuid.random()),
                "point stick" to MahjongScoringStickEntity(world = level).apply { assignMatchOwner(tableId, ownerMatchId) },
                "round info" to MahjongRoundInfoEntity(world = level).apply { assignToTable(tableId, ownerMatchId) },
                "player info" to MahjongPlayerInfoEntity(world = level).apply { assignToTable(tableId, ownerMatchId, table.position) },
                "tile selection confirm button" to MahjongTileSelectionConfirmEntity(world = level).apply {
                    assignToHolder(
                        tableId = tableId,
                        matchId = ownerMatchId,
                        playerId = AutotestBotPlayer.playerIdOf(table.botName),
                        segmentIndex = 0,
                        isPrimary = true,
                    )
                },
            )
        }
    }

    /**
     * 在牌桌上方生成幾組相同種類的物件，前幾組的擁有者已不在，應在第一個遊戲刻移除自己；最後一組指派給 [table] 目前的擁有者，
     * 應保留，檢查後移除，不影響之後的步驟。從存檔載入的遺留物件走同一條檢查。
     *
     * - 指派給不存在的牌桌。
     * - [matchId] 不為 null 時，再加一組指派給 [table] 但屬於另一場的物件。
     *
     * 屬於目前場次的物件在那一場結束後自己移除，見開局退休的客戶端自動測試。
     *
     * @param server 目前伺服器。
     * @param table 擁有者還在的牌桌。
     * @param matchId [table] 目前的場次。等待室管理的物件不屬於場次，為 null。
     * @param ownedEntities 依牌桌識別碼與場次建立各種物件，以名稱標示。
     */
    private suspend fun AutotestServerContext.checkOwnership(
        server: MinecraftServer,
        table: AutotestServerTable,
        matchId: Uuid?,
        ownedEntities: (Uuid, Uuid) -> List<Pair<String, Entity>>,
    ) {
        val level = server.overworld()
        val tableId = checkNotNull(table.tableId)
        val orphans = ownedEntities(Uuid.random(), Uuid.random()).map { (name, entity) -> "$name of a missing table" to entity } +
            matchId?.let { ownedEntities(tableId, Uuid.random()) }.orEmpty().map { (name, entity) -> "$name of a replaced match" to entity }
        val owned = ownedEntities(tableId, matchId ?: Uuid.random())
        for ((name, entity) in orphans + owned) {
            entity.moveTo(table.position.x + 0.5, table.position.y + CLEANUP_SPAWN_HEIGHT, table.position.z + 0.5, 0f, 0f)
            check("A $name enters the world", level.addFreshEntity(entity))
        }
        // 遊戲刻在呼叫 tick 前遞增 tickCount，到 2 時第一個遊戲刻的檢查已經跑過；之後還在就不會自己移除。
        for ((name, entity) in orphans) {
            awaitCheck("A leftover $name removes itself", "the leftover $name to remove itself") {
                when {
                    entity.isRemoved -> AutotestWaitOutcome.Ready(Unit)
                    entity.tickCount >= 2 -> AutotestWaitOutcome.Failed("It ticked without removing itself")
                    else -> AutotestWaitOutcome.Pending("tick ${entity.tickCount}")
                }
            }
        }
        for ((name, entity) in owned) {
            awaitCheck("A $name whose owner still exists stays", "the $name's first ownership check") {
                when {
                    entity.isRemoved -> AutotestWaitOutcome.Failed("It removed itself")
                    entity.tickCount >= 2 -> AutotestWaitOutcome.Ready(Unit)
                    else -> AutotestWaitOutcome.Pending("tick ${entity.tickCount}")
                }
            }
            entity.discard()
        }
    }

    /**
     * 建立指派給 [tableId] 的房間提示，位置檢查用 [table] 的控制方塊。
     *
     * @param server 目前伺服器。
     * @param table 控制方塊所在的牌桌。
     * @param tableId 指派的牌桌識別碼。
     * @return 房間提示。
     */
    private fun lobbyInfo(server: MinecraftServer, table: AutotestServerTable, tableId: Uuid): Entity = MahjongLobbyInfoEntity(world = server.overworld()).apply { assignToTable(tableId, table.position) }

    /** 三張牌桌再開一場，等各桌機器人的決策時間都開始倒數。 */
    private suspend fun AutotestServerContext.startSecondMatch() {
        // 機器人都坐莊家位置，各桌第一個要做決定的就是它；牌局停在等機器人決定，記錄後到關機前不會再前進。
        // 其他家坐莊時，可能在機器人輪到之前就讓這一場結束（例如九種九牌），或在記錄之後才做動作（例如拔北）。
        secondMatchAiStart = aiDecisions.read()
        val games = startMatches(matchIndex = 1, botsAsDealers = true) ?: return
        planAiSegments(games, ordinal = 1, step = AutotestServerScenario.shutdownStep(PHASE_START), segment = AutotestAiSegment.BEFORE_RESTART)
        for (table in tables) {
            awaitDecisionTimer("${table.botName}'s decision time is counting down", games.getValue(table.rule), bots.getValue(table.botName).playerId())
        }
    }

    /**
     * 旁觀的機器人到場後，三位房主離線：各桌應暫停且局況顯示暫停提示。房主重新加入後各桌應從暫停前的剩餘時間繼續。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.pauseWhileOffline(server: MinecraftServer) {
        val watcher = joinSpectator(server)
        tables.forEach { AutotestBotPlayer.leave(bots.getValue(it.botName)) }
        check("The table bots are offline", tables.all { server.playerList.getPlayer(bots.getValue(it.botName).uuid) == null })
        val paused = checkPaused(server)
        joinBots(server)
        if (paused != null) checkResumed(server, paused)
        AutotestBotPlayer.leave(watcher)
    }

    /**
     * 第二段開機後房主機器人還沒加入：旁觀的機器人到場，確認各桌仍在暫停。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.checkPausedAfterRestart(server: MinecraftServer) {
        spectator = joinSpectator(server)
        pausedAfterRestart = checkPaused(server)
    }

    /**
     * 房主機器人重新加入後，確認各桌從暫停前的剩餘時間繼續，旁觀的機器人離開。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.checkResumedAfterRestart(server: MinecraftServer) {
        val paused = pausedAfterRestart
        if (check("The matches were paused before the bots rejoined", paused != null)) checkResumed(server, checkNotNull(paused))
        spectator?.let(AutotestBotPlayer::leave)
    }

    /**
     * 讓沒有入座的機器人加入，站到情境指定的旁觀牌桌前。有玩家在附近時，牌桌一帶才會持續運作，局況顯示才會更新。
     *
     * @param server 目前伺服器。
     * @return 旁觀的機器人。
     */
    private fun AutotestServerContext.joinSpectator(server: MinecraftServer): ServerPlayer {
        val watcher = AutotestBotPlayer.join(server, SPECTATOR_NAME)
        val standing = role(scenario.roles.spectator).standingPosition
        watcher.teleportTo(watcher.serverLevel(), standing.x, standing.y, standing.z, 0f, 30f)
        check("The spectator bot is online", server.playerList.getPlayer(watcher.uuid) === watcher)
        return watcher
    }

    /**
     * 確認所有房主都離線時各桌暫停：局況顯示暫停提示，累計暫停 [PAUSE_HOLD] 後牌局與房主的決策時間都沒有前進。
     *
     * @param server 目前伺服器。
     * @return 各桌暫停時房主剩下的決策時間，以牌桌規則索引。有檢查沒通過時為 null。
     */
    private suspend fun AutotestServerContext.checkPaused(server: MinecraftServer): Map<String, Pair<Duration, Duration>>? {
        for (table in tables) {
            val tableId = checkNotNull(table.tableId)
            val botId = AutotestBotPlayer.playerIdOf(table.botName)
            val matchId = world().gameRepository.getGame(tableId)?.matchId
            if (!check("The ${table.rule} table has a match to pause", matchId != null) || matchId == null) return null
            // 暫停時計時器停止，剩下的時間改由牌局保存。
            val stopped = awaitWhileMatch("The ${table.rule} match pauses while every seated player is offline", tableId, matchId) {
                world().offlineMatchPause.isPaused(tableId) && world().decisionTimerManager.getStatuses(tableId)[botId] == null
            }
            if (!stopped) return null
            awaitWhileMatch("The ${table.rule} round info shows the pause", tableId, matchId) { roundInfo(server, table)?.offlinePaused == true }
        }
        val before = tables.associate { table -> table.rule to pausedState(table) }
        val matches = tables.associate { table -> table.rule to world().gameRepository.getGame(checkNotNull(table.tableId))?.matchId }
        val held = awaitCheck("Every match stays paused for $PAUSE_HOLD", "every match to stay paused for $PAUSE_HOLD") {
            val states = tables.map { table ->
                val tableId = checkNotNull(table.tableId)
                val game = world().gameRepository.getGame(tableId)
                val start = checkNotNull(before[table.rule]).pauseElapsed
                when {
                    game == null || game.matchId != matches[table.rule] -> AutotestWaitOutcome.Failed("The ${table.rule} match left the table")
                    !world().offlineMatchPause.isPaused(tableId) -> AutotestWaitOutcome.Failed("The ${table.rule} match is no longer paused")
                    game.offlinePauseElapsed >= start + PAUSE_HOLD -> AutotestWaitOutcome.Ready(Unit)
                    else -> AutotestWaitOutcome.Pending("${table.rule} paused for ${game.offlinePauseElapsed - start}")
                }
            }
            states.firstOrNull { it is AutotestWaitOutcome.Failed } ?: states.firstOrNull { it is AutotestWaitOutcome.Pending } ?: AutotestWaitOutcome.Ready(Unit)
        }
        if (held == null) return null
        var unchanged = true
        for (table in tables) {
            val earlier = checkNotNull(before[table.rule])
            val later = pausedState(table)
            val sameProgress = later.fingerprint == earlier.fingerprint
            check("The ${table.rule} match does not move while paused", sameProgress, "before ${earlier.fingerprint}, after ${later.fingerprint}")
            val sameTime = later.time != null && later.time == earlier.time
            check("${table.botName}'s decision time does not run down while paused", sameTime, "before ${earlier.time}, after ${later.time}")
            unchanged = unchanged && sameProgress && sameTime
        }
        return if (unchanged) before.mapValues { checkNotNull(it.value.time) } else null
    }

    /**
     * 確認房主重新加入後各桌恢復：不再暫停、局況顯示移除暫停提示，房主的決策時間從暫停前剩下的時間繼續倒數。
     *
     * @param server 目前伺服器。
     * @param paused 各桌暫停時房主剩下的決策時間，以牌桌規則索引。
     */
    private suspend fun AutotestServerContext.checkResumed(server: MinecraftServer, paused: Map<String, Pair<Duration, Duration>>) {
        for (table in tables) {
            val tableId = checkNotNull(table.tableId)
            val botId = AutotestBotPlayer.playerIdOf(table.botName)
            val matchId = world().gameRepository.getGame(tableId)?.matchId
            if (!check("The ${table.rule} table has a paused match", matchId != null) || matchId == null) continue
            val resumed = awaitWhileMatch("The ${table.rule} match resumes after its player rejoins", tableId, matchId) {
                !world().offlineMatchPause.isPaused(tableId) && world().decisionTimerManager.getStatuses(tableId)[botId] != null
            }
            if (!resumed) continue
            awaitWhileMatch("The ${table.rule} round info hides the pause", tableId, matchId) { roundInfo(server, table)?.offlinePaused == false }
            val base = checkNotNull(paused[table.rule]).first
            val now = world().decisionTimerManager.getStatuses(tableId)[botId]?.time?.baseRemaining
            check(
                name = "${table.botName}'s decision time continues from where it paused",
                passed = now != null && now in (base - TIME_TOLERANCE)..base,
                detail = "paused at $base, now $now",
            )
        }
    }

    /**
     * 一張牌桌目前的牌局進度、房主剩下的決策時間與累計暫停時間。
     *
     * @param table 牌桌。
     * @return 目前的狀態。
     */
    private suspend fun pausedState(table: AutotestServerTable): AutotestPausedState {
        val tableId = checkNotNull(table.tableId)
        val game = world().gameRepository.getGame(tableId)
        return AutotestPausedState(
            fingerprint = game?.let(AutotestServerTable::fingerprint),
            time = decisionTime(tableId, AutotestBotPlayer.playerIdOf(table.botName)),
            pauseElapsed = game?.offlinePauseElapsed ?: Duration.ZERO,
        )
    }

    /**
     * 玩家剩下的決策時間。計時中取計時器的時間；計時器停止時取牌局保存、而且仍屬於玩家目前計時決策的基本時間，以及保存的保留時間。
     *
     * @param tableId 牌桌識別碼。
     * @param playerId 玩家識別碼。
     * @return 剩下的基本時間與保留時間。都查不到時為 null。
     */
    private suspend fun decisionTime(tableId: Uuid, playerId: Uuid): Pair<Duration, Duration>? {
        val game = world().gameRepository.getGame(tableId)
        val status = world().decisionTimerManager.getStatuses(tableId)[playerId]?.time
        val base = status?.baseRemaining ?: game?.let { current ->
            current.interruptedBaseByPlayerId[playerId]?.takeIf { it.decision == world().decisionAuthorityResolver.resolve(current)[playerId] }?.base
        }
        val reserve = status?.reserveRemaining ?: game?.remainingReserveByPlayerId?.get(playerId)
        return if (base != null && reserve != null) base to reserve else null
    }

    /**
     * 找出牌桌的局況顯示。
     *
     * @param server 目前伺服器。
     * @param table 牌桌。
     * @return 局況顯示。找不到時為 null。
     */
    private fun roundInfo(server: MinecraftServer, table: AutotestServerTable): MahjongRoundInfoEntity? = server.overworld()
        .getEntitiesOfClass(MahjongRoundInfoEntity::class.java, AABB(table.position).inflate(ROUND_INFO_SEARCH_RADIUS)) { it.managedTableId == table.tableId }
        .firstOrNull()

    /** 記下各桌的牌局進度、指定牌桌房主剩下的決策時間、坐在等待室的機器人與碰撞檢查用的牌，供第二段比對。 */
    private suspend fun AutotestServerContext.interruptSecondMatch() {
        val timed = role(scenario.roles.decisionTimer)
        val tableId = checkNotNull(timed.tableId)
        val botId = bots.getValue(timed.botName).playerId()
        val status = checkNotNull(world().decisionTimerManager.getStatuses(tableId)[botId]).time
        val records = tables.map { table ->
            val game = checkNotNull(world().gameRepository.getGame(checkNotNull(table.tableId)))
            val location = worldTest().server.overworld().toTableLocation(table.position)
            AutotestServerTableRecord(
                rule = table.rule,
                tableId = game.id.toString(),
                botName = table.botName,
                matchId = game.matchId.toString(),
                roomPlayerIds = game.roomPlayerIds.map { it.toString() },
                fingerprint = AutotestServerTable.fingerprint(game),
                dimension = location.dimensionId,
                x = location.x,
                y = location.y,
                z = location.z,
            )
        }
        check("Every table has a match in progress", records.size == tables.size)
        val spawn = ChunkPos(worldTest().server.overworld().sharedSpawnPos)
        val handoff = Uuid.random().toString()
        val record = AutotestServerRestartRecord(
            schema = AutotestServerRestartRecord.SCHEMA,
            runId = evidence.runId,
            target = target(),
            handoffId = handoff,
            tables = records,
            decision = AutotestServerDecisionRecord(
                tableId = tableId.toString(),
                playerId = botId.toString(),
                baseRemainingMillis = status.baseRemaining.inWholeMilliseconds,
                reserveRemainingMillis = status.reserveRemaining.inWholeMilliseconds,
            ),
            spawnChunkX = spawn.x,
            spawnChunkZ = spawn.z,
            collisionTile = checkNotNull(collisionConfig.recordedTile).toString(),
            waitingSeat = AutotestServerSeatRecord(tableId = checkNotNull(waitingSeat.tableId).toString(), playerId = checkNotNull(waitingSeatBotId).toString()),
        )
        Files.writeString(outputDirectory.resolve(RESTART_JSON), JSON.encodeToString(AutotestServerRestartRecord.serializer(), record))
        handoffId = handoff
    }

    /**
     * 讓一位機器人在第四張牌桌開房、坐在等待室，並把離線政策改成立即離開，留到關機（不恢復設定）。
     *
     * - 先以另一位機器人作對照：它加入同一個等待室後正常離線，依政策立即離開。
     * - 之後只有開房的機器人留在等待室，關機時被原版中斷；關服造成的離線不套用政策，第二段讀回時席位仍在。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.sitInWaitingRoom(server: MinecraftServer) {
        val host = AutotestBotPlayer.join(server, waitingSeat.botName)
        waitingSeatBotId = host.playerId()
        val tableId = waitingSeat.place(host)
        if (!check("${waitingSeat.botName} places a table", tableId != null)) return
        val id = checkNotNull(tableId)
        if (!awaitTableLocated("The waiting seat table location is registered", waitingSeat, id)) return
        if (!awaitRoomOperation("${waitingSeat.botName} opens a room", AutotestServerTable.rooms(world()).createFromScreen(id, host)) { world().roomRepository.getRoom(id)?.playerIds?.contains(host.playerId()) == true }) return
        world().configState.replace(world().configState.current.copy(disconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY))

        val guest = AutotestBotPlayer.join(server, WAITING_SEAT_GUEST)
        waitingSeat.approach(guest)
        if (!awaitRoomOperation("A guest joins the waiting room", AutotestServerTable.rooms(world()).joinFromScreen(id, guest)) { world().roomRepository.getRoom(id)?.playerIds?.contains(guest.playerId()) == true }) return
        // 診斷：記下這次離線送到存檔的清理類與業務類處理時，玩家表中是否仍是同一條連線。
        val disconnects = mutableListOf<String>()
        val runtime = checkNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))
        runtime.events.withEntryKind(WorldEntryKind.CLEANUP).onPlayerDisconnect { player ->
            if (player.uuid == guest.uuid) disconnects += "cleanup(listed=${player.server.playerList.getPlayer(player.uuid)?.let { it.connection === player.connection }})"
        }
        runtime.events.onPlayerDisconnect { player -> if (player.uuid == guest.uuid) disconnects += "business(${runtime.admission})" }
        AutotestBotPlayer.leave(guest)
        awaitCheck("A normal disconnect leaves the waiting room immediately", "the disconnected guest to leave the waiting room") {
            val members = world().roomRepository.getRoom(id)?.playerIds
            when {
                members == null -> AutotestWaitOutcome.Failed("The waiting room is gone; events $disconnects")
                guest.playerId() !in members -> AutotestWaitOutcome.Ready(Unit)
                else -> AutotestWaitOutcome.Pending("events $disconnects, room $members, data available ${world().dataStatus.isMahjongAvailable}")
            }
        }
        check("The host still sits in the waiting room before shutdown", world().roomRepository.getRoom(id)?.playerIds?.contains(host.playerId()) == true)
        check("The disconnect policy is to leave immediately before shutdown", world().configState.current.disconnectedPlayerPolicy == DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY)
        // 排到玩家清單第一位，關服時一定會被原版中斷，再觀察這次離線只送到清理類處理。
        // 有的載入器對外只給唯讀的玩家清單，改動背後那份可變清單。
        val players = mutablePlayerList(server)
        val index = players.indexOf(host)
        if (!check("The host is in the player list", index >= 0)) return
        Collections.swap(players, 0, index)
        with(shutdownOrder) { armFor(host) }
    }

    /**
     * 取得玩家表背後那份可變的玩家清單。原版直接回傳它；有的載入器對外改回傳唯讀檢視，這時從欄位中找出同樣內容的可變清單。
     *
     * @param server 目前伺服器。
     * @return 與 `playerList.players` 內容相同、可以改動順序的清單。
     */
    private fun mutablePlayerList(server: MinecraftServer): MutableList<ServerPlayer> {
        val view = server.playerList.players
        @Suppress("UNCHECKED_CAST") // 玩家表欄位中與檢視內容相同的清單就是玩家清單。
        return generateSequence<Class<*>>(server.playerList.javaClass) { it.superclass }
            .flatMap { type -> type.declaredFields.asSequence() }
            .filter { MutableList::class.java.isAssignableFrom(it.type) }
            .mapNotNull { field -> field.apply { isAccessible = true }.get(server.playerList) as? MutableList<ServerPlayer> }
            .firstOrNull { list -> list !== view && list == view && list.javaClass.name.startsWith("java.util.ArrayList") }
            ?: view as MutableList<ServerPlayer>
    }

    /** 第二段在任何機器人加入之前確認：關機時仍在線的等待室席位讀回後仍在。 */
    private suspend fun AutotestServerContext.checkWaitingSeatKept() {
        val seat = checkNotNull(readRecord()).waitingSeat
        val room = world().roomRepository.getRoom(Uuid.parse(seat.tableId))
        check("The waiting room survives the restart", room != null, seat.tableId)
        check("The seat of the player online at shutdown survives the restart", room?.playerIds?.contains(Uuid.parse(seat.playerId)) == true, "${room?.playerIds}")
    }

    /** 第二段開機時立刻取得讀回的牌局與決策時間。 */
    private fun captureRestored() {
        val record = runCatching { readRecord() }.getOrNull() ?: return
        runBlocking {
            restoredGames = record.tables.associate { it.tableId to world().gameRepository.getGame(Uuid.parse(it.tableId)) }
            val decision = record.decision
            restoredDecision = decisionTime(Uuid.parse(decision.tableId), Uuid.parse(decision.playerId))
        }
    }

    /** 比對讀回的牌局、房間成員與決策時間。 */
    private fun AutotestServerContext.checkRestored() {
        val read = runCatching { readRecord() }
        val failure = read.exceptionOrNull()
        val readable = check(
            name = "The restart record belongs to this run, target and handoff",
            passed = failure == null,
            detail = failure?.message ?: read.getOrNull()?.let { "schema ${it.schema}, run ${it.runId}, target ${it.target}, handoff ${it.handoffId}" },
        )
        val record = read.getOrNull()
        if (!readable || !check("The first phase left its records", record != null) || record == null) return
        for (table in record.tables) {
            val game = restoredGames[table.tableId]
            if (!check("The ${table.rule} match is restored", game != null && game.matchId.toString() == table.matchId)) continue
            val restored = checkNotNull(game)
            check("The ${table.rule} room members are restored", restored.roomPlayerIds.map { it.toString() } == table.roomPlayerIds)
            val fingerprint = AutotestServerTable.fingerprint(restored)
            val same = fingerprint == table.fingerprint
            check("The ${table.rule} match progress is restored", same, "before ${table.fingerprint}, after $fingerprint".takeUnless { same })
        }
        val decision = record.decision
        val restored = restoredDecision
        val base = decision.baseRemainingMillis.milliseconds
        val reserve = decision.reserveRemainingMillis.milliseconds
        check(
            name = "The bot's remaining decision time is restored",
            passed = restored != null && restored.first in (base - TIME_TOLERANCE)..base && restored.second in (reserve - TIME_TOLERANCE)..reserve,
            detail = "before base $base reserve $reserve, after ${restored?.first} ${restored?.second}",
        )
    }

    /** 機器人重新開自動操作，等三場都打完並封存進牌譜。 */
    private suspend fun AutotestServerContext.finishMatches() {
        val games = tables.associate { table -> table.rule to table.tableId?.let { world().gameRepository.getGame(it) } }
        if (!check("Every match is still in progress", games.values.all { it != null })) return
        for (table in tables) {
            val game = checkNotNull(games[table.rule])
            check("${table.botName} turns on automatic controls again", AutotestServerTable.enableAutomaticControls(world(), game, bots.getValue(table.botName)))
        }
        val started = games.mapValues { checkNotNull(it.value) }
        profiled(tables.map { it to started.getValue(it.rule) }) {
            observeArrivals(label = "resumed matches", games = tables.map { it to started.getValue(it.rule) }, ordinal = 1) { windowId ->
                val accelerated = accelerationRequested &&
                    accelerateUntilReturned(worldTest().server, tables.map { it to started.getValue(it.rule) }, label = "resumed matches", windowId = windowId)
                if (accelerationRequested && !accelerated) return@profiled
                waitForMatchesToFinish(started, matchIndex = 1)
            }
        }
        recordOutcomes(started, ordinal = 1, expectedReason = null)
        val beforeRestart = earlierResults.flatMap { it.timings }.firstOrNull { it.name == SECOND_MATCH_BEFORE_RESTART }?.let(AutotestAiDecisionCounter.Count::fromTiming)
        if (!check("The AI decisions of the matches before the restart were recorded", beforeRestart != null)) return
        checkAiDecisions(label = "resumed matches", count = checkNotNull(beforeRestart) + (aiDecisions.read() - resumedAiStart))
    }

    /**
     * 情境指定的牌桌再開一場，等房主的決策時間開始倒數後，把暫停時限縮短並讓房主離線：這一場應以所有玩家離線過久中止，終局寫進報告。
     * 房主之後重新加入。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.abortAfterOfflineLimit(server: MinecraftServer) {
        val table = role(scenario.roles.offlineTimeout)
        val bot = bots.getValue(table.botName)
        val game = startMatch(table, matchIndex = 2) ?: return
        if (!awaitDecisionTimer("${table.botName}'s decision time is counting down", game, bot.playerId())) return
        withServerConfig({ it.copy(offlinePauseTimeout = OFFLINE_LIMIT) }) {
            AutotestBotPlayer.leave(bot)
            if (awaitMatchEnded("The ${table.rule} match ends once its seated player has been offline for $OFFLINE_LIMIT", game)) {
                val event = checkNotNull(worldTest().endedMatches[game.matchId])
                // 這一場沒有窗口、AI 區段與牌譜；終局寫進報告，比對時確認它以所有玩家離線中止。
                recordOutcome(table, game, ordinal = 2, event)
                check(
                    name = "The match is aborted because every seated player was offline",
                    passed = event.completion == MatchCompletion.ABORTED && event.reasonId == GameAbortReasonIds.PLAYERS_OFFLINE,
                    detail = "${event.completion} ${event.reasonId}",
                )
                awaitReturn("The ${table.rule} table returns to its room", game)
            }
        }
        bots[table.botName] = AutotestBotPlayer.join(server, table.botName).also(table::approach)
    }

    /**
     * 負責無人操作結束的牌桌（只支援三人麻將）的 AI 換成兩位機器人玩家，改打東風場、思考時間改為 1 秒，連續無人操作的局數設為 1，三位都不操作：這一場應打完
     * 第一局就以連續無人操作正常結束，並封存進牌譜。
     *
     * @param server 目前伺服器。
     */
    private suspend fun AutotestServerContext.endInactiveMatch(server: MinecraftServer) {
        val table = role(scenario.roles.inactiveEnd)
        val tableId = checkNotNull(table.tableId)
        val host = bots.getValue(table.botName)
        val guestNames = scenario.idleGuests
        for (aiId in checkNotNull(world().roomRepository.getRoom(tableId)).aiPlayerIds) {
            if (!awaitRoomOperation("AI player $aiId leaves the ${table.rule} room", AutotestServerTable.rooms(world()).kick(host, aiId)) { world().roomRepository.getRoom(tableId)?.aiPlayerIds?.contains(aiId) == false }) return
        }
        val current = checkNotNull(world().roomRepository.getRoom(tableId)).gameConfig
        val ruleConfig = current.ruleConfig
        if (!check("The idle match table uses the three-player riichi settings", ruleConfig is ThreePlayerRiichiRuleConfig, ruleConfig::class.simpleName)) return
        if (!check("There is a guest bot for every other seat", guestNames.size == ruleConfig.maxPlayers - 1, "$guestNames")) return
        // 預設只打一局，打完規則就結束整場。改成東風場，第一局之後規則還要繼續，才看得出是因為無人操作而結束。
        val config = current.copy(
            ruleConfig = (ruleConfig as ThreePlayerRiichiRuleConfig).copy(gameLength = RiichiGameLength.East),
            flowConfig = current.flowConfig.copy(timeControl = ActionTimeControl.Custom(base = INACTIVE_BASE_TIME, reserve = Duration.ZERO)),
        )
        val configured = awaitRoomOperation("The ${table.rule} room plays an East round with a $INACTIVE_BASE_TIME decision time", AutotestServerTable.rooms(world()).updateConfig(host, config)) {
            AutotestServerTable.hasConfig(world(), tableId, config)
        }
        if (!configured) return
        val guests = guestNames.map { name -> AutotestBotPlayer.join(server, name).also(table::approach) }
        // 逐一加入並等到進房，座位順序才固定，各次執行的牌譜可以比對。
        for ((name, guest) in guestNames.zip(guests)) {
            val joined = awaitRoomOperation("$name joins the ${table.rule} room", AutotestServerTable.rooms(world()).joinFromScreen(tableId, guest)) {
                world().roomRepository.getRoom(tableId)?.humanPlayerIds?.contains(guest.playerId()) == true
            }
            if (!joined) return
        }
        for ((name, guest) in guestNames.zip(guests)) {
            val ready = awaitRoomOperation("$name is ready", AutotestServerTable.rooms(world()).ready(guest)) {
                world().roomRepository.getRoom(tableId)?.readyPlayerIds?.contains(guest.playerId()) == true
            }
            if (!ready) return
        }
        withServerConfig({ it.copy(inactiveRoundLimit = 1) }) {
            val aiBefore = aiDecisions.read()
            val game = startMatch(table, matchIndex = 2) ?: return@withServerConfig
            planAiSegments(mapOf(table.rule to game), ordinal = 2, step = stepId, segment = AutotestAiSegment.WHOLE)
            val names = (guestNames + table.botName).associateBy(AutotestBotPlayer::playerIdOf)
            val activityByRound = linkedMapOf<Int, String>()
            profiled(listOf(table to game)) {
                // 每個觀測到的局最後一次看到的操作紀錄，檢查沒通過時寫進報告。輪詢以實際時間進行，加速時可能漏掉某些局。
                val recordActivity: suspend () -> Unit = {
                    world().gameRepository.getGame(tableId)?.takeIf { it.matchId == game.matchId }?.let { current ->
                        val activity = current.roundActivity
                        activityByRound[current.tableState.roundSerial] = "active=${activity.activePlayerIds.map(names::get)} " +
                            "timedOut=${activity.timedOutPlayerIds.map(names::get)} streak=${current.inactiveRoundStreak}"
                    }
                }
                observeArrivals(label = "idle match", games = listOf(table to game), ordinal = 2) { windowId ->
                    val accelerated = accelerationRequested &&
                        accelerateUntilReturned(worldTest().server, listOf(table to game), label = "idle match", windowId = windowId, observe = recordActivity)
                    if (accelerationRequested && !accelerated) {
                        check("The idle match activity observed before the failure is recorded", true, "ended ${worldTest().endedMatches.containsKey(game.matchId)}; rounds $activityByRound")
                        return@profiled
                    }
                    if (!awaitMatchEnded("The ${table.rule} match of idle players ends", game, observe = recordActivity)) {
                        check("The idle match activity observed before the failure is recorded", true, "rounds $activityByRound")
                        return@profiled
                    }
                }
                val event = checkNotNull(worldTest().endedMatches[game.matchId])
                check(
                    name = "The match ends normally because nobody acted for a round",
                    passed = event.completion == MatchCompletion.COMPLETED && event.reasonId == BuiltInMatchEndReasonIds.PLAYERS_INACTIVE,
                    detail = "${event.completion} ${event.reasonId}; rounds $activityByRound",
                )
                val outcome = recordOutcome(table, game, ordinal = 2, event)
                check(
                    name = "The ${table.rule} match outcome is recorded for comparison",
                    passed = outcome.round != null && outcome.scores != null,
                    detail = "round ${outcome.round ?: "missing"} seat scores ${outcome.scores ?: "unmatched"}",
                )
                if (checkArchived("The ${table.rule} match is archived", game.matchId)) recordReplay(table, game.matchId, matchIndex = 2)
            }
            checkAiDecisions(label = "idle match", count = aiDecisions.read() - aiBefore)
        }
    }

    /**
     * 一張牌桌由房主機器人坐莊開局，等牌局開始。
     *
     * @param table 牌桌。
     * @param matchIndex 這張牌桌的第幾場對局，從 0 起算，決定這一場使用的固定種子。
     * @return 開始的牌局。沒有開局時為 null。
     */
    private suspend fun AutotestServerContext.startMatch(table: AutotestServerTable, matchIndex: Int): Game? {
        val tableId = checkNotNull(table.tableId)
        val bot = bots.getValue(table.botName)
        table.approach(bot)
        val members = checkNotNull(world().roomRepository.getRoom(tableId)).playerIds
        val matchId = Uuid.random()
        // 在這一場的決策可能開始之前登記，它的 AI 決策從頭分開累計。呼叫端決定是否把它寫進報告的每場證據，例如離線過久中止的那一場不寫。
        aiDecisions.track(tableId, matchId)
        val job = AutotestServerTable.rooms(world()).start(player = bot, seatOrder = listOf(bot.playerId()) + (members - bot.playerId()), matchSeed = table.matchSeed(matchIndex), matchId = matchId)
        return startedMatch("The ${table.rule} table starts a match", tableId, matchId, job)
    }

    /**
     * 暫時改用另一份伺服器設定執行 [block]，結束後恢復原本的設定。
     *
     * @param change 由目前設定得到暫時的設定。
     * @param block 使用暫時設定的內容。
     */
    private inline fun withServerConfig(change: (MinecraftServerConfig) -> MinecraftServerConfig, block: () -> Unit) {
        val original = world().configState.current
        world().configState.replace(change(original))
        try {
            block()
        } finally {
            world().configState.replace(original)
        }
    }

    /**
     * 三張牌桌由機器人照玩家流程開局，等牌局都開始。
     *
     * @param matchIndex 各桌的第幾場對局，從 0 起算，決定這一場使用的固定種子。
     * @param botsAsDealers 為 true 時各桌的機器人坐莊家位置，其他人照房間順序。為 false 時全部照種子排座。
     * @return 各規則的牌局。有牌桌沒有開局時為 null。
     */
    private suspend fun AutotestServerContext.startMatches(matchIndex: Int, botsAsDealers: Boolean = false): Map<String, Game>? {
        // 各桌先全部排入開局再等，三桌的開局同時進行。
        val starts = mutableListOf<Triple<AutotestServerTable, Uuid, Job?>>()
        for (table in tables) {
            val bot = bots.getValue(table.botName)
            table.approach(bot)
            val seatOrder = if (botsAsDealers) {
                val members = checkNotNull(world().roomRepository.getRoom(checkNotNull(table.tableId))).playerIds
                listOf(bot.playerId()) + (members - bot.playerId())
            } else {
                null
            }
            val matchId = Uuid.random()
            // 在這一場的決策可能開始之前登記，它的 AI 決策從頭分開累計。
            aiDecisions.track(checkNotNull(table.tableId), matchId)
            starts += Triple(table, matchId, AutotestServerTable.rooms(world()).start(player = bot, seatOrder = seatOrder, matchSeed = table.matchSeed(matchIndex), matchId = matchId))
        }
        val games = starts.map { (table, matchId, job) -> table.rule to startedMatch("The ${table.rule} table starts a match", checkNotNull(table.tableId), matchId, job) }
        if (!check("Every table starts a match", games.all { it.second != null })) return null
        return games.associate { (rule, game) -> rule to checkNotNull(game) }
    }

    /**
     * 等各桌這一場打完回到房間，並封存進牌譜，再記下各場牌譜的指紋。
     *
     * @param games 各規則開局時的牌局。
     * @param matchIndex 各桌的第幾場對局，從 0 起算。
     * @param heldForStopFlush 最後一筆交易留到關服才寫入的牌桌規則：只確認那筆交易已留下，封存與指紋在第二段確認。沒有時為 null。
     */
    private suspend fun AutotestServerContext.waitForMatchesToFinish(games: Map<String, Game>, matchIndex: Int, heldForStopFlush: String? = null) {
        for (table in tables) {
            val game = games.getValue(table.rule)
            if (!awaitReturn("The ${table.rule} match finishes and returns to the room", game)) continue
            if (table.rule == heldForStopFlush) {
                // 回到房間的事件與回房在同一次寫入提交；留下的交易不會寫出，所以它一直在待寫事件中，直到被留住。
                // 留住要靠這次的寫入 session 繼續寫入；session 結束後不會再有背景寫入。
                val name = "The ${table.rule} match's return to the room is held for the stop flush"
                val sessionId = world().historyWriter.currentSessionId
                if (!check(name, sessionId != null, "no history session".takeIf { sessionId == null })) continue
                awaitCheck(name, "the stop flush to hold the return to the room") {
                    val pending = world().authoritativeStore.state.value.historyRecordingState.pendingEvents
                    when {
                        stopFlush.holdsTerminal() -> AutotestWaitOutcome.Ready(Unit)
                        world().historyWriter.currentSessionId != sessionId -> AutotestWaitOutcome.Failed("The history writer session $sessionId ended")
                        pending.none { it.matchId == game.matchId && it.fact == HistoryFact.ReturnedToRoom } ->
                            AutotestWaitOutcome.Failed("The match returned without a pending return-to-room event")
                        // 連線失敗時背景寫入停止而 session 仍在；其他錯誤保持連線並重試，繼續等。
                        else -> world().historyWriter.status().let { status ->
                            if (status.databaseConnected) {
                                AutotestWaitOutcome.Pending("Not held yet; storage paused ${status.storagePaused}, last error ${status.lastError}")
                            } else {
                                AutotestWaitOutcome.Failed("The history database disconnected: ${status.lastError}")
                            }
                        }
                    }
                }
                continue
            }
            if (checkArchived("The ${table.rule} match is archived", game.matchId)) recordReplay(table, game.matchId, matchIndex)
        }
    }

    /**
     * 第一段關服後：關服寫入的檢查全部通過時，從看到的完整事件算出應得牌譜的指紋，連同那一場的識別碼記進報告資料夾，
     * 第二段據此檢查封存。
     */
    private fun AutotestServerContext.recordStopFlush() {
        val events = with(stopFlush) { verify() } ?: return
        val matchId = checkNotNull(stopFlush.targetMatchId())
        val expected = try {
            replayFingerprint(checkNotNull(replayEncoder)(events), matchId)
        } catch (failure: Exception) {
            check("The expected replay of the stop flush match is encoded", false, "${failure::class.simpleName}: ${failure.message}")
            return
        }
        // 先寫暫存檔再整個換上，第二段不會讀到寫到一半的內容。
        val temporary = outputDirectory.resolve("$STOP_FLUSH_FILE.tmp")
        Files.writeString(temporary, "$matchId\n$expected")
        Files.move(temporary, outputDirectory.resolve(STOP_FLUSH_FILE), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    /**
     * 第二段：第一段關服時才寫進資料庫的那一場，讀回後只靠資料庫裡的事件封存，封存的牌譜與第一段看到的完整事件算出的相同。
     *
     * - 第一段的關服寫入檢查通過時才留下這一場的識別碼與應得的指紋；沒有時記為失敗。
     * - 封存之前這場若仍有事件留在存檔的待寫佇列，寫入器會先寫它們；觀察到時記為失敗，因為封存可能來自這份副本。
     * - 牌譜的指紋照常記下，與其他目標的同一場比對；sprint 試驗不記錄，與第一段的比對照做。
     */
    private suspend fun AutotestServerContext.checkStopFlushArchived() {
        val (matchId, expected) = readStopFlush(outputDirectory) ?: return run { check("The first phase passed its stop flush checks", false) }
        val table = stopFlushTable
        val archived = checkArchived("The match written by the stop flush is archived after the restart", matchId)
        check("No event of the match written by the stop flush is still pending in the world save", !stopFlush.pendingSeenAfterRestart())
        if (!archived) return
        recordReplay(table, matchId, matchIndex = 0)
        // sprint 試驗不記錄跨目標的指紋，與第一段看到的事件比對則照做。
        val name = "The archived replay matches the events observed before the stop"
        val document = readReplay(name, matchId) ?: return
        val archivedSha = try {
            replayFingerprint(document, matchId)
        } catch (failure: Exception) {
            check(name, false, "${failure::class.simpleName}: ${failure.message}")
            return
        }
        check(name, archivedSha == expected, "archived $archivedSha; expected $expected")
    }

    /**
     * 讀出一場已封存的牌譜。讀不到或解不開時以 [name] 記為失敗並寫明原因。
     *
     * @param name 失敗時記下的檢查名稱。
     * @param matchId 這一場的識別碼。
     * @return 牌譜文件；讀不到時為 null。
     */
    private suspend fun AutotestServerContext.readReplay(name: String, matchId: Uuid): JsonObject? {
        val writer = world().historyWriter
        val sessionId = writer.currentSessionId ?: return null.also { check(name, false, "no history session") }
        // 另一項歷史管理工作進行中時回傳忙碌，等那項工作結束再讀。
        val read = awaitOutcome("the replay document of $matchId") {
            when (val result = writer.replayDocument(matchId, REPLAY_MAXIMUM_BYTES, sessionId)) {
                is HistoryManagementResult.Busy -> AutotestWaitOutcome.Pending("History management is busy")
                else -> AutotestWaitOutcome.Ready(result)
            }
        }
        if (read is AutotestWaitResult.Failed) return null.also { check(name, false, read.reason) }
        return when (val result = (read as AutotestWaitResult.Ready).value) {
            is HistoryManagementResult.Success -> when (val value = result.value) {
                is HistoryReplayDocumentRead.Found -> value.document
                else -> null.also { check(name, false, "read $value after the archive receipt") }
            }
            else -> null.also { check(name, false, "history management returned $result") }
        }
    }

    /**
     * 算出一份牌譜整理後的指紋，不寫出內容。
     *
     * @param document 牌譜文件。
     * @param matchId 這場牌譜應屬的對局。
     * @return SHA-256 指紋。
     */
    private fun replayFingerprint(document: JsonObject, matchId: Uuid): String = AutotestReplayNormalizer.write(document, matchId, DiscardingAppendable, NORMALIZED_REPLAY_MAXIMUM_CHARS).sha256

    /**
     * 讀出一場已封存的牌譜，整理後寫進報告資料夾，並把指紋加進這一步的報告。讀不到、解不開或寫不出時記為失敗並寫明原因，
     * 不留下寫到一半的檔案。sprint 試驗會改變牌局，跨目標比對沒有意義，不記錄。
     *
     * @param table 牌桌。
     * @param matchId 這一場的識別碼。
     * @param matchIndex 這張牌桌的第幾場對局，從 0 起算。
     * @return 記下的指紋；沒有記下時為 null。
     */
    private suspend fun AutotestServerContext.recordReplay(table: AutotestServerTable, matchId: Uuid, matchIndex: Int): AutotestReplayFingerprint? {
        if (sprintTrial) return null
        val name = "The ${table.rule} replay fingerprint is recorded"
        val document = readReplay(name, matchId) ?: return null
        val file = "$REPLAY_FOLDER/${table.rule.replace(':', '-').replace('/', '-')}-$matchIndex.json"
        val path = outputDirectory.resolve(file)
        // 寫到一半失敗、或寫完後還沒登錄指紋就被取消時，不留下沒有登錄的檔案。
        var registered = false
        return try {
            val recorded = withContext(Dispatchers.IO) {
                Files.createDirectories(path.parent)
                val written = Files.newBufferedWriter(path).use { out -> AutotestReplayNormalizer.write(document, matchId, out, NORMALIZED_REPLAY_MAXIMUM_CHARS) }
                AutotestReplayFingerprint(
                    rule = table.rule,
                    matchIndex = matchIndex,
                    normalization = AutotestReplayNormalizer.VERSION,
                    sha256 = written.sha256,
                    transactionCount = written.transactionCount,
                    file = file,
                )
            }
            replays += recorded
            replayEvidence += AutotestReplayEvidence(
                rule = table.rule,
                ordinal = matchIndex,
                matchId = matchId.toString(),
                step = stepId,
                normalization = recorded.normalization,
                transactionCount = recorded.transactionCount,
                sha256 = recorded.sha256,
                file = recorded.file,
            )
            registered = true
            check(name, true, "${recorded.transactionCount} transactions, sha256 ${recorded.sha256}")
            recorded
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            check(name, false, "${failure::class.simpleName}: ${failure.message}")
            null
        } finally {
            // 刪不掉時只記錄，不取代原本的失敗或取消。
            if (!registered) runCatching { Files.deleteIfExists(path) }.onFailure { logger.warn("Could not delete the unregistered replay file {}", path, it) }
        }
    }

    /**
     * 等一場對局封存進牌譜，記為一項檢查。不會再封存的結果（例如已被清理或有遺失的事件）立即記為失敗並寫明原因。
     *
     * @param name 檢查名稱。
     * @param matchId 這一場的識別碼。
     * @return 已封存時為 true。
     */
    private suspend fun AutotestServerContext.checkArchived(name: String, matchId: Uuid): Boolean {
        val sessionId = world().historyWriter.currentSessionId ?: return check(name, false, "no history session")
        val read = awaitOutcome("the archive of $matchId") {
            when (val current = AutotestServerTable.archiveOutcome(world(), matchId, sessionId)) {
                AutotestArchiveOutcome.Pending -> AutotestWaitOutcome.Pending("Not archived yet")
                else -> AutotestWaitOutcome.Ready(current)
            }
        }
        val outcome = when (read) {
            is AutotestWaitResult.Ready -> read.value
            is AutotestWaitResult.Failed -> return check(name, false, read.reason)
        }
        if (outcome == AutotestArchiveOutcome.Archived) profiler.mark(matchId, AutotestMatchProfiler.ARCHIVE_OBSERVED_UPPER_BOUND)
        return check(name, outcome == AutotestArchiveOutcome.Archived, outcome.toString())
    }

    /**
     * 量測 [games] 這幾張牌桌在 [body] 期間的時間花在哪裡，結束（含失敗）時把量測值加進這一步的報告。
     *
     * @param games 要追蹤的牌桌與它們進行中的牌局。
     * @param body 等待牌局進行的步驟內容。
     */
    private suspend fun AutotestServerContext.profiled(games: List<Pair<AutotestServerTable, Game>>, body: suspend () -> Unit) {
        profiler.start(games.map { (table, game) -> AutotestMatchProfiler.Target(table.rule, checkNotNull(table.tableId), game.matchId) })
        try {
            body()
        } finally {
            timings += profiler.stop()
        }
    }

    /** 關機完成：記錄關機時間並寫出報告。 */
    private fun finish() {
        pendingWaits.stop()
        // 關機後不再等待：等待一開始就以關機失敗。
        val context = AutotestServerContext(stepId = "$phase-finish", pendingWaits = pendingWaits, lifetime = { "The server has stopped" }, gameTime = { null })
        // AI 決策的結果由伺服器權威工作回報；那些工作自行結束（沒有因關服逾時被取消）時才全部回報完，
        // 第二場在重啟前的次數到此為止，帶到第二段合計。沒有結束時不帶，第二段的檢查失敗。
        if (phase == PHASE_START) {
            secondMatchAiStart?.let { start ->
                val job = appJob
                val settled = job?.let { aiDecisions.settledSince(start, it) }
                val detail = "completed ${job?.isCompleted}, cancelled ${job?.isCancelled}"
                if (context.check("The AI decisions of the second match settled before the restart", settled != null, detail)) {
                    context.timings += checkNotNull(settled).timing(SECOND_MATCH_BEFORE_RESTART)
                }
            }
        }
        // 關機花的時間只記在報告裡：存檔的停止時限都不限時，花多久取決於機器速度，不決定結果。
        val elapsed = stopRequestedAt?.elapsedNow()
        context.check("The autotest requested the server stop", elapsed != null)
        elapsed?.let { context.timings += AutotestTiming(name = "server stop", values = mapOf("elapsedMillis" to it.inWholeMilliseconds)) }
        with(shutdownOrder) { context.verify() }
        if (phase == PHASE_START) context.recordStopFlush()
        sprintAtShutdown?.let { (stopped, timing) ->
            context.timings += timing
            context.check("The /tick sprint left running by a cancelled first match is stopped at shutdown", stopped != AutotestSprint.StopResult.STOP_FAILED, "$stopped")
        }
        context.recordAiSegments()
        interruptedArrivals?.let { context.recordArrivals(it, AutotestWindowState.INTERRUPTED, SERVER_STOPPING) }
        for (record in arrivals.restoreRecords()) {
            val confirmed = record.confirmedAtSample
            context.check(
                name = "The server loop schedules at the normal rate after the ${record.label} acceleration",
                passed = confirmed != null,
                detail = confirmed?.let { "at loop sample $it" } ?: "The server stopped before a loop scheduled at the normal rate (${record.samples} samples)",
            )
        }
        accelerationAtShutdown?.let { active ->
            // 再停止一次：改回原速失敗時重試，已改回時回傳同一個結果。
            // 關服時重試成功不算這段等待已確認回到原速：確認只看步驟中的改回與之後的原速排程。
            val stopped = active.acceleration.stop()
            context.timings += active.acceleration.timing()
            context.check("The tick acceleration of the ${active.label} running when the server stopped is restored", stopped == AutotestAcceleration.StopResult.RESTORED, "$stopped")
        }
        val errors = AutotestErrorLog.drain()
        context.check("MahjongCraft logged no errors", errors.isEmpty(), errors.joinToString(" | ").takeIf(String::isNotEmpty))
        val passed = context.checks.all { it.passed }
        results += result(AutotestServerScenario.shutdownStep(phase), if (passed) AutotestStatus.PASSED else AutotestStatus.FAILED, elapsed ?: Duration.ZERO, context, null)
        writeReport()
    }

    /**
     * 關服後記下這一段登記的每場 AI 決策區段。
     *
     * - 回報決策結果的伺服器權威工作自行結束（沒有因關服逾時被取消）時才讀，之後不會再有結果；沒有結束時檢查失敗，不寫任何區段。
     * - 區段的場次沒有登記時檢查失敗，不寫零列。
     * - 受測牌桌上有不屬於任何登記場次的結果時檢查失敗，例如場次識別碼傳錯。
     */
    private fun AutotestServerContext.recordAiSegments() {
        val job = appJob
        val settled = job != null && job.isCompleted && !job.isCancelled
        val detail = "completed ${job?.isCompleted}, cancelled ${job?.isCancelled}"
        if (check("The AI decisions of the tracked matches settled before the $phase shutdown", settled, detail)) {
            val unread = plannedAiSegments.filter { aiDecisions.read(it.matchId) == null }
            if (check("Every AI decision segment belongs to a tracked match", unread.isEmpty(), unread.joinToString { "${it.rule} ${it.ordinal}" }.ifEmpty { null })) {
                aiSegmentEvidence = plannedAiSegments.map { planned ->
                    val count = checkNotNull(aiDecisions.read(planned.matchId))
                    AutotestAiSegmentEvidence(
                        rule = planned.rule,
                        ordinal = planned.ordinal,
                        matchId = planned.matchId.toString(),
                        step = planned.step,
                        segment = planned.segment,
                        decided = count.of(AiDecisionOutcome.DECIDED),
                        timedOut = count.of(AiDecisionOutcome.TIMED_OUT),
                        previousStillRunning = count.of(AiDecisionOutcome.PREVIOUS_STILL_RUNNING),
                        strategyFailed = count.of(AiDecisionOutcome.STRATEGY_FAILED),
                    )
                }
            }
        }
        check("Every AI decision on the test tables belongs to a tracked match", aiDecisions.untracked == 0L, "untracked ${aiDecisions.untracked}")
    }

    /**
     * 這一段的每場證據。
     *
     * @return 證據。
     */
    private fun matchEvidence(): AutotestReportEvidence {
        val sampledWindows = arrivals.restoreRecords().filter { it.confirmedAtSample != null }.mapTo(mutableSetOf()) { it.windowId }
        return AutotestReportEvidence(
            schema = AutotestReportEvidence.SCHEMA,
            outcomes = outcomeEvidence.toList(),
            aiSegments = aiSegmentEvidence,
            windows = closedWindows.map { closed ->
                val window = closed.window
                AutotestWindowEvidence(
                    windowId = window.windowId.toString(),
                    step = window.step,
                    mode = window.mode,
                    state = closed.state,
                    closeReason = closed.reason,
                    loopSamples = window.tracker.samplesWhileOpen,
                    restore = AutotestRestoreState.of(
                        mode = window.mode,
                        state = closed.state,
                        controllerRestored = window.windowId in restoredWindows,
                        sampledNormal = window.windowId in sampledWindows,
                    ),
                )
            },
            arrivals = closedWindows.flatMap { closed ->
                val window = closed.window
                val samples = window.tracker.samples()
                window.tracker.counts().map { (matchId, count) ->
                    AutotestArrivalEvidence(
                        rule = window.rules.getValue(matchId),
                        ordinal = window.ordinal,
                        matchId = matchId.toString(),
                        windowId = window.windowId.toString(),
                        samplesWhileOpen = samples.getValue(matchId),
                        fastArrivals = count,
                        closeReason = window.tracker.closeReason(matchId) ?: closed.reason,
                    )
                }
            },
            replays = replayEvidence.toList(),
        )
    }

    /** 寫出包含前一段與這一段的報告，兩個報告檔都寫好之後才記下這一段已完成。 */
    private fun writeReport() {
        val steps = earlierResults + results
        val finished = phase == PHASE_RESUME
        val status = when {
            steps.any { it.status == AutotestStatus.FAILED } -> AutotestStatus.FAILED
            !finished -> AutotestStatus.ABORTED
            else -> AutotestStatus.PASSED
        }
        val report = AutotestReport(
            target = target(),
            runId = evidence.runId,
            identity = AutotestReportIdentity(
                schema = AutotestReportIdentity.SCHEMA,
                runId = evidence.runId,
                target = target(),
                revision = evidence.manifest.revision,
                worktree = evidence.manifest.worktree,
                scenario = scenario.scenario,
                scenarioVersion = scenario.version,
                phase = phase,
                tickMode = when {
                    sprintTrial -> AutotestTickMode.SPRINT_TRIAL
                    accelerationRequested -> AutotestTickMode.ACCELERATED
                    else -> AutotestTickMode.NORMAL
                },
                handoffId = handoffId,
            ),
            evidence = matchEvidence(),
            client = null,
            startedAt = startedAt,
            durationMillis = startMark.elapsedNow().inWholeMilliseconds,
            status = status,
            notes = listOfNotNull(
                EULA_NOTE,
                "The resume phase has not run yet; run the autotestServer task to run both phases".takeUnless { finished },
                "Match profiling was turned off ($PROFILE_PROPERTY=false)".takeUnless { profiling },
                "Tick acceleration of the match steps was requested; whether it ran is in the first-match, finish and inactive-end steps (or the shutdown step of the phase)".takeIf { accelerationRequested },
                "Tick mode of the match steps: ${if (accelerationRequested) "accelerated" else "normal"}${if (sprintTrial) " (first match: sprint trial)" else ""}",
                "AI decision checks count the results reported by the AI decision executor (timed out, previous call still running, strategy failed); a command that falls back after validation is not counted",
                "A /tick sprint trial of the first match was requested to estimate savings; whether it ran is in the first-match step (or the start-shutdown step if the server stopped during the match), and behaviour equivalence was not verified".takeIf { sprintTrial },
            ),
            steps = steps,
        )
        AutotestRunEvidence.writeAtomically(outputDirectory.resolve(REPORT_JSON), JSON.encodeToString(AutotestReport.serializer(), report))
        AutotestRunEvidence.writeAtomically(outputDirectory.resolve("report.md"), autotestReportMarkdown(report))
        evidence.finished(outputDirectory)
    }

    /**
     * 第二段的重開紀錄（[restart]）。
     *
     * @return 記下的狀態。沒有時為 null。
     * @throws IllegalStateException 紀錄無法解讀或不屬於這一輪時拋出，每次拋出同一個原因。
     */
    private fun readRecord(): AutotestServerRestartRecord? = restart.getOrThrow()

    /**
     * 讀第一段通過關服寫入檢查時留下的那一場識別碼與應得牌譜的指紋。
     *
     * @param folder 本輪報告的資料夾。
     * @return 對局識別碼與指紋；第一段沒有留下或內容不完整時為 null，第二段的檢查因此記為失敗。
     */
    private fun readStopFlush(folder: Path): Pair<Uuid, String>? {
        val lines = folder.resolve(STOP_FLUSH_FILE).takeIf(Files::exists)?.let(Files::readAllLines) ?: return null
        val matchId = lines.getOrNull(0)?.let(Uuid::parseOrNull)
        val sha256 = lines.getOrNull(1)?.takeIf { it.matches(SHA256_PATTERN) }
        if (lines.size != 2 || matchId == null || sha256 == null) {
            logger.error("The stop flush checkpoint {} is not valid", folder.resolve(STOP_FLUSH_FILE))
            return null
        }
        return matchId to sha256
    }

    /**
     * 讀報告資料夾中第一段記下的狀態，並驗證它屬於這一輪。
     *
     * - 以 [AutotestServerRestartRecord.requireHandoff] 驗證格式版本、runId、模組名稱，以及交接識別碼與第一段報告的執行身分相同。
     * - 第一段報告優先讀第二段保留的 `start-report.json`，還沒有保留時讀 `report.json`（此時仍是第一段寫的）。
     * - 第一段執行的情境與版本、紀錄中的各桌規則，都要與這一段讀到的定義相同。
     *
     * @param folder 報告所在的資料夾。
     * @return 記下的狀態。沒有時為 null。
     * @throws IllegalStateException 紀錄或第一段報告無法解讀、紀錄不屬於這一輪，或與定義的情境不同時拋出，訊息寫明原因。
     */
    private fun readRecord(folder: Path): AutotestServerRestartRecord? {
        val file = folder.resolve(RESTART_JSON).takeIf(Files::exists) ?: return null
        val record: AutotestServerRestartRecord? = runCatching { JSON.decodeFromString(AutotestServerRestartRecord.serializer(), Files.readString(file)) }.getOrNull()
        checkNotNull(record) { "The restart record $file cannot be read" }
        val startReport = folder.resolve("start-$REPORT_JSON").takeIf(Files::exists) ?: folder.resolve(REPORT_JSON)
        val report: AutotestReport? = runCatching { JSON.decodeFromString(AutotestReport.serializer(), Files.readString(startReport)) }.getOrNull()
        val expected = checkNotNull(report) { "The start phase report $startReport cannot be read" }.identity?.handoffId
        record.requireHandoff(runId = evidence.runId, target = target(), startHandoffId = expected)
        val identity = report.identity
        check(identity?.scenario == scenario.scenario && identity.scenarioVersion == scenario.version) {
            "The start phase ran ${identity?.scenario} ${identity?.scenarioVersion}, not ${scenario.scenario} ${scenario.version}"
        }
        check(record.tables.map { it.rule }.sorted() == tables.map { it.rule }.sorted()) {
            "The restart record lists ${record.tables.map { it.rule }}, not the defined tables ${tables.map { it.rule }}"
        }
        return record
    }

    /** 只算指紋、不保留內容的輸出。 */
    private object DiscardingAppendable : Appendable {
        override fun append(csq: CharSequence?): Appendable = this

        override fun append(csq: CharSequence?, start: Int, end: Int): Appendable = this

        override fun append(c: Char): Appendable = this
    }

    /** 伺服器自動測試的階段與系統屬性。 */
    companion object {
        /**
         * 這次開機指定要跑的階段。
         *
         * - 只有 `autotestServer` 任務啟動的伺服器會指定階段。
         * - 其他伺服器，例如範例或平常的 `runServer`，不執行伺服器自動測試，避免動到平常的開發世界。
         *
         * @return [PHASE_START] 或 [PHASE_RESUME]，沒有指定或不是這兩者時為 null。
         */
        fun requestedPhase(): String? = phaseOf(System.getProperty(PHASE_PROPERTY))

        /**
         * 解析階段屬性的值。
         *
         * @param value 系統屬性的值。沒有設定時為 null。
         * @return [PHASE_START] 或 [PHASE_RESUME]。其他值為 null。
         */
        internal fun phaseOf(value: String?): String? = value?.trim()?.takeIf { it == PHASE_START || it == PHASE_RESUME }

        /** 開發執行以這個系統屬性傳入第幾段。 */
        private const val PHASE_PROPERTY = "mahjongcraft.autotest.serverPhase"

        /** 第一段。 */
        private const val PHASE_START = AutotestServerScenario.PHASE_START

        /** 第二段。 */
        private const val PHASE_RESUME = AutotestServerScenario.PHASE_RESUME

        /** 開發執行以這個系統屬性傳入測試的目標。 */
        private const val TARGET_PROPERTY = "mahjongcraft.autotest.target"

        /**
         * 測試的目標。
         *
         * @return 系統屬性 [TARGET_PROPERTY] 的值，沒有時為 `unknown`。
         */
        private fun target(): String = System.getProperty(TARGET_PROPERTY) ?: "unknown"

        /** 值為 `true` 時第一場對局以原版 `/tick sprint` 加速。 */
        private const val SPRINT_PROPERTY = "mahjongcraft.autotest.sprint"

        /** 量測用 sprint 最多跑的刻數，只作為安全上限。 */
        private const val SPRINT_BUDGET_TICKS = 200_000L

        /** 值為 `true` 時第一場對局以刻加速進行。 */
        private const val ACCELERATE_PROPERTY = "mahjongcraft.autotest.accelerate"

        /** 刻加速在沒有牌局推進時的刻速（每秒刻數）。 */
        private const val ACCELERATED_TICKS_PER_SECOND = 1_000f

        /** 刻加速最多經過的刻數，只作為安全上限。 */
        private const val ACCELERATION_TICK_BUDGET = 200_000L

        /** 值為 `false` 時不量測牌局步驟的時間分布，用來估量測本身的開銷。 */
        private const val PROFILE_PROPERTY = "mahjongcraft.autotest.profile"

        /** 報告的 JSON 檔名。 */
        private const val REPORT_JSON = "report.json"

        /** 第一段記下狀態的檔名。 */
        private const val RESTART_JSON = "restart.json"

        /** 應得牌譜指紋的格式：64 個小寫十六進位字元。 */
        private val SHA256_PATTERN = Regex("[0-9a-f]{64}")

        /** 第一段通過關服寫入檢查時，記下那一場識別碼與應得牌譜指紋的檔案，各佔一行。 */
        private const val STOP_FLUSH_FILE = "stop-flush.txt"

        /** 報告中提醒執行者測試代為同意了 Minecraft EULA。 */
        private const val EULA_NOTE = "This test accepted the Minecraft EULA (https://aka.ms/MinecraftEULA) on behalf of whoever ran it, " +
            "in this server's run directory"

        /** 報告的 JSON 格式。 */
        private val JSON = Json { prettyPrint = true }

        /** 等待的一方結束觀察時，其餘場次的關閉原因。 */
        private const val WAIT_ENDED = "The wait ended"

        /** 關服時中斷觀察的關閉原因。 */
        private const val SERVER_STOPPING = "The server is stopping"

        /** 第一段關服時記下的、第二場在重啟前的 AI 決策次數的量測名稱。 */
        private const val SECOND_MATCH_BEFORE_RESTART = "second match AI decisions before the restart"

        /** 報告資料夾中存放整理後牌譜的子資料夾。 */
        private const val REPLAY_FOLDER = "replays"

        /** 讀取一場牌譜時允許的解壓後大小。測試的單場牌譜在 1 MB 以內。 */
        private const val REPLAY_MAXIMUM_BYTES = 8 * 1024 * 1024

        /** 一場整理後牌譜的字元數上限。測試的單場整理後約 1 MB 以內。 */
        private const val NORMALIZED_REPLAY_MAXIMUM_CHARS = 32L * 1024 * 1024

        /** 旁觀的機器人名稱。它不入座，在房主都離線時確認對局仍然暫停。 */
        private const val SPECTATOR_NAME = "MahjongSpectator"

        /** 加入等待室後正常離線、作為對照的機器人名稱。 */
        private const val WAITING_SEAT_GUEST = "MahjongSeatGuest"

        /** 測試程式自己使用、情境定義中的機器人不能重複的名稱。 */
        internal val RESERVED_BOTS: Set<String> = setOf(SPECTATOR_NAME, WAITING_SEAT_GUEST, AutotestShutdownOrder.BOT_NAME)

        /** 確認暫停時，對局至少要累計暫停這麼久。 */
        private val PAUSE_HOLD = 3.seconds

        /** 清理檢查的物件生成在牌桌控制方塊上方的高度。 */
        private const val CLEANUP_SPAWN_HEIGHT = 3.0

        /** 從牌桌控制方塊找局況顯示的範圍。 */
        private const val ROUND_INFO_SEARCH_RADIUS = 8.0

        /** 確認暫停逾時中止時使用的暫停時限。 */
        private val OFFLINE_LIMIT = 2.seconds

        /** 確認連續無人操作結束時使用的基本思考時間。 */
        private val INACTIVE_BASE_TIME = 1.seconds

        /** 讀回的決策時間與關機前記下的時間可以相差的範圍。 */
        private val TIME_TOLERANCE = 5.seconds

        /**
         * 一個步驟的結果。
         *
         * @param id 步驟識別碼。
         * @param status 結果。
         * @param duration 耗時。
         * @param context 步驟的檢查。
         * @param error 使步驟中斷的錯誤。沒有時為 null。
         * @return 步驟結果。
         */
        fun result(id: String, status: AutotestStatus, duration: Duration, context: AutotestServerContext, error: Throwable?) = AutotestStepResult(
            id = id,
            status = status,
            durationMillis = duration.inWholeMilliseconds,
            checks = context.checks.toList(),
            screenshots = emptyList(),
            sounds = emptyList(),
            error = error?.stackTraceToString(),
            timings = context.timings.toList(),
            replays = context.replays.toList(),
        )
    }
}

/**
 * 一段觀察中的牌局等待。
 *
 * @property windowId 這段等待的識別碼。
 * @property step 開始等待的步驟。
 * @property label 牌局步驟名稱。
 * @property mode 這段等待要求的刻模式：加速時每一場都要有快刻抵達，原速時每一場都必須沒有，sprint 試驗只記錄。
 * @property ordinal 這些牌局是各自牌桌的第幾場，從 0 起算。
 * @property rules 每一場所屬牌桌的規則，報告以它標示場次。
 * @property tracker 每場的計數。
 */
private class ArrivalWindow(
    val windowId: Uuid,
    val step: String,
    val label: String,
    val mode: AutotestTickMode,
    val ordinal: Int,
    val rules: Map<Uuid, String>,
    val tracker: AutotestFastArrivals,
)

/**
 * 一段結束觀察的等待。
 *
 * @property window 等待。
 * @property state 等待的一方結束觀察，還是關服時中斷。
 * @property reason 結束觀察時其餘場次的關閉原因。
 */
private class ClosedArrivalWindow(val window: ArrivalWindow, val state: AutotestWindowState, val reason: String)

/**
 * 一段要寫進報告的 AI 決策區段。
 *
 * @property rule 規則識別碼。
 * @property ordinal 這是這張牌桌的第幾場，從 0 起算。
 * @property matchId 場次識別碼，已以 [AutotestAiDecisionCounter.track] 登記。
 * @property step 區段所屬的步驟。
 * @property segment 區段涵蓋的期間。
 */
private class PlannedAiSegment(val rule: String, val ordinal: Int, val matchId: Uuid, val step: String, val segment: AutotestAiSegment)

/**
 * 一個牌局步驟正在進行的刻加速。
 *
 * @property acceleration 刻加速。
 * @property gameIds 判斷是否有牌局在推進時要看的對局。
 * @property label 所屬步驟的說明，寫進關機報告的檢查名稱。
 * @property windowId 所在的觀察窗口。
 * @property outcome 在伺服器主執行緒的刻結束時讀：各桌都回到房間時就緒，任一桌不可能再回房時失敗，其他情況還在等。
 */
private class ActiveAcceleration(
    val acceleration: AutotestAcceleration,
    val gameIds: List<Uuid>,
    val label: String,
    val windowId: Uuid,
    val outcome: () -> AutotestWaitOutcome<Unit>,
) {
    /** 回到原速的確認；控制器還沒要求改回原速時為 null。 */
    private var restore: AutotestArrivalObservation.RestoreRecord? = null

    /**
     * 開始等主迴圈以原速排程。已開始等時不重複。
     *
     * @param arrivals 主迴圈的觀察。
     */
    fun awaitRestore(arrivals: AutotestArrivalObservation) {
        if (restore == null) restore = arrivals.awaitRestore(label, windowId)
    }
}

/**
 * 一張牌桌在暫停中某個時刻的狀態。
 *
 * @property fingerprint 牌局進度。找不到牌局時為 null。
 * @property time 房主剩下的基本時間與保留時間。查不到時為 null。
 * @property pauseElapsed 對局累計暫停的時間。
 */
private data class AutotestPausedState(val fingerprint: String?, val time: Pair<Duration, Duration>?, val pauseElapsed: Duration)

/**
 * 一次開啟的存檔中，伺服器自動測試使用的物件。
 *
 * @property server 這次開啟的伺服器。
 * @property services 這次存檔的伺服器端服務。
 * @property candidates 指令補全檢查使用的房間成員候選來源。
 */
private class AutotestWorld(
    val server: MinecraftServer,
    val services: WorldEntryServices,
    val candidates: RoomMemberCandidateResolver,
) {
    /** 這次存檔中結束的對局，以場次識別碼索引。 */
    val endedMatches = ConcurrentHashMap<Uuid, MatchEndedEvent>()

    /** 這次存檔的測試工作。開始前為 null；存檔清理時取消。只在持有 runner 的存檔鎖時讀寫。 */
    var job: Job? = null

    /** 這次存檔是否已經清理。清理後不再登記測試工作。只在持有 runner 的存檔鎖時讀寫。 */
    var released: Boolean = false

    /** 這次存檔是否已經開始停止。開始停止後不再登記、也不再開始測試工作。只在持有 runner 的存檔鎖時讀寫。 */
    var stopped: Boolean = false
}
