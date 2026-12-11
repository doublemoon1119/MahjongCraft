@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameCommandResult
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttempt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttemptKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttemptObservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttempts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugPresentationEntityKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugRecordingMark
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugSettledWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecording
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkerRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkerScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugHeldScenarioOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugHeldScenarioShape
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugHeldScenarioWait
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugScenarioFixtureHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugNotenDeclarationRuleDecisionResolver
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.server.MinecraftServer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.RejectedExecutionException
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 流局結算演出的準備與交接，包括中途失敗：可宣告不聽的流局情境走到流局，流局演出停在呈現閘門上，故障案例先武裝一個故障，放行後檢查
 * 這次演出的結果、伺服器收下的局結算與客戶端收到的封包。
 *
 * - 每個案例重新開一局，停住場地的決策計時，以保持局面的方式載入情境（輪到本機玩家打出剛摸的牌），之後只有本機玩家的操作推進局面。
 * - 送出觸發流局的選擇之前先武裝一次嘗試（見 [DebugDrawAttempts]），之後的觀察與故障只屬於這次選擇造成的那一次演出。
 * - 每一段等待都等明確的條件，沒有時限；條件已不可能成立時立刻以失敗結束，說明原因。
 * - 客戶端「沒收到」的判斷以結果標記為界：伺服器確認這段期間的結果封包都已排出之後，在同一條連線送出標記，客戶端收到標記時，
 *   標記之前的封包都已處理完。
 * - 每個案例結束時（包括檢查失敗而提早結束時）放開閘門、中止對局、換回房間設定、清掉紀錄，最後關掉案例自己開的計時停住、嘗試與標記請求。
 */
internal object AutotestDrawPresentationStep : AutotestStep {
    override val id: String = "draw-presentations"

