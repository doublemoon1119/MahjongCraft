@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawSettledSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugPresentationEntityKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugSettledWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugNotenDeclarationRuleDecisionResolver
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 流局結算演出的準備與交接，包括中途失敗：可宣告不聽的流局情境走到流局，流局演出停在呈現閘門上，故障案例先武裝一個故障，放行後檢查
 * 伺服器端快照、伺服器收下的局結算與畫面。
 *
 * - 每個案例重新開一局、載入情境，結束時（包括檢查失敗而提早結束時）放開閘門、中止對局、換回房間設定並清掉探針紀錄。
 * - 停住時流局演出的忙碌標記有一筆，本體有執行的案例在本體結束時的快照仍有一筆，結算通知到達時已不在。
 * - 客戶端「沒收到」的判斷都等到同步界線之後。
 */
internal object AutotestDrawPresentationStep : AutotestStep {
    override val id: String = "draw-presentations"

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
     * 執行一個案例。開始前清掉探針紀錄並開始伺服器每一刻的紀錄，之前在這張桌子上的和牌與流局不算進案例。
     * 結束時收拾：放開閘門、中止對局、換回房間設定，最後停止伺服器每一刻的紀錄並清掉探針紀錄。每一步各自執行，一步丟錯不影響其他步驟。
     *
     * @param tableId 牌桌。
     * @param case 案例。
     * @param original 步驟開始時的房間設定。情境換掉了規則，每個案例結束時換回來。
     * @return 每一步收拾都成功、牌桌回到原本設定的房間時為 true。為 false 時之後的案例不執行。
     */
    private suspend fun AutotestContext.runCase(tableId: Uuid, case: DrawCase, original: GameConfig): Boolean {
        AutotestWorldServices.debug().winPresentationProbe.clear(tableId)
        watchTableTicks(tableId)
        var cleaned = false
        try {
            case.run(this, tableId)
        } finally {
            cleaned = withContext(NonCancellable) { cleanUpCase(tableId, case.name, original) }
        }
        return cleaned
    }

    /**
     * [runCase] 的收拾。不論前面的步驟如何，最後都停止伺服器每一刻的紀錄並清掉探針紀錄。
     *
     * @param tableId 牌桌。
     * @param name 案例名稱。
     * @param original 步驟開始時的房間設定。
     * @return 每一步收拾都成功、牌桌回到原本設定的房間時為 true。
     */
    private suspend fun AutotestContext.cleanUpCase(tableId: Uuid, name: String, original: GameConfig): Boolean {
        var cleaned = false
        val key = casePresentationKey
        casePresentationKey = null
        var probeCleared = false
        try {
            cleaned = restoreTable(tableId, name, original, key)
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
     * @param tableId 牌桌。
     * @param name 案例名稱。
     * @param original 步驟開始時的房間設定。
     * @param casePresentationKey 案例停住演出時的表演識別碼。沒走到那一步時為 null，改用中止對局之前的識別碼。
     * @return 每一步都成功、牌桌回到原本設定的房間時為 true。
     */
    private suspend fun AutotestContext.restoreTable(tableId: Uuid, name: String, original: GameConfig, casePresentationKey: Uuid?): Boolean {
        val gateOpened = cleanupStep(name, "open the gate") { AutotestWorldServices.debug().presentationGate.open(tableId) } != null
        val presentationBefore = casePresentationKey ?: onServer { _ -> AutotestWorldServices.services().activeTablePresentations.current(tableId) }
        // 案例可能已經中止了自己的對局，那時沒有要記下的內容。
        val endingMatch = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId
        // 記錄失敗時照樣中止對局並還原設定，只是不做依記錄的移除檢查。
        val recorded = if (endingMatch == null) {
            RecordedTableContent(tiles = emptySet(), props = emptySet())
        } else {
            cleanupStep(name, "record the table") { recordTableContent(name, tableId, endingMatch) }
        }
        val inRoom = cleanupStep(name, "end the match") { endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends a draw presentation case") } == true
        if (!check("[$name] The table is a room at the end of the case", inRoom)) return false
        val tableCleared = recorded != null && cleanupStep(name, "check the table is cleared") { checkTableCleared(name, tableId, presentationBefore, recorded) } == true
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig == original) return gateOpened && tableCleared
        val restored = cleanupStep(name, "restore the room settings") { applyRoomSettings(tableId, original, "[$name] The room uses its original settings") } == true
        return restored && gateOpened && tableCleared
    }

    /** 目前案例停住演出時的表演識別碼，收拾時確認它已失效。案例收拾時清掉。 */
    private var casePresentationKey: Uuid? = null

    /**
     * 一個案例。
     *
     * @property name 報告中的案例名稱。
     * @property run 案例內容。
     */
    private class DrawCase(val name: String, val run: suspend AutotestContext.(Uuid) -> Unit)

    /** 所有案例，依執行順序。 */
    private val DRAW_CASES: List<DrawCase> = listOf(
        DrawCase("draw shown") { tableId -> checkDrawShown(tableId) },
        DrawCase("preparation fault") { tableId -> checkPreparationFault(tableId) },
        DrawCase("no result ticket") { tableId -> checkNoResultTicket(tableId) },
        DrawCase("round serial advance") { tableId -> checkRoundAdvance(tableId) },
    )

    /**
     * 停在閘門上的流局演出。
     *
     * @property name 報告中的案例名稱。
     * @property tableId 牌桌。
     * @property matchId 場次。
     * @property playerId 本機玩家。
     * @property roundSerial 流局的那一局的局序。
     * @property openingGeneration 流局的那一局的開局世代。
     * @property revealedAtSubmit 送出選擇之前伺服器收下這一場的局結算次數。
     */
    private class HeldDraw(
        val name: String,
        val tableId: Uuid,
        val matchId: Uuid,
        val playerId: Uuid,
        val roundSerial: Int,
        val openingGeneration: Long,
        val revealedAtSubmit: Int,
    )

    /**
     * 演出結算後收集的結果。
     *
     * @property settled 這次流局演出的結算通知。
     * @property snapshot 演出本體結束時的快照。本體沒有執行時為 null。
     * @property stages 案例中伺服器記到的這張桌子的流局舞台數，包含生成後很快移除的。
     */
    private class SettledDraw(val settled: DebugSettledWork, val snapshot: DebugDrawSettledSnapshot?, val stages: Int)

    /**
     * 開一局、載入流局情境、打出剛摸的牌，等三家摸切完、流局前的選擇開啟後關上閘門，選擇公開聽牌，等流局演出停在閘門上。
     *
     * @param name 案例名稱。
     * @param tableId 牌桌。
     * @param arm 送出選擇之前武裝故障。
     * @return 停住的流局。任一步失敗時為 null。
     */
    private suspend fun AutotestContext.holdDraw(name: String, tableId: Uuid, arm: () -> Unit = {}): HeldDraw? {
        if (!check("[$name] A game is ready", ensureGameRunning())) return null
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        val answered = waitUntil(LOAD_TIMEOUT) { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result within $LOAD_TIMEOUT" }
        if (!check("[$name] The scenario loads", answered && feedback.succeeded, detail)) return null
        if (!check("[$name] The scenario presentation finishes", waitUntilTableIdle())) return null

        val services = AutotestWorldServices.services()
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val loaded = services.gameRepository.getGame(tableId)
        val drawn = loaded?.tableState?.players?.firstOrNull { it.id == playerId }?.hand?.lastDrawn
        if (!check("[$name] The local player holds the drawn tile", loaded != null && drawn != null) || loaded == null || drawn == null) return null
        if (!check("[$name] The drawn tile is discarded", dispatch(tableId, playerId, GameCommand.Discard(drawn.id)))) return null

        var windowId: Uuid? = null
        val opened = waitUntil(DRAW_TIMEOUT) {
            val decision = services.gameRepository.getGame(tableId)?.takeIf { it.matchId == loaded.matchId }?.pendingRuleDecision
            windowId = decision?.takeIf { it.timing == RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW && playerId in it.step.inputSpecsByPlayerId }?.id
            windowId != null
        }
        val window = windowId
        if (!check("[$name] The noten declaration opens for the local player", opened && window != null) || window == null) return null
        if (!check("[$name] The table is idle before the choice", waitUntilTableIdle())) return null

        val debug = AutotestWorldServices.debug()
        arm()
        casePresentationKey = onServer { _ -> AutotestWorldServices.services().activeTablePresentations.current(tableId) }
        debug.presentationGate.close(tableId)
        val revealedAtSubmit = revealedRounds(tableId, loaded.matchId)
        val choice = RuleDecisionSubmission.Choice(DebugNotenDeclarationRuleDecisionResolver.REVEAL_TENPAI_OPTION)
        if (!check("[$name] Revealing tenpai is accepted", dispatch(tableId, playerId, GameCommand.SubmitRuleDecision(window, choice)))) return null
        val held = waitUntil(SETTLEMENT_TIMEOUT) { debug.presentationGate.held(tableId).any { it.operation == DRAW_OPERATION } }
        if (!check("[$name] The draw presentation waits at the gate", held, debug.presentationGate.held(tableId).toString())) return null
        val pending = services.presentationBusyTracker.pendingOperations(tableId)
        check("[$name] The draw presentation holds one lease while held", pending.count { it == DRAW_OPERATION } == 1, pending.toString())
        return HeldDraw(
            name = name,
            tableId = tableId,
            matchId = loaded.matchId,
            playerId = playerId,
            roundSerial = loaded.tableState.roundSerial,
            openingGeneration = loaded.openingGeneration,
            revealedAtSubmit = revealedAtSubmit,
        )
    }

    /**
     * 以本機玩家的身分在伺服器送出命令。
     *
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @param command 命令。
     * @return 對局接受命令時為 true。
     */
    private suspend fun dispatch(tableId: Uuid, playerId: Uuid, command: GameCommand): Boolean {
        val services = AutotestWorldServices.services()
        return withContext(services.dispatchers.main) { AutotestWorldServices.debug().gameFlowCoordinator.dispatch(tableId, playerId, command).accepted }
    }

    /**
     * 放開閘門，等這次流局演出的結算通知，並檢查忙碌標記。
     *
     * @param held 停住的流局。
     * @param runsBody 演出本體是否執行。為 true 時要求本體結束的快照，為 false 時要求沒有快照。
     * @return 結算結果。時限內沒有通知時為 null。
     */
    private suspend fun AutotestContext.release(held: HeldDraw, runsBody: Boolean = true): SettledDraw? {
        val debug = AutotestWorldServices.debug()
        val opened = openGateMarked(held.tableId)
        if (!check("[${held.name}] The server marks the release", opened != null) || opened == null) return null
        var observed: Pair<DebugSettledWork, DebugDrawSettledSnapshot?>? = null
        waitUntil(SETTLEMENT_TIMEOUT) {
            val observations = debug.winPresentationProbe.observations(held.tableId)
            val settled = observations.settled.lastOrNull { it.operation == DRAW_OPERATION && it.matchId == held.matchId } ?: return@waitUntil false
            observed = settled to observations.draws.lastOrNull()
            true
        }
        val notification = observed
        if (!check("[${held.name}] The draw presentation settles", notification != null) || notification == null) return null
        val recording = tableRecordingAfterNow(held.tableId)
        if (!check("[${held.name}] The server samples the table after the settlement", recording != null) || recording == null) return null
        checkPresentationSpawnsAfterRelease(held.name, recording, opened)
        val settled = SettledDraw(notification.first, notification.second, recording.spawnedEntities().count { it.kind == DebugPresentationEntityKind.DRAW_STAGE })
        check("[${held.name}] The draw presentation settles without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check(
            name = "[${held.name}] The draw presentation lease is released before the settlement notification",
            passed = DRAW_OPERATION !in settled.settled.pendingOperations,
            detail = settled.settled.pendingOperations.toString(),
        )
        val snapshot = settled.snapshot
        if (!runsBody) {
            check("[${held.name}] The presentation body does not run", snapshot == null)
            return settled
        }
        if (!check("[${held.name}] The presentation body reports its end", snapshot != null) || snapshot == null) return null
        check(
            name = "[${held.name}] The draw presentation still holds one lease when its body ends",
            passed = snapshot.pendingOperations.count { it == DRAW_OPERATION } == 1,
            detail = snapshot.pendingOperations.toString(),
        )
        return settled
    }

    /**
     * 正常流局，也是其他案例的對照：準備一次、交接時有結果票據、伺服器收下這局的結算、客戶端收到、流局舞台出現。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkDrawShown(tableId: Uuid) {
        val name = "draw shown"
        val chatBaseline = roundResultLines()
        val held = holdDraw(name, tableId) ?: return
        val settled = release(held) ?: return
        val snapshot = checkNotNull(settled.snapshot)
        check("[$name] The request is prepared once", AutotestWorldServices.debug().winPresentationProbe.observations(tableId).preparations == 1)
        check("[$name] The handoff captures a result ticket", snapshot.captured)
        check("[$name] The request is prepared and staged", snapshot.prepared && snapshot.staged)
        val revealed = revealedRounds(tableId, held.matchId)
        check("[$name] The server accepts the round result", revealed == held.revealedAtSubmit + 1, "before=${held.revealedAtSubmit} after=$revealed")
        check("[$name] The client receives the round result", waitUntil(SYNC_TIMEOUT) { roundResultLines() > chatBaseline })
        check("[$name] The draw stage spawns", settled.stages == 1, "${settled.stages} stages")
    }

    /**
     * 準備丟錯：故障確實觸發；沒有局結算、客戶端在同步界線之後也沒收到、沒有流局舞台；確認本局結算後照常往下走。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkPreparationFault(tableId: Uuid) {
        val name = "preparation fault"
        val probe = AutotestWorldServices.debug().winPresentationProbe
        val chatBaseline = roundResultLines()
        val held = holdDraw(name, tableId) { probe.armPreparationFault(tableId) } ?: return
        val settled = release(held) ?: return
        val snapshot = checkNotNull(settled.snapshot)
        val observations = probe.observations(tableId)
        check("[$name] The fault fires", observations.preparationFaultFired)
        check("[$name] The request is prepared once", observations.preparations == 1)
        check("[$name] Nothing is prepared or staged", !snapshot.prepared && !snapshot.staged)
        check("[$name] The server accepts no round result", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        check("[$name] No draw stage spawns", settled.stages == 0, "${settled.stages} stages")
        if (!check("[$name] The client reaches the sync boundary", awaitSyncBoundary())) return
        check("[$name] The client receives no round result", roundResultLines() == chatBaseline, "${roundResultLines() - chatBaseline} new")
        checkNextRoundStarts(held)
    }

    /**
     * 交接時沒有結果票據：準備一次、流局舞台照常出現，但伺服器沒有收下局結算，客戶端在同步界線之後也沒收到。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkNoResultTicket(tableId: Uuid) {
        val name = "no result ticket"
        val probe = AutotestWorldServices.debug().winPresentationProbe
        val chatBaseline = roundResultLines()
        val held = holdDraw(name, tableId) { probe.armCaptureSuppression(tableId) } ?: return
        val settled = release(held) ?: return
        val snapshot = checkNotNull(settled.snapshot)
        val observations = probe.observations(tableId)
        check("[$name] The capture is suppressed", observations.captureSuppressed)
        check("[$name] The handoff captures no result ticket", !snapshot.captured)
        check("[$name] The request is prepared once and staged", observations.preparations == 1 && snapshot.prepared && snapshot.staged)
        check("[$name] The server accepts no round result", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        check("[$name] The draw stage spawns", settled.stages == 1, "${settled.stages} stages")
        if (!check("[$name] The client reaches the sync boundary", awaitSyncBoundary())) return
        check("[$name] The client receives no round result", roundResultLines() == chatBaseline, "${roundResultLines() - chatBaseline} new")
    }

    /**
     * 局序前進：流局演出停住時對局換到下一局。放行後舊局的演出不執行：沒有準備、沒有流局舞台、伺服器沒有收下局結算、
     * 同步界線之後客戶端也沒收到。正向對照是正常流局的案例。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkRoundAdvance(tableId: Uuid) {
        val name = "round serial advance"
        val chatBaseline = roundResultLines()
        val held = holdDraw(name, tableId) ?: return
        val expected = heldRoundGame(tableId, held.matchId, held.roundSerial, held.openingGeneration)
        if (!check("[$name] The held round is the table's current game", expected != null) || expected == null) return
        val pending = AutotestWorldServices.services().presentationBusyTracker.pendingOperations(tableId)
        check("[$name] Only the draw presentation holds a lease before the advance", pending == listOf(DRAW_OPERATION), pending.toString())
        check("[$name] The server has accepted no round result while held", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        if (!advanceRoundIdentity(name, tableId, expected, AutotestRoundAdvance.ROUND_SERIAL)) return
        val settled = release(held, runsBody = false) ?: return
        check("[$name] Nothing is prepared", AutotestWorldServices.debug().winPresentationProbe.observations(tableId).preparations == 0)
        check("[$name] No draw stage spawns", settled.stages == 0, "${settled.stages} stages")
        check("[$name] The server accepts no round result", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        if (!check("[$name] The client reaches the sync boundary", awaitSyncBoundary())) return
        check("[$name] The client receives no round result", roundResultLines() == chatBaseline, "${roundResultLines() - chatBaseline} new")
    }

    /**
     * 確認本局結算後照常往下走：本局結算後的確認開啟時以本機玩家確認，之後同一場進入下一局，或整場依規則正常結束、回到房間
     * （房間記下這一場的結果；中止的對局不留結果）。
     *
     * @param held 停住過的流局。
     */
    private suspend fun AutotestContext.checkNextRoundStarts(held: HeldDraw) {
        val repository = AutotestWorldServices.services().gameRepository
        var windowId: Uuid? = null
        val opened = waitUntil(SETTLEMENT_TIMEOUT) {
            val decision = repository.getGame(held.tableId)?.takeIf { it.matchId == held.matchId }?.pendingRuleDecision
            windowId = decision?.takeIf { it.timing == RuleDecisionTiming.ROUND_END && held.playerId in it.step.inputSpecsByPlayerId }?.id
            windowId != null
        }
        val window = windowId
        if (!check("[${held.name}] The round end confirmation opens", opened && window != null) || window == null) return
        if (!check("[${held.name}] The round end is confirmed", dispatch(held.tableId, held.playerId, GameCommand.SubmitRuleDecision(window, RuleDecisionSubmission.Confirmed)))) return
        val rooms = AutotestWorldServices.services().roomRepository
        var outcome: String? = null
        waitUntil(SETTLEMENT_TIMEOUT) {
            val game = repository.getGame(held.tableId)
            outcome = when {
                game?.matchId == held.matchId && game.tableState.roundSerial > held.roundSerial -> "next round ${game.tableState.roundSerial}"
                game == null && rooms.getRoom(held.tableId)?.lastMatchResult?.matchId == held.matchId -> "match ended normally, back in the room"
                else -> null
            }
            outcome != null
        }
        check("[${held.name}] The match moves on to the next round or ends normally", outcome != null, outcome)
    }

    /** 這個步驟中止對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_draw_presentations"

    /** 牌山快摸完、流局前要選擇公開聽牌或宣告不聽的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/noten_declaration_exhaustive_draw"

    /** 流局演出在等待點與忙碌標記上的操作名稱。 */
    private const val DRAW_OPERATION = "publishExhaustiveDrawSettlement"

    /** 等用戶端收到變化的最長時間。 */
    private val SYNC_TIMEOUT = 10.seconds

    /** 等場景載入結果的最長時間。 */
    private val LOAD_TIMEOUT = 3.minutes

    /** 打出剛摸的牌後，等三家摸切完、流局前的選擇開啟的最長時間。 */
    private val DRAW_TIMEOUT = 60.seconds

    /** 等演出停住、結算與換局的最長時間。 */
    private val SETTLEMENT_TIMEOUT = 60.seconds
}