    /** 這次執行送出的結果標記使用的執行識別。 */
    private val runId = Uuid.random().toString()

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table"))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        for (case in DRAW_CASES) {
            if (!context.runCase(tableId, case, checkNotNull(original))) return
        }
    }

    /**
     * 執行一個案例。開始前清掉探針紀錄、開始伺服器每一刻的紀錄與客戶端的結果紀錄，之前在這張桌子上的和牌與流局不算進案例。
     * 結束時先收拾牌桌（[cleanUpCase]），再關掉案例自己開的東西、停止客戶端的紀錄。三步各自在自己的 finally 執行，一步丟錯不影響其他步驟。
     *
     * @param tableId 牌桌。
     * @param case 案例。
     * @param original 步驟開始時的房間設定。情境換掉了規則，每個案例結束時換回來。
     * @return 每一步收拾都成功、牌桌回到原本設定的房間時為 true。為 false 時之後的案例不執行。
     */
    private suspend fun AutotestContext.runCase(tableId: Uuid, case: DrawCase, original: GameConfig): Boolean {
        val debug = AutotestWorldServices.debug()
        debug.winPresentationProbe.clear(tableId)
        debug.drawAttempts.clear(tableId)
        watchTableTicks(tableId)
        val owned = CaseResources(tableId = tableId, debug = debug, services = AutotestWorldServices.services())
        var tableCleaned = false
        var released = false
        try {
            AutotestClientResultLog.startRecording()
            case.run(this, tableId, owned)
        } finally {
            withContext(NonCancellable) {
                try {
                    tableCleaned = cleanUpCase(tableId, case.name, original, owned)
                } finally {
                    try {
                        released = cleanupStep(case.name, "close the case's holds") { owned.close() } != null
                    } finally {
                        AutotestClientResultLog.stopRecording()
                    }
                }
            }
        }
        return tableCleaned && released
    }

    /**
     * [runCase] 的牌桌收拾。不論前面的步驟如何，最後都停止伺服器每一刻的紀錄並清掉探針紀錄。
     *
     * @param tableId 牌桌。
     * @param name 案例名稱。
     * @param original 步驟開始時的房間設定。
     * @param owned 案例自己開的東西。
     * @return 每一步收拾都成功、牌桌回到原本設定的房間時為 true。
     */
    private suspend fun AutotestContext.cleanUpCase(tableId: Uuid, name: String, original: GameConfig, owned: CaseResources): Boolean {
        var cleaned = false
        val key = casePresentationKey
        casePresentationKey = null
        var probeCleared = false
        try {
            cleaned = restoreTable(tableId, name, original, key, owned)
        } finally {
            probeCleared = withContext(NonCancellable) {
                val recordingStopped = cleanupStep(name, "stop recording the table") { stopWatchingTableTicks(tableId) } != null
                cleanupStep(name, "clear the probe") { AutotestWorldServices.debug().winPresentationProbe.clear(tableId) } != null && recordingStopped
            }
        }
        return cleaned && probeCleared
    }

    /**
     * [cleanUpCase] 中清掉探針紀錄之前的步驟。
     *
     * - 牌桌上的對局不是案例擁有的場次（見 [CaseResources.ownedMatchIds]）時不中止、不還原設定，以失敗結束。中止時重讀到的
     *   對局只要是案例擁有的就中止，例如被取消的載入在讀取之後才換上情境。
     * - 房間設定以本機玩家的房主身分直接寫到這個場地的房間，不經玩家目前所在的房間解析；房間不是案例擁有的場次結束後回到的房間時不寫。
     *
     * @param tableId 牌桌。
     * @param name 案例名稱。
     * @param original 步驟開始時的房間設定。
     * @param casePresentationKey 案例停住演出時的表演識別碼。沒走到那一步時為 null，改用中止對局之前的識別碼。
     * @param owned 案例自己開的東西。
     * @return 每一步都成功、牌桌回到原本設定的房間時為 true。
     */
    private suspend fun AutotestContext.restoreTable(
        tableId: Uuid,
        name: String,
        original: GameConfig,
        casePresentationKey: Uuid?,
        owned: CaseResources,
    ): Boolean {
        val services = owned.services
        // 案例可能已經中止了自己的對局，那時沒有要記下的內容。
        val endingMatch = services.gameRepository.getGame(tableId)?.matchId
        if (endingMatch != null && endingMatch !in owned.ownedMatchIds) {
            return check("[$name] The table holds a match the case owns at cleanup", passed = false, detail = "The table holds $endingMatch")
        }
        val gateOpened = cleanupStep(name, "open the gate") { owned.debug.presentationGate.open(tableId) } != null
        val presentationBefore = casePresentationKey ?: onServer { _ -> services.activeTablePresentations.current(tableId) }
        // 記錄失敗時照樣中止對局並還原設定，只是不做依記錄的移除檢查。
        val recorded = if (endingMatch == null) {
            RecordedTableContent(tiles = emptySet(), props = emptySet())
        } else {
            cleanupStep(name, "record the table") { recordTableContent(name, tableId, endingMatch) }
        }
        val inRoom = endingMatch == null ||
            cleanupStep(name, "end the match") {
                endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends a draw presentation case", ownedMatchIds = owned.ownedMatchIds.toSet())
            } == true
        if (!check("[$name] The table is a room at the end of the case", inRoom && services.roomRepository.getRoom(tableId) != null)) return false
        val tableCleared = recorded != null && cleanupStep(name, "check the table is cleared") { checkTableCleared(name, tableId, presentationBefore, recorded) } == true
        val room = services.roomRepository.getRoom(tableId)
        // 案例開過對局時，房間必須是從案例的場次回來的那一間；沒開過時房間就是原本那一間，沒有要比對的場次。
        val returned = owned.ownedMatchIds.isEmpty() || room?.lastMatchId in owned.ownedMatchIds
        if (!check("[$name] The room came back from the case's match", returned, "last match ${room?.lastMatchId}")) return false
        if (room?.gameConfig == original) return gateOpened && tableCleared
        val restored = cleanupStep(name, "restore the room settings") { restoreRoomSettings(name, tableId, original, owned) } == true
        return restored && gateOpened && tableCleared
    }

    /**
     * 以本機玩家的房主身分把 [tableId] 這個場地的房間設定改回 [original]。
     *
     * @param name 案例名稱。
     * @param tableId 牌桌。
     * @param original 原本的設定。
     * @param owned 案例自己開的東西。
     * @return 房間已改回時為 true。結果已記為一項檢查。
     */
    private suspend fun AutotestContext.restoreRoomSettings(name: String, tableId: Uuid, original: GameConfig, owned: CaseResources): Boolean {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val outcome = withContext(owned.services.dispatchers.main) {
            val lastMatch = owned.services.roomRepository.getPublishedRoom(tableId)?.lastMatchId
            if (lastMatch !in owned.ownedMatchIds) return@withContext "The room did not come back from the case's match (last match $lastMatch)"
            owned.debug.updateRoomConfig(roomId = tableId, operatorId = playerId, newConfig = original)
        }
        return check("[$name] The room uses its original settings", (outcome as? Outcome.Success<*>)?.value == original, outcome.toString())
    }

    /** 目前案例停住演出時的表演識別碼，收拾時確認它已失效。案例收拾時清掉。 */
    private var casePresentationKey: Uuid? = null

    /**
     * 一個案例自己開的東西，案例結束時關掉。每一項只屬於這個案例，關掉不影響之後的案例。
     *
     * @property tableId 案例的牌桌。
     * @property debug 案例開始時的 debug 服務。收拾與關掉時不再查目前的世界。
     * @property services 案例開始時的世界服務。
     */
    private class CaseResources(val tableId: Uuid, val debug: DebugWorldServices, val services: WorldEntryServices) {
        /**
         * 案例擁有的場次：案例開始時牌桌上的那一場，以及載入情境時預留換上的那一場（載入失敗也算）。收拾時只中止這些場次。
         */
        val ownedMatchIds = mutableSetOf<Uuid>()

        /** 案例關上了牌桌的演出閘門。 */
        var gateClosed = false

        /** 決策計時的停住。 */
        var timerHold: AutoCloseable? = null

        /** 等待的流局演出。 */
        var attempt: DebugDrawAttempt? = null

        /** 結果標記的請求。 */
        val markers = mutableListOf<DebugResultMarkerRequest>()

        /** 關掉所有項目。每一項各自在自己的 finally 關掉。 */
        fun close() {
            try {
                markers.forEach(debug.resultMarkers::cancel)
            } finally {
                try {
                    attempt?.let(debug.drawAttempts::close)
                } finally {
                    try {
                        if (gateClosed) debug.presentationGate.open(tableId)
                    } finally {
                        timerHold?.close()
                    }
                }
            }
        }
    }

    /**
     * 一個案例。
     *
     * @property name 報告中的案例名稱。
     * @property run 案例內容。
     */
    private class DrawCase(val name: String, val run: suspend AutotestContext.(Uuid, CaseResources) -> Unit)

    /** 所有案例，依執行順序。 */
    private val DRAW_CASES: List<DrawCase> = listOf(
        DrawCase("draw shown") { tableId, owned -> checkDrawShown(tableId, owned) },
        DrawCase("preparation fault") { tableId, owned -> checkPreparationFault(tableId, owned) },
        DrawCase("no result ticket") { tableId, owned -> checkNoResultTicket(tableId, owned) },
        DrawCase("round serial advance") { tableId, owned -> checkRoundAdvance(tableId, owned) },
    )

    /**
     * 停在閘門上的流局演出。
     *
     * @property name 報告中的案例名稱。
     * @property tableId 牌桌。
     * @property playerId 本機玩家。
     * @property key 這次流局的身分。
     * @property attempt 等待的流局演出。
     * @property source 案例開始時擷取的桌子來源。
     * @property connection 本機玩家在伺服器上的連線。
     * @property clientConnection 案例開始時客戶端的連線。
     * @property revealedAtSubmit 送出選擇之前伺服器收下這一場的局結算次數。
     * @property cursor 送出選擇之前客戶端結果紀錄的位置。
     * @property choiceMark 送出選擇之前伺服器紀錄的取樣。案例只看這之後的演出實體生成。
     */
    private class HeldDraw(
        val name: String,
        val tableId: Uuid,
        val playerId: Uuid,
        val key: DebugDrawAttemptKey,
        val attempt: DebugDrawAttempt,
        val source: TableStateTicket,
        val connection: ObserverConnection,
        val clientConnection: ClientPacketListener?,
        val revealedAtSubmit: Int,
        val cursor: Int,
        val choiceMark: DebugRecordingMark,
    ) {
        /**
         * 這次流局的結果標記範圍。
         *
         * @param roundSerials 送出標記時場地的局可以是哪些。
         * @return 範圍。
         */
        fun scope(roundSerials: Set<Int> = setOf(key.roundSerial)) = DebugResultMarkerScope(
            venueId = tableId,
            loadGeneration = key.loadGeneration,
            matchId = key.matchId,
            openingGeneration = key.openingGeneration,
            allowedRoundSerials = roundSerials,
            source = source,
        )
    }

    /**
     * 演出結算後收集的結果。
     *
     * @property observation 結算時這次嘗試的觀察。
     * @property outcome 這次演出的結果。
     * @property settled 這次流局演出的結算通知。
     * @property stageAttempts 選擇之後到讀到結果時那次取樣之間，經過正式生成通道要生成的流局舞台數，包括沒能加入世界的。
     * @property stages 其中確實加入世界的數目。
     * @property reasonId 結算時場地這一局以流局結束的理由。場地已不在這一局的流局結束時為 null。
     */
    private class SettledDraw(
        val observation: DebugDrawAttemptObservation,
        val outcome: ExhaustiveDrawOutcome,
        val settled: DebugSettledWork,
        val stageAttempts: Int,
        val stages: Int,
        val reasonId: String?,
    )

    /**
     * 伺服器在同一個工作中讀到的對局與嘗試。
     *
     * @property loadGeneration 權威狀態的載入代數。
     * @property game 場地目前的對局。
     * @property observation 嘗試的觀察。
     * @property heldOperations 閘門上停住的工作名稱。
     * @property pendingOperations 牌桌尚未完成的忙碌標記。
     * @property recording 嘗試已有結果、而且要求取樣時，這個工作中取樣一次後牌桌到這次取樣為止的紀錄。其他時候為 null。
     */
    private class ServerSample(
        val loadGeneration: Long,
        val game: Game?,
        val observation: DebugDrawAttemptObservation,
        val heldOperations: List<String>,
        val pendingOperations: List<String>,
        val recording: DebugTableTickRecording?,
    )

    /**
     * 開一局、停住決策計時、載入流局情境並打出剛摸的牌，等三家摸切完、流局前的選擇開啟，再關上流局演出的閘門、武裝嘗試、送出選擇，
     * 等這次流局演出停在閘門上。
     *
     * @param name 案例名稱。
     * @param tableId 牌桌。
     * @param owned 案例自己開的東西。
     * @param suppressCapture 這次演出交接時不擷取結果票據。
     * @param preparationFault 這次演出準備時丟一般例外。
     * @return 停住的流局。任一步失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.holdDraw(
        name: String,
        tableId: Uuid,
        owned: CaseResources,
        suppressCapture: Boolean = false,
        preparationFault: Boolean = false,
    ): HeldDraw? {
        val ready = ensureGameRunning()
        // 準備失敗時對局可能已經開始，照樣記為案例擁有，收拾時中止它。
        val running = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId
        running?.let { owned.ownedMatchIds += it }
        if (!check("[$name] A game is ready", ready && running != null)) return null
        val server = checkNotNull(client.singleplayerServer) { "No integrated server" }
        val debug = AutotestWorldServices.debug()
        val services = AutotestWorldServices.services()
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val clientConnection = client.connection

        owned.timerHold = debug.decisionTimerHold.open(tableId)
        // 停住之後校正一次：之前讀到「沒有停住」的校正都已結束，它們建立的計時在這次校正暫停。
        withContext(services.dispatchers.main) { debug.decisionAvailability.reconcile(tableId) }

        val loaded = loadHeld(name, server, tableId, owned) ?: return null
        // 換上時的身分。之後的送出與等待都固定在它上面，流局也必須發生在這一局。
        val key = DebugDrawAttemptKey(
            tableId = tableId,
            loadGeneration = loaded.loadGeneration,
            matchId = loaded.matchId,
            openingGeneration = loaded.openingGeneration,
            roundSerial = loaded.roundSerial,
        )
        val change = fixtureChange(key)
        if (!check("[$name] The fixture is the table's current game", change == null, change)) return null
        val drawn = (loaded.wait as? DebugHeldScenarioWait.OwnDiscard)?.drawnTileId
        if (!check("[$name] The fixture waits for the local player's discard", drawn != null, loaded.wait.toString()) || drawn == null) return null
        val source = onServer { _ -> debug.tableStateDelivery.capture(tableId) }
        if (!check("[$name] The table has a state delivery source", source != null) || source == null) return null
        val connection = onServer { _ -> debug.resultMarkers.connectionOf(playerId) }
        if (!check("[$name] The local player has a server connection", connection != null) || connection == null) return null

        if (!submitPinned(name, "The drawn tile is discarded", playerId, key, GameCommand.Discard(drawn))) return null
        val window = awaitNotenWindow(name, playerId, key) ?: return null
        val idle = awaitCheck("[$name] The table is idle before the choice", "the table to finish its presentations before the choice") {
            fixtureChange(key)?.let { AutotestWaitOutcome.Failed(it) }
                ?: services.presentationBusyTracker.pendingOperations(tableId).let { pending ->
                    if (pending.isEmpty()) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Busy with $pending")
                }
        }
        if (idle == null) return null

        val attempt = debug.drawAttempts.arm(key = key, suppressCapture = suppressCapture, preparationFault = preparationFault)
        owned.attempt = attempt
        casePresentationKey = onServer { _ -> services.activeTablePresentations.current(tableId) }
        owned.gateClosed = true
        debug.presentationGate.close(tableId, setOf(DRAW_OPERATION))
        val revealedAtSubmit = revealedBaseline(name, tableId, key) ?: return null
        val cursor = AutotestClientResultLog.cursor()
        val choiceMark = markTableRecording(tableId)
        if (!check("[$name] The server marks the recording before the choice", choiceMark != null) || choiceMark == null) return null
        val choice = RuleDecisionSubmission.Choice(DebugNotenDeclarationRuleDecisionResolver.REVEAL_TENPAI_OPTION)
        if (!submitPinned(name, "Revealing tenpai is accepted", playerId, key, GameCommand.SubmitRuleDecision(window, choice))) return null

        val parked = awaitServer(name, "The draw presentation waits at the gate", "the bound draw presentation to wait at the gate", server, tableId, attempt) { sample ->
            attemptFailure(sample, key)?.let { return@awaitServer AutotestWaitOutcome.Failed(it) }
            val observation = sample.observation
            when {
                observation.outcome != null -> AutotestWaitOutcome.Failed("The draw presentation finished before it waited at the gate: ${observation.outcome}")
                observation.bound == null -> AutotestWaitOutcome.Pending("No draw presentation is bound yet")
                !observation.started -> AutotestWaitOutcome.Pending("The bound draw presentation has not started")
                DRAW_OPERATION !in sample.heldOperations -> AutotestWaitOutcome.Pending("The gate holds ${sample.heldOperations}")
                else -> AutotestWaitOutcome.Ready(sample)
            }
        } ?: return null
        check(
            name = "[$name] The draw presentation holds one lease while held",
            passed = parked.pendingOperations.count { it == DRAW_OPERATION } == 1,
            detail = parked.pendingOperations.toString(),
        )
        return HeldDraw(
            name = name,
            tableId = tableId,
            playerId = playerId,
            key = key,
            attempt = attempt,
            source = source,
            connection = connection,
            clientConnection = clientConnection,
            revealedAtSubmit = revealedAtSubmit,
            cursor = cursor,
            choiceMark = choiceMark,
        )
    }

    /**
     * 以保持局面的方式載入流局情境，載入後立刻結束保持，讓本機玩家的操作可以推進局面，見 [DebugHeldScenarioShape.OWN_DISCARD]。
     *
     * @param name 案例名稱。
     * @param server 整合伺服器。
     * @param tableId 牌桌。
     * @param owned 案例自己開的東西。預留換上的場次記為案例擁有，載入失敗或被取消時也是：結束保持與讀取預留是同一個動作，
     *   結束之後不會再有預留。
     * @return 換上的局面。失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.loadHeld(name: String, server: MinecraftServer, tableId: Uuid, owned: CaseResources): DebugHeldScenarioOutcome.Held? {
        val playerId = checkNotNull(client.player).uuid
        val hold = DebugScenarioFixtureHold()
        try {
            val future = try {
                CompletableFuture.supplyAsync(
                    {
                        val player = checkNotNull(server.playerList.getPlayer(playerId)) { "The player is not on the server" }
                        AutotestWorldServices.debug(server).scenario.loadHeld(player, SCENARIO_ID, hold, DebugHeldScenarioShape.OWN_DISCARD)
                    },
                    server,
                ).thenCompose { it }
            } catch (rejected: RejectedExecutionException) {
                return null.also { check("[$name] The scenario loads", passed = false, detail = "The load could not be scheduled: $rejected") }
            }
            val result = awaitFuture("the held scenario load", future)
            val outcome = (result as? AutotestWaitResult.Ready)?.value
            val detail = when {
                result is AutotestWaitResult.Failed -> result.reason
                outcome is DebugHeldScenarioOutcome.Rejected -> "${outcome.reason} (may have been applied: ${outcome.committed})"
                (outcome as? DebugHeldScenarioOutcome.Held)?.tableId != tableId -> "The scenario loaded at another table"
                else -> null
            }
            check("[$name] The scenario loads", detail == null, detail)
            return (outcome as? DebugHeldScenarioOutcome.Held)?.takeIf { detail == null }
        } finally {
            hold.closeAndReservedMatchId()?.let { owned.ownedMatchIds += it }
        }
    }

    /**
     * 等流局前公開聽牌或宣告不聽的選擇對本機玩家開啟。三家摸切期間本機玩家可以對捨牌反應時，以略過回應，局面照樣往流局走。
     *
     * @param name 案例名稱。
     * @param playerId 本機玩家。
     * @param key 這一局的身分。離開這一局、換場或重新載入時以失敗結束。
     * @return 開啟的選擇的識別碼。失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.awaitNotenWindow(name: String, playerId: Uuid, key: DebugDrawAttemptKey): Uuid? {
        val store = AutotestWorldServices.services().authoritativeStore
        while (true) {
            val step = awaitCheck("[$name] The noten declaration opens for the local player", "the noten declaration for the local player") {
                // 判斷與分類都用同一份發布的狀態。
                val published = store.published.value
                fixtureChange(key, published)?.let { return@awaitCheck AutotestWaitOutcome.Failed(it) }
                val game = checkNotNull(published.snapshot.games[key.tableId]) { "fixtureChange accepted a venue without a game" }
                val decision = game.pendingRuleDecision
                val phase = game.tableState.turnPhase
                val outstanding = decision != null && playerId in decision.inputSpecsByPlayerId && playerId !in decision.completedPlayerIds
                when {
                    phase is TurnPhase.RoundOver -> AutotestWaitOutcome.Failed("The round ended without the noten declaration: ${phase.conclusion}")
                    outstanding && decision.timing == RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW -> AutotestWaitOutcome.Ready(NotenStep.Window(decision.id))
                    outstanding -> AutotestWaitOutcome.Failed("Another rule decision opened for the local player: ${decision.timing}")

                    phase is TurnPhase.AwaitingDiscardReaction && playerId in phase.reaction.eligiblePlayerIds && playerId !in phase.reaction.responses ->
                        AutotestWaitOutcome.Ready(NotenStep.Reaction(phase.reaction.id))

                    // 案例只會略過捨牌反應；其他要本機玩家做的事（例如又輪到他摸打）不會自己過去，決策計時也停住了。
                    game.playerDecisionIdentity(playerId, PlayerActionContextResolver()) != null ->
                        AutotestWaitOutcome.Failed("The game waits for a local player action the case does not take at $phase")

                    else -> AutotestWaitOutcome.Pending("The turn is at $phase")
                }
            } ?: return null
            when (step) {
                is NotenStep.Window -> return step.windowId
                is NotenStep.Reaction -> {
                    val command = GameCommand.RespondToDiscard(action = GameAction.Pass, reactionId = step.reactionId)
                    if (!submitPinned(name, "The local player passes on a discard", playerId, key, command)) return null
                }
            }
        }
    }

    /** 等流局前的選擇時遇到的狀況。 */
    private sealed interface NotenStep {
        /**
         * 選擇開啟。
         *
         * @property windowId 選擇的識別碼。
         */
        data class Window(val windowId: Uuid) : NotenStep

        /**
         * 本機玩家可以對捨牌反應。
         *
         * @property reactionId 反應視窗。
         */
        data class Reaction(val reactionId: Uuid) : NotenStep
    }

    /**
     * 場地與載入的那一局有什麼不同，會讓這個案例不可能完成。
     *
     * @param key 載入的那一局。
     * @param published 要判斷的發布狀態。預設讀目前發布的狀態；呼叫端要接著分類同一份狀態時傳入它讀到的那一份。
     * @return 不同之處。仍是這次載入的同一場、同一開局、同一局時為 null。
     */
    private fun fixtureChange(
        key: DebugDrawAttemptKey,
        published: PublishedAuthoritativeState = AutotestWorldServices.services().authoritativeStore.published.value,
    ): String? {
        val game = published.snapshot.games[key.tableId]
        return when {
            published.loadGeneration != key.loadGeneration -> "The authoritative state was reloaded"
            game == null -> "The game is gone"
            game.matchId != key.matchId -> "The match changed to ${game.matchId}"
            game.openingGeneration != key.openingGeneration -> "The opening changed to ${game.openingGeneration}"
            game.tableState.roundSerial != key.roundSerial -> "The round moved on to ${game.tableState.roundSerial}"
            else -> null
        }
    }

    /**
     * 以本機玩家的身分送出一個命令，固定在送出當下等他做的決策與 [key] 這一局：對局已不在等這個決策、或已不是這一局時不執行。
     * 被拒絕的原因是呈現忙碌時，等牌桌的呈現都結束、決策仍沒有變，再送一次。其他拒絕或決策改變都以失敗結束。
     *
     * @param name 案例名稱。
     * @param checkName 檢查內容。
     * @param playerId 本機玩家。
     * @param key 這一局的身分。
     * @param command 命令。命令與服務都送到目前開著的世界，[key] 的載入代數確認仍是同一次載入。
     * @return 命令被接受時為 true。結果已記為一項檢查。
     */
    private suspend fun AutotestContext.submitPinned(
        name: String,
        checkName: String,
        playerId: Uuid,
        key: DebugDrawAttemptKey,
        command: GameCommand,
    ): Boolean {
        val services = AutotestWorldServices.services()
        val coordinator = AutotestWorldServices.debug().gameFlowCoordinator
        fun currentIdentity() = services.authoritativeStore.state.value.games[key.tableId]?.playerDecisionIdentity(playerId, PlayerActionContextResolver())
        val identity = currentIdentity().takeIf { fixtureChange(key) == null }
        if (!check("[$name] $checkName", identity != null, fixtureChange(key) ?: "The game is not waiting for the local player") || identity == null) return false
        while (true) {
            // 在送出命令的同一個執行緒確認仍是這次載入，重新載入同一份存檔時不會把命令送到新的對局。
            val result = withContext(services.dispatchers.main) {
                fixtureChange(key)?.let { return@withContext it }
                coordinator.dispatch(gameId = key.tableId, playerId = playerId, command = command, expectedDecision = identity, expectedMatchId = key.matchId)
            }
            if (result is String) return check("[$name] $checkName", passed = false, detail = result)
            result as GameCommandResult
            if (result.accepted) return check("[$name] $checkName", passed = true)
            if (!isPresentationBusy(result.outcome)) return check("[$name] $checkName", passed = false, detail = "The command was rejected: ${result.outcome}")
            awaitCheck("[$name] The table finishes its presentations before the resubmission", "the table to finish its presentations") {
                val pending = services.presentationBusyTracker.pendingOperations(key.tableId)
                when {
                    fixtureChange(key) != null || currentIdentity() != identity -> AutotestWaitOutcome.Failed("The decision changed while the table was busy")
                    pending.isEmpty() -> AutotestWaitOutcome.Ready(Unit)
                    else -> AutotestWaitOutcome.Pending("Busy with $pending")
                }
            } ?: return false
        }
    }

    /**
     * 拒絕的原因是不是呈現忙碌。
     *
     * @param outcome 命令的結果。
     * @return 是呈現忙碌時為 true。
     */
    private fun isPresentationBusy(outcome: Outcome<Unit, GameError>): Boolean = ((outcome as? Outcome.Error)?.error as? GameError.UnsupportedAction)?.reasonId == GameFlowCoordinator.PRESENTATION_BUSY_REASON_ID

    /**
     * 在伺服器的同一個工作中讀場地的對局與嘗試，交給 [evaluate] 判斷；每次檢查讀一次，前一次讀取還沒完成時繼續等。
     * 流局寫入提交之後、排定演出的回呼在同一段伺服器工作中執行，所以同一個工作讀到已提交的流局時，也讀得到排定的結果。
     *
     * @param name 案例名稱。
     * @param checkName 檢查內容。
     * @param operation 在等什麼。
     * @param server 整合伺服器。
     * @param tableId 牌桌。
     * @param attempt 嘗試。
     * @param recordOnOutcome 嘗試已有結果時是否在同一個工作中取樣牌桌，見 [ServerSample.recording]。
     * @param evaluate 判斷一次讀到的內容。
     * @return 等到的值。沒有等到時為 null，已記錄。
     */
    private suspend fun <T : Any> AutotestContext.awaitServer(
        name: String,
        checkName: String,
        operation: String,
        server: MinecraftServer,
        tableId: Uuid,
        attempt: DebugDrawAttempt,
        recordOnOutcome: Boolean = false,
        evaluate: (ServerSample) -> AutotestWaitOutcome<T>,
    ): T? {
        var pending: CompletableFuture<ServerSample>? = null
        val result = awaitOutcome(operation) {
            val current = pending ?: try {
                CompletableFuture.supplyAsync({ sample(server, tableId, attempt, recordOnOutcome) }, server).also { pending = it }
            } catch (rejected: RejectedExecutionException) {
                return@awaitOutcome AutotestWaitOutcome.Failed("The server read could not be scheduled: $rejected")
            }
            when {
                !current.isDone -> AutotestWaitOutcome.Pending("Waiting for a server read")
                else -> {
                    pending = null
                    try {
                        evaluate(current.join())
                    } catch (failure: CompletionException) {
                        AutotestWaitOutcome.Failed("The server read failed: ${failure.cause ?: failure}")
                    }
                }
            }
        }
        return when (result) {
            is AutotestWaitResult.Ready -> result.value.also { check("[$name] $checkName", passed = true) }
            is AutotestWaitResult.Failed -> null.also { check("[$name] $checkName", passed = false, detail = result.reason) }
        }
    }

    /**
     * 在伺服器執行緒讀一次。
     *
     * @param server 整合伺服器。
     * @param tableId 牌桌。
     * @param attempt 嘗試。
     * @param recordOnOutcome 嘗試已有結果時是否取樣牌桌。
     * @return 讀到的內容。
     */
    private fun sample(server: MinecraftServer, tableId: Uuid, attempt: DebugDrawAttempt, recordOnOutcome: Boolean): ServerSample {
        val debug = AutotestWorldServices.debug()
        val services = AutotestWorldServices.services()
        val observation = debug.drawAttempts.observe(attempt)
        val recording = if (recordOnOutcome && observation.outcome != null) {
            debug.tableTickRecorder.mark(server, tableId)?.let { mark -> debug.tableTickRecorder.recording(tableId)?.upTo(mark) }
        } else {
            null
        }
        return ServerSample(
            loadGeneration = services.authoritativeStore.published.value.loadGeneration,
            game = services.authoritativeStore.state.value.games[tableId],
            observation = observation,
            heldOperations = debug.presentationGate.held(tableId).map { it.operation },
            pendingOperations = services.presentationBusyTracker.pendingOperations(tableId),
            recording = recording,
        )
    }

    /**
     * 嘗試已不可能等到它的那一次演出的原因。
     *
     * - 嘗試已結束或被清掉（例如牌桌的對局結束）。
     * - 記下了身分不同的演出、身分相同的第二次演出，或建立演出之前的例外。
     * - 這一局以流局以外的方式結束。
     * - 流局已提交（場地是這一局、已以流局結束，或已離開這一局），但沒有綁定任何演出。
     *
     * @param sample 讀到的內容。
     * @param key 等待的流局。
     * @return 原因。還可能等到時為 null。
     */
    private fun attemptFailure(sample: ServerSample, key: DebugDrawAttemptKey): String? {
        val observation = sample.observation
        val game = sample.game
        val sameRound = game != null &&
            game.matchId == key.matchId &&
            game.openingGeneration == key.openingGeneration &&
            game.tableState.roundSerial == key.roundSerial
        val conclusion = (game?.tableState?.turnPhase as? TurnPhase.RoundOver)?.conclusion
        val committed = !sameRound || conclusion is RoundConclusion.ExhaustiveDraw
        return when {
            observation.closed -> "The attempt was closed: the table's match ended or the case was cleaned up"
            sameRound && conclusion != null && conclusion !is RoundConclusion.ExhaustiveDraw -> "The round ended with another conclusion: $conclusion"
            observation.publicationFailure != null -> "Scheduling the draw presentation failed: ${observation.publicationFailure}"
            observation.duplicates.isNotEmpty() -> "The same draw was scheduled ${observation.duplicates.size + 1} times"
            observation.others.isNotEmpty() -> "Another draw presentation was scheduled on the table: ${observation.others.map { "${it.matchId}/${it.roundSerial}" }}"
            observation.bound == null && committed -> "The draw was committed without scheduling its presentation"
            else -> null
        }
    }

    /**
     * 送出選擇之前伺服器收下這一場的局結算次數。場地是這一場、這個開局與這一局，而且權威狀態沒有重新載入時才算數；
     * 這一場還沒有任何局結算時為 0。
     *
     * @param name 案例名稱。
     * @param tableId 牌桌。
     * @param key 等待的流局。
     * @return 次數。場地已不是這一局時為 null，已記錄。
     */
    private suspend fun AutotestContext.revealedBaseline(name: String, tableId: Uuid, key: DebugDrawAttemptKey): Int? {
        val read = onServer { _ -> revealedRead(tableId, key, setOf(key.roundSerial)) }
        check("[$name] The server reads the revealed rounds of the fixture", read.mismatch == null, read.mismatch)
        return read.count.takeIf { read.mismatch == null }
    }

    /**
     * 在伺服器執行緒讀這一場已收下的局結算次數，一併確認場地仍是這一場。
     *
     * @param tableId 牌桌。
     * @param key 等待的流局。
     * @param roundSerials 場地的局可以是哪些。
     * @return 讀到的結果。
     */
    private fun revealedRead(tableId: Uuid, key: DebugDrawAttemptKey, roundSerials: Set<Int>): RevealedRead {
        val published = AutotestWorldServices.services().authoritativeStore.published.value
        val game = published.snapshot.games[tableId]
        val mismatch = when {
            published.loadGeneration != key.loadGeneration -> "The load generation changed to ${published.loadGeneration}"
            game == null -> "The game is gone"
            game.matchId != key.matchId -> "The match changed to ${game.matchId}"
            game.openingGeneration != key.openingGeneration -> "The opening changed to ${game.openingGeneration}"
            game.tableState.roundSerial !in roundSerials -> "The round serial is ${game.tableState.roundSerial}"
            else -> null
        }
        return RevealedRead(count = AutotestWorldServices.debug().resultDelivery.revealedRoundCount(tableId, key.matchId), mismatch = mismatch)
    }

    /**
     * 已收下的局結算次數。
     *
     * @property count 次數。
     * @property mismatch 場地已不是這一局時的原因；仍是時為 null。
     */
    private data class RevealedRead(val count: Int, val mismatch: String?)

    /**
     * 放開閘門，等這次流局演出的結果與結算通知，並以讀到結果時那次取樣檢查選擇之後的生成與忙碌標記。
     *
     * @param held 停住的流局。
     * @param runsBody 演出本體是否確認過局並執行。為 true 時要求本體結束時的忙碌標記紀錄，為 false 時要求沒有。
     * @return 結算結果。失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.release(held: HeldDraw, runsBody: Boolean = true): SettledDraw? {
        val debug = AutotestWorldServices.debug()
        val server = checkNotNull(client.singleplayerServer) { "No integrated server" }
        val opened = openGateMarked(held.tableId)
        if (!check("[${held.name}] The server marks the release", opened != null) || opened == null) return null
        val finished = awaitServer(
            name = held.name,
            checkName = "The draw presentation finishes",
            operation = "the outcome of the bound draw presentation",
            server = server,
            tableId = held.tableId,
            attempt = held.attempt,
            recordOnOutcome = true,
        ) { sample ->
            val game = sample.game
            attemptFailure(sample, held.key)?.let { return@awaitServer AutotestWaitOutcome.Failed(it) }
            when {
                sample.observation.outcome != null -> {
                    sample.recording?.let { AutotestWaitOutcome.Ready(sample) } ?: AutotestWaitOutcome.Failed("The table is no longer recorded")
                }

                sample.loadGeneration != held.key.loadGeneration -> AutotestWaitOutcome.Failed("The authoritative state was reloaded before the outcome")
                game == null || game.matchId != held.key.matchId || game.openingGeneration != held.key.openingGeneration ->
                    AutotestWaitOutcome.Failed("The fixture's match is gone before the outcome")

                else -> AutotestWaitOutcome.Pending("The bound draw presentation has no outcome yet")
            }
        } ?: return null
        val observation = finished.observation
        val outcome = checkNotNull(observation.outcome)
        val settled = debug.winPresentationProbe.observations(held.tableId).settled.lastOrNull { it.operation == DRAW_OPERATION && it.matchId == held.key.matchId }
        if (!check("[${held.name}] The settlement is notified before the outcome", settled != null) || settled == null) return null
        val whole = checkNotNull(finished.recording)
        // 紀錄被換掉時，新的紀錄沒有選擇之前與放行時的取樣，之前的生成也不在裡面。
        val sameRecording = whole.samples.any { it.sequence == held.choiceMark.sequence } && whole.samples.any { it.sequence == opened.sequence }
        if (!check("[${held.name}] The table recording is the one started before the choice", sameRecording)) return null
        val recording = whole.after(held.choiceMark)
        checkPresentationSpawnsAfterRelease(held.name, recording, opened)
        val stageSpawns = recording.entities.flatMap { it.spawns }.filter { it.kind == DebugPresentationEntityKind.DRAW_STAGE }
        check("[${held.name}] The draw presentation settles without failure", settled.failure == null, settled.failure.toString())
        check(
            name = "[${held.name}] The draw presentation lease is released before the settlement notification",
            passed = DRAW_OPERATION !in settled.pendingOperations,
            detail = settled.pendingOperations.toString(),
        )
        val bodyEnd = observation.bodyEndPendingOperations
        if (runsBody) {
            check(
                name = "[${held.name}] The draw presentation still holds one lease when its body ends",
                passed = bodyEnd?.count { it == DRAW_OPERATION } == 1,
                detail = bodyEnd.toString(),
            )
        } else {
            check("[${held.name}] The presentation body does not run", bodyEnd == null, bodyEnd.toString())
        }
        val reasonId = finished.game
            ?.takeIf { it.matchId == held.key.matchId && it.openingGeneration == held.key.openingGeneration && it.tableState.roundSerial == held.key.roundSerial }
            ?.let { ((it.tableState.turnPhase as? TurnPhase.RoundOver)?.conclusion as? RoundConclusion.ExhaustiveDraw)?.reason?.id }
        return SettledDraw(
            observation = observation,
            outcome = outcome,
            settled = settled,
            stageAttempts = stageSpawns.size,
            stages = stageSpawns.count { it.inserted },
            reasonId = reasonId,
        )
    }

    /**
     * 只留 [mark] 這次取樣之後的生成。沒有經過正式生成通道就出現的實體不論何時都留下。
     *
     * @receiver 紀錄。
     * @param mark 下界的取樣。
     * @return 截斷後的紀錄。
     */
    private fun DebugTableTickRecording.after(mark: DebugRecordingMark): DebugTableTickRecording = copy(
        entities = entities.mapNotNull { record ->
            record.copy(spawns = record.spawns.filter { it.sequence > mark.sequence }).takeIf { it.spawns.isNotEmpty() || it.unattributed }
        },
    )

    /**
     * 只留到 [upper] 這次取樣為止的生成。
     *
     * @receiver 紀錄。
     * @param upper 上界的取樣。
     * @return 截斷後的紀錄。
     */
    private fun DebugTableTickRecording.upTo(upper: DebugRecordingMark): DebugTableTickRecording = copy(
        samples = samples.filter { it.sequence <= upper.sequence },
        entities = entities.mapNotNull { record ->
            record.copy(spawns = record.spawns.filter { it.sequence <= upper.sequence }).takeIf { it.spawns.isNotEmpty() || it.unattributed }
        },
    )

    /**
     * 請伺服器在這次流局的結果封包都已排出之後送出標記，等客戶端收到，回傳選擇之後到標記之前客戶端記下的事件。
     *
     * @param held 停住過的流局。
     * @param expected 要等的局結算。為 null 時不等任何一局。
     * @param roundSerials 送出標記時場地的局可以是哪些。
     * @param owned 案例自己開的東西，記下標記請求。
     * @return 事件。失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.eventsUntilMarker(held: HeldDraw, expected: RoundResultKey?, roundSerials: Set<Int>, owned: CaseResources): List<AutotestClientResultEvent>? {
        val debug = AutotestWorldServices.debug()
        val request = onServer { _ -> debug.resultMarkers.request(runId, held.connection, held.scope(roundSerials), expected) }
        owned.markers += request
        val sent = when (val result = awaitFuture("the result marker on the server", request.result)) {
            is AutotestWaitResult.Ready -> result.value
            is AutotestWaitResult.Failed -> return null.also { check("[${held.name}] The server sends the result marker", passed = false, detail = result.reason) }
        }
        check("[${held.name}] The server sends the result marker", passed = true)
        return awaitCheck("[${held.name}] The client receives the result marker", "the result marker on the client") {
            if (client.connection !== held.clientConnection) {
                AutotestWaitOutcome.Failed("The client connection changed")
            } else {
                markerReceipt(AutotestClientResultLog.eventsSince(held.cursor), sent, held.clientConnection)
            }
        }
    }

    /**
     * 標記之前客戶端沒有收到任何局結算：沒有身分、沒有正文、沒有聊天訊息；伺服器也沒有收下新的局結算，場地仍是這一場。
     *
     * @param held 停住過的流局。
     * @param settled 放行後的結果。
     * @param owned 案例自己開的東西。
     * @param roundSerials 送出標記與讀取時場地的局可以是哪些。
     */
    private suspend fun AutotestContext.checkNoResult(
        held: HeldDraw,
        settled: SettledDraw,
        owned: CaseResources,
        roundSerials: Set<Int> = setOf(held.key.roundSerial),
    ) {
        val events = eventsUntilMarker(held, expected = null, roundSerials = roundSerials, owned = owned) ?: return
        check("[${held.name}] The client receives no round result before the marker", events.isEmpty(), events.toString())
        val count = seal(held, settled, roundSerials) ?: return
        check("[${held.name}] The server accepts no round result", count == held.revealedAtSubmit, "before=${held.revealedAtSubmit} after=$count")
    }

    /**
     * 客戶端收到標記之後，在伺服器的同一個工作中結束嘗試並做最後一次讀取：場地、桌子來源與連線都和送出標記時的條件相同，
     * 放行之後到這時沒有排入其他流局演出，結果也沒有變。
     *
     * @param held 停住過的流局。
     * @param settled 放行後的結果。
     * @param roundSerials 場地的局可以是哪些。
     * @return 伺服器收下這一場的局結算次數。任何一項不符時為 null，已記錄。
     */
    private suspend fun AutotestContext.seal(held: HeldDraw, settled: SettledDraw, roundSerials: Set<Int>): Int? {
        val debug = AutotestWorldServices.debug()
        val read = onServer { server ->
            SealedRead(
                mismatch = debug.resultMarkers.scopeMismatch(server, held.connection, held.scope(roundSerials)),
                observation = debug.drawAttempts.closeAndObserve(held.attempt),
                count = debug.resultDelivery.revealedRoundCount(held.tableId, held.key.matchId),
            )
        }
        val unchanged = check("[${held.name}] The fixture, table source and connection are unchanged at the seal", read.mismatch == null, read.mismatch)
        val observation = read.observation
        val evidence = when {
            observation.closed -> "The attempt was closed before the seal"
            observation.publicationFailure != null -> "Scheduling a draw presentation failed: ${observation.publicationFailure}"
            observation.duplicates.isNotEmpty() -> "The same draw was scheduled ${observation.duplicates.size + 1} times"
            observation.others.isNotEmpty() -> "Another draw presentation was scheduled: ${observation.others.map { "${it.matchId}/${it.roundSerial}" }}"
            observation.outcome != settled.outcome -> "The outcome changed to ${observation.outcome}"
            else -> null
        }
        val clean = check("[${held.name}] No other draw presentation is scheduled up to the seal", evidence == null, evidence)
        return read.count.takeIf { unchanged && clean }
    }

    /**
     * 結束嘗試時的最後一次讀取。
     *
     * @property mismatch 場地、桌子來源或連線變了的地方。都沒變時為 null。
     * @property observation 結束當下的觀察。
     * @property count 伺服器收下這一場的局結算次數。
     */
    private class SealedRead(val mismatch: String?, val observation: DebugDrawAttemptObservation, val count: Int)

    /**
     * 正常流局，也是其他案例的對照：準備一次、交接時有結果票據、伺服器收下這局的結算、客戶端在標記之前依序收到它的身分、正文與聊天訊息，
     * 流局舞台出現。
     *
     * @param tableId 牌桌。
     * @param owned 案例自己開的東西。
     */
    private suspend fun AutotestContext.checkDrawShown(tableId: Uuid, owned: CaseResources) {
        val name = "draw shown"
        val held = holdDraw(name, tableId, owned) ?: return
        val settled = release(held) ?: return
        val ran = settled.outcome as? ExhaustiveDrawOutcome.Ran
        if (!check("[$name] The presentation runs", ran != null, settled.outcome.toString()) || ran == null) return
        check("[$name] The request is prepared once", settled.observation.preparations == 1)
        check("[$name] The handoff captures a result ticket", ran.captured)
        check("[$name] The request is prepared and staged", ran.prepared && ran.staged && ran.failure == null, ran.toString())
        check("[$name] The draw stage spawns once", settled.stageAttempts == 1 && settled.stages == 1, "${settled.stageAttempts} attempts, ${settled.stages} spawned")
        val revealed = ran.revealed
        if (!check("[$name] The server accepts the round result", revealed != null) || revealed == null) return
        val reasonId = settled.reasonId
        if (!check("[$name] The round ends in an exhaustive draw", reasonId != null) || reasonId == null) return
        val events = eventsUntilMarker(held, expected = revealed, roundSerials = setOf(held.key.roundSerial), owned = owned) ?: return
        val expectedBody = ExpectedRoundResult(key = revealed, connection = held.clientConnection, gameId = tableId.toString(), reasonId = reasonId)
        check("[$name] The client receives exactly the round result before the marker", expectedBody.matches(events), events.toString())
        val count = seal(held, settled, setOf(held.key.roundSerial)) ?: return
        check("[$name] The server holds one more round result", count == held.revealedAtSubmit + 1, "before=${held.revealedAtSubmit} after=$count")
    }

    /**
     * 準備丟錯：故障確實觸發；沒有局結算、客戶端在標記之前也沒收到、沒有流局舞台；確認本局結算後照常往下走。
     *
     * @param tableId 牌桌。
     * @param owned 案例自己開的東西。
     */
    private suspend fun AutotestContext.checkPreparationFault(tableId: Uuid, owned: CaseResources) {
        val name = "preparation fault"
        val held = holdDraw(name, tableId, owned, preparationFault = true) ?: return
        val settled = release(held) ?: return
        val ran = settled.outcome as? ExhaustiveDrawOutcome.Ran
        if (!check("[$name] The presentation runs", ran != null, settled.outcome.toString()) || ran == null) return
        check("[$name] The fault fires", settled.observation.preparationFaultFired)
        check("[$name] The fault is the preparation failure", ran.preparationFailure?.message == DebugDrawAttempts.PREPARATION_FAULT_MESSAGE, ran.preparationFailure.toString())
        check("[$name] The request is prepared once", settled.observation.preparations == 1)
        check("[$name] Nothing is prepared, revealed or staged", !ran.prepared && ran.revealed == null && !ran.staged && ran.failure == null, ran.toString())
        check("[$name] No draw stage is spawned or attempted", settled.stageAttempts == 0, "${settled.stageAttempts} attempts")
        checkNoResult(held, settled, owned)
        checkNextRoundStarts(held)
    }

    /**
     * 交接時沒有結果票據：準備一次、流局舞台照常出現，但伺服器沒有收下局結算，客戶端在標記之前也沒收到。
     *
     * @param tableId 牌桌。
     * @param owned 案例自己開的東西。
     */
    private suspend fun AutotestContext.checkNoResultTicket(tableId: Uuid, owned: CaseResources) {
        val name = "no result ticket"
        val held = holdDraw(name, tableId, owned, suppressCapture = true) ?: return
        val settled = release(held) ?: return
        val ran = settled.outcome as? ExhaustiveDrawOutcome.Ran
        if (!check("[$name] The presentation runs", ran != null, settled.outcome.toString()) || ran == null) return
        check("[$name] The capture is suppressed", settled.observation.captureSuppressed)
        check("[$name] The handoff captures no result ticket", !ran.captured)
        check("[$name] The request is prepared once and staged", settled.observation.preparations == 1 && ran.prepared && ran.staged && ran.failure == null, ran.toString())
        check("[$name] Nothing is revealed", ran.revealed == null)
        check("[$name] The draw stage spawns once", settled.stageAttempts == 1 && settled.stages == 1, "${settled.stageAttempts} attempts, ${settled.stages} spawned")
        checkNoResult(held, settled, owned)
    }

    /**
     * 局序前進：流局演出停住時對局換到下一局。放行後舊局的演出在確認局時略過：沒有準備、沒有流局舞台、伺服器沒有收下局結算、
     * 客戶端在標記之前也沒收到。正向對照是正常流局的案例。
     *
     * @param tableId 牌桌。
     * @param owned 案例自己開的東西。
     */
    private suspend fun AutotestContext.checkRoundAdvance(tableId: Uuid, owned: CaseResources) {
        val name = "round serial advance"
        val held = holdDraw(name, tableId, owned) ?: return
        val expected = heldRoundGame(tableId, held.key.matchId, held.key.roundSerial, held.key.openingGeneration)
        if (!check("[$name] The held round is the table's current game", expected != null) || expected == null) return
        val pending = AutotestWorldServices.services().presentationBusyTracker.pendingOperations(tableId)
        check("[$name] Only the draw presentation holds a lease before the advance", pending == listOf(DRAW_OPERATION), pending.toString())
        if (!advanceRoundIdentity(name, tableId, expected, AutotestRoundAdvance.ROUND_SERIAL, expectedLoadGeneration = held.key.loadGeneration)) return
        val advanced = held.key.roundSerial + 1
        val settled = release(held, runsBody = false) ?: return
        val expectedOutcome = ExhaustiveDrawOutcome.Skipped(stale = true, currentRoundSerial = advanced)
        check("[$name] The presentation is skipped by the round check", settled.outcome == expectedOutcome, settled.outcome.toString())
        check("[$name] Nothing is prepared", settled.observation.preparations == 0)
        check("[$name] No draw stage is spawned or attempted", settled.stageAttempts == 0, "${settled.stageAttempts} attempts")
        checkNoResult(held, settled, owned, roundSerials = setOf(advanced))
    }

    /**
     * 確認本局結算後照常往下走：本局結算後的確認開啟時以本機玩家確認，之後同一場進入下一局，或整場依規則正常結束、回到房間
     * （房間記下這一場的結果）。
     *
     * - 等確認時：局不再是結束狀態、確認開啟卻不等本機玩家、或開啟了別的決策，都以失敗結束。決策計時停住，
     *   這些情況不會自己過去。
     * - 等下一局時：對局沒有留下這一場的結果就消失（例如中止或牌桌被移除）、場地換成另一場、權威狀態重新載入，
     *   或同一局又要本機玩家回應，都以失敗結束。
     *
     * @param held 停住過的流局。
     */
    private suspend fun AutotestContext.checkNextRoundStarts(held: HeldDraw) {
        val store = AutotestWorldServices.services().authoritativeStore
        val window = awaitCheck("[${held.name}] The round end confirmation opens", "the round end confirmation for the local player") {
            val published = store.published.value
            val game = published.snapshot.games[held.tableId]
            val decision = game?.pendingRuleDecision
            val outstanding = decision != null && held.playerId in decision.inputSpecsByPlayerId && held.playerId !in decision.completedPlayerIds
            when {
                published.loadGeneration != held.key.loadGeneration -> AutotestWaitOutcome.Failed("The authoritative state was reloaded")
                game == null || game.matchId != held.key.matchId || game.openingGeneration != held.key.openingGeneration ->
                    AutotestWaitOutcome.Failed("The match is gone or replaced")

                game.tableState.roundSerial != held.key.roundSerial -> AutotestWaitOutcome.Failed("The round moved on to ${game.tableState.roundSerial} without the confirmation")
                game.tableState.turnPhase !is TurnPhase.RoundOver -> AutotestWaitOutcome.Failed("The round is no longer over: ${game.tableState.turnPhase}")
                outstanding && decision.timing == RuleDecisionTiming.ROUND_END -> AutotestWaitOutcome.Ready(decision.id)
                decision?.timing == RuleDecisionTiming.ROUND_END -> AutotestWaitOutcome.Failed("The round end confirmation does not wait for the local player")
                decision != null -> AutotestWaitOutcome.Failed("Another rule decision opened instead: ${decision.timing}")
                else -> AutotestWaitOutcome.Pending("No round end confirmation yet")
            }
        } ?: return
        val confirm = GameCommand.SubmitRuleDecision(window, RuleDecisionSubmission.Confirmed)
        if (!submitPinned(held.name, "The round end is confirmed", held.playerId, held.key, confirm)) return
        awaitCheck("[${held.name}] The match moves on to the next round or ends normally", "the next round or the normal end of the match") {
            // 對局、房間與載入代數從同一份發布的狀態讀，整場結束時對局與房間同時換上。
            val published = store.published.value
            val game = published.snapshot.games[held.tableId]
            val lastResult = published.snapshot.rooms[held.tableId]?.lastMatchResult?.matchId
            when {
                published.loadGeneration != held.key.loadGeneration -> AutotestWaitOutcome.Failed("The authoritative state was reloaded")
                game?.matchId == held.key.matchId && game.tableState.roundSerial > held.key.roundSerial -> AutotestWaitOutcome.Ready("next round ${game.tableState.roundSerial}")
                game == null && lastResult == held.key.matchId -> AutotestWaitOutcome.Ready("match ended normally, back in the room")
                game == null -> AutotestWaitOutcome.Failed("The game is gone without its normal end result")
                game.matchId != held.key.matchId -> AutotestWaitOutcome.Failed("The table holds another match ${game.matchId}")
                // 確認之後同一局又要本機玩家回應時，案例不會再送任何東西，決策計時也停住了。
                game.playerDecisionIdentity(held.playerId, PlayerActionContextResolver()) != null ->
                    AutotestWaitOutcome.Failed("The round waits for another local player decision after the confirmation")

                else -> AutotestWaitOutcome.Pending("The match has not moved on yet")
            }
        }
    }

    /** 這個步驟中止對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_draw_presentations"

    /** 牌山快摸完、輪到本機玩家打出剛摸的牌，之後要選擇公開聽牌或宣告不聽的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/noten_declaration_exhaustive_draw"

    /** 流局演出在等待點與忙碌標記上的操作名稱。 */
    private const val DRAW_OPERATION = "publishExhaustiveDrawSettlement"
}
