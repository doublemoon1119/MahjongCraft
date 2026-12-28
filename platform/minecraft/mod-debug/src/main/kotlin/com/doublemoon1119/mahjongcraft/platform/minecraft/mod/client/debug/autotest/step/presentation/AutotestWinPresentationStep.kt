package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultEvent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientRunner.Companion.withStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.AutotestRoundAdvance
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.RecordedTableContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.advanceRoundIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.awaitSyncBoundary
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.checkPresentationSpawnsAfterRelease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.checkTableCleared
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.cleanupStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.heldRoundGame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.markTableRecording
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.openGateMarked
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.recordTableContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.revealedRounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.spawnedEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.stopWatchingTableTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.tableRecordingAfterNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.tableRecordingUntil
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.watchTableTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugCueResolverFault
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugOverlayKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugOverlaySample
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugPresentationEntityKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugRecordingMark
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugSettledWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableGameSample
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecording
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTileKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTileSample
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugWinSettledSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.findManagedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.HandRevealSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.rotationDegrees
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 和牌演出的收尾，包括各種中途失敗：自摸一發的和牌演出停在呈現閘門上，要測失敗的案例先讓演出的某一步故意失敗，放行後檢查伺服器端快照與畫面。
 *
 * - 每個案例重新開一局、載入情境，結束時（包括檢查失敗而提早結束時）放開閘門、清掉故障與覆寫、關閉續打模式並中止對局。
 * - 停住時和牌演出的忙碌標記有一筆，本體走到收尾的案例在本體結束時的快照仍有一筆，結算通知到達時已不在。自摸之後排在它後面的其他呈現工作
 *   也可能持有忙碌標記，不影響判斷。
 * - 期望的期限由實際生成的實體推得：慶祝特效、展示舞台與結算面板各自結束時間中最晚者，稱為實際最晚結束。
 * - 加速的一輪中，其他案例在執行器的刻速租約下執行；存檔離開再進入的案例會換掉整合伺服器，在租約之外、其他案例之後執行。
 */
internal object AutotestWinPresentationStep : AutotestStep {
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.SELF

    override val id: String = "win-presentations"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table"))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        // 存檔離開再進入的案例會換掉整合伺服器，不能在刻速租約下執行；其他案例在租約下執行。
        val (reloading, leased) = WIN_CASES.partition { it.reloadsWorld }
        var passed = true
        val restored = context.withStepTickLease(context.client.singleplayerServer) {
            for (case in leased) {
                if (!context.runCase(tableId, case, checkNotNull(original))) {
                    passed = false
                    return@withStepTickLease
                }
            }
        }
        if (!passed || !restored) return
        for (case in reloading) {
            if (!context.runCase(tableId, case, checkNotNull(original))) return
        }
    }

    /**
     * 執行一個案例。開始前清掉探針紀錄並重新開始伺服器每一刻的紀錄，之前在這張桌子上的和牌與流局不算進案例。
     * 結束時收拾：放開閘門、清掉故障與覆寫、關閉續打模式、中止對局、確認測試排入哨兵的牌已收掉、換回房間設定，
     * 最後清掉探針紀錄。每一步各自執行，一步丟錯不影響其他步驟。
     *
     * @param tableId 牌桌。
     * @param case 案例。
     * @param original 步驟開始時的房間設定。情境可能換掉規則，每個案例結束時換回來。
     * @return 每一步收拾都成功、牌桌回到原本設定的房間時為 true。為 false 時之後的案例不執行。
     */
    private suspend fun AutotestContext.runCase(tableId: Uuid, case: WinCase, original: GameConfig): Boolean {
        AutotestWorldServices.debug().winPresentationProbe.clear(tableId)
        watchTableTicks(tableId)
        var cleaned = false
        try {
            AutotestClientResultLog.startRecording()
            case.run(this, tableId)
        } finally {
            try {
                cleaned = withContext(NonCancellable) { cleanUpCase(tableId, case.name, original) }
            } finally {
                AutotestClientResultLog.stopRecording()
            }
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
        val debug = AutotestWorldServices.debug()
        var cleaned = cleanupStep(name, "open the gate") { debug.presentationGate.open(tableId) } != null
        cleaned = cleanupStep(name, "restore the showcase spawn") { debug.spawnFault.restore(tableId, SHOWCASE_SPAWN_SOURCE) } != null && cleaned
        cleaned = cleanupStep(name, "clear the showcase override") { debug.winShowcaseOverride.clear(tableId) } != null && cleaned
        cleaned = cleanupStep(name, "disarm the cue fault") { DebugCueResolverFault.disarm() } != null && cleaned
        val continuingOff = cleanupStep(name, "turn the continuing win mode off") {
            AutotestWorldServices.services().gameRepository.getGame(tableId) == null || runCheckedCommand("mahjongcraft debug continuing_win off")
        } == true
        cleaned = continuingOff && cleaned
        val presentationBefore = casePresentationKey ?: onServer { _ -> AutotestWorldServices.services().activeTablePresentations.current(tableId) }
        // 案例可能已經中止了自己的對局，那時沒有要記下的內容。
        val endingMatch = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId
        // 記錄失敗時照樣中止對局並還原設定，只是不做依記錄的移除檢查。
        val recorded = if (endingMatch == null) {
            RecordedTableContent(tiles = emptySet(), props = emptySet())
        } else {
            cleanupStep(name, "record the table") { recordTableContent(name, tableId, endingMatch) }
        }
        val inRoom = cleanupStep(name, "end the match") { endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends a win presentation case") } == true
        if (!check("[$name] The table is a room at the end of the case", inRoom)) return false
        val tableCleared = recorded != null && cleanupStep(name, "check the table is cleared") { checkTableCleared(name, tableId, presentationBefore, recorded) } == true
        val sentinelRemoved = cleanupStep(name, "check the test sentinel") {
            val fault = debug.winPresentationProbe.observations(tableId).restoreFault
            val sentinelTileId = fault?.targetTileId ?: return@cleanupStep true
            val sentinelMatchId = checkNotNull(fault.targetMatchId)
            val removed = waitUntil { onServer { server -> findManagedTile(server, sentinelMatchId, sentinelTileId) == null } }
            check("[$name] The tile carrying the test sentinel is removed with the match", removed)
        } == true
        cleaned = sentinelRemoved && tableCleared && cleaned
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig == original) return cleaned
        val restored = cleanupStep(name, "restore the room settings") { applyRoomSettings(tableId, original, "[$name] The room uses its original settings") } == true
        return restored && cleaned
    }

    /** 目前案例停住演出時的表演識別碼，收拾時確認它已失效。案例收拾時清掉。 */
    private var casePresentationKey: Uuid? = null

    /**
     * 一個案例。
     *
     * @property name 報告中的案例名稱。
     * @property reloadsWorld 案例是否存檔離開再進入世界。這樣的案例不在刻速租約下執行，排在其他案例之後。
     * @property run 案例內容。
     */
    private class WinCase(val name: String, val reloadsWorld: Boolean = false, val run: suspend AutotestContext.(Uuid) -> Unit)

    /** 所有案例，依執行順序。 */
    private val WIN_CASES: List<WinCase> = listOf(
        WinCase("round ends") { tableId -> checkRoundEnds(tableId) },
        WinCase("skipped") { tableId -> checkSkipped(tableId) },
        WinCase("continuing") { tableId -> checkContinuing(tableId, showcase = false) },
        WinCase("continuing score changes only") { tableId -> checkContinuingScoreChangesOnly(tableId) },
        WinCase("orphan continuation wait") { tableId -> checkOrphanContinuationWait(tableId) },
        WinCase("continuing showcase") { tableId -> checkContinuing(tableId, showcase = true) },
        WinCase("adjuster fault") { tableId -> checkAdjusterFault(tableId) },
        WinCase("hide fault") { tableId -> checkHideFault(tableId, cancellation = false) },
        WinCase("hide cancellation") { tableId -> checkHideFault(tableId, cancellation = true) },
        WinCase("restore fault") { tableId -> checkRestoreFault(tableId) },
        WinCase("reorder fault") { tableId -> checkReorderFault(tableId) },
        WinCase("showcase refused") { tableId -> checkShowcaseRefused(tableId) },
        WinCase("cue resolver throws") { tableId -> checkCueFault(tableId, DebugCueResolverFault.Mode.THROW) },
        WinCase("cue list throws") { tableId -> checkCueFault(tableId, DebugCueResolverFault.Mode.FAILING_LIST) },
        WinCase("round serial advance") { tableId -> checkRoundAdvance(tableId, AutotestRoundAdvance.ROUND_SERIAL) },
        WinCase("opening generation advance") { tableId -> checkRoundAdvance(tableId, AutotestRoundAdvance.OPENING_GENERATION) },
        // 離開並重新進入世界，之後的閘門、故障與紀錄都是新世界的；放在最後。
        WinCase("reopen mid-presentation", reloadsWorld = true) { tableId -> checkReopenMidPresentation(tableId) },
    )

    /**
     * 停在閘門上的和牌演出。
     *
     * @property name 報告中的案例名稱。
     * @property tableId 牌桌。
     * @property matchId 場次。
     * @property winnerId 和牌的本機玩家。
     * @property nextPlayerId 下一家。
     * @property nextIsAi 下一家是否為 AI。
     * @property wallAtHold 停住時牌山剩下的張數。
     * @property roundAtSubmit 送出自摸之前的局：場次、局序與開局世代。
     * @property roundAtHold 停住時的局：場次、局序與開局世代。
     * @property revealedAtSubmit 送出自摸之前伺服器收下這一場的局結算次數，也是這次和牌的局結算在這一場的揭曉順序。
     * @property loadGeneration 送出自摸時權威狀態的載入代數。
     * @property resultCursor 送出自摸之前客戶端局結算紀錄的位置。
     */
    private class HeldWin(
        val name: String,
        val tableId: Uuid,
        val matchId: Uuid,
        val winnerId: Uuid,
        val nextPlayerId: Uuid,
        val nextIsAi: Boolean,
        val wallAtHold: Int,
        val roundAtSubmit: Triple<Uuid, Int, Long>,
        val roundAtHold: Triple<Uuid, Int, Long>,
        val revealedAtSubmit: Int,
        val loadGeneration: Long,
        val resultCursor: Int,
    ) {
        /** 這次和牌的局結算身分。 */
        val resultKey: RoundResultKey get() = RoundResultKey(ResultMatchKey(loadGeneration, matchId), revealedAtSubmit)
    }

    /**
     * 演出結算後收集的結果。
     *
     * @property settled 這次和牌演出的結算通知。
     * @property snapshot 演出本體結束時的快照。本體沒有走到收尾時為 null。
     * @property entities 放行之後，伺服器每一刻的紀錄記到的這張桌子的演出實體，讀到結算通知之後至少再記錄一刻。
     * @property release 打開等待點之前在伺服器上的標記。
     */
    private class SettledWin(val settled: DebugSettledWork, val snapshot: DebugWinSettledSnapshot?, val entities: WinEntities, val release: DebugRecordingMark)

    /**
     * 放行之後伺服器每一刻的紀錄記到的這張桌子的演出實體的結束時間。
     *
     * @property celebrations 慶祝特效。
     * @property showcases 展示舞台。
     * @property panels 結算面板。
     * @property endsById 每個紀錄到的演出實體的結束時間，以實體 UUID 索引。
     */
    private class WinEntities(val celebrations: List<Long>, val showcases: List<Long>, val panels: List<Long>, val endsById: Map<Uuid, Long>) {
        /** 實際最晚結束。沒有任何實體時為 null。 */
        val latestEnd: Long? get() = (celebrations + showcases + panels).maxOrNull()
    }

    /**
     * 開一局、載入情境、宣告立直，等自摸出現後關上閘門並自摸，等和牌演出停在閘門上。
     *
     * @param name 案例名稱。
     * @param tableId 牌桌。
     * @param scenarioId 情境。
     * @param continuing 是否讓和牌後本局繼續。
     * @param continuingMode 本局繼續時的結算面板模式：`full` 列出贏家詳情，`brief` 只列分數變化。
     * @param showcase 是否以要求等待的展示理由覆寫這次和牌。
     * @param arm 送出自摸之前，讓演出的某一步故意失敗。
     * @return 停住的和牌。任一步失敗時為 null。
     */
    private suspend fun AutotestContext.holdTsumo(
        name: String,
        tableId: Uuid,
        scenarioId: String = SCENARIO_ID,
        continuing: Boolean = false,
        continuingMode: String = "full",
        showcase: Boolean = false,
        arm: () -> Unit = {},
    ): HeldWin? {
        if (!check("[$name] A game is ready", ensureGameRunning())) return null
        val feedback = runCommand("mahjongcraft debug scenario load $scenarioId")
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!check("[$name] The scenario loads", answered && feedback.succeeded, detail)) return null
        if (!check("[$name] The scenario presentation finishes", waitUntilTableIdle())) return null
        if (continuing && !check("[$name] The continuing win mode is set", runCheckedCommand("mahjongcraft debug continuing_win $continuingMode"))) return null
        val riichi = waitForAction(RiichiGameAction.Riichi.id)
        if (!check("[$name] Riichi is offered", riichi != null, offeredActions()) || riichi == null) return null
        if (!check("[$name] Riichi is accepted", submit(riichi))) return null
        val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
        if (!check("[$name] Tsumo is offered", tsumo != null, offeredActions()) || tsumo == null) return null
        if (!check("[$name] The table is idle before the tsumo", waitUntilTableIdle())) return null

        val debug = AutotestWorldServices.debug()
        if (showcase && !check("[$name] The showcase override is armed", debug.winShowcaseOverride.arm(tableId, SHOWCASE_CUE))) return null
        arm()
        casePresentationKey = onServer { _ -> AutotestWorldServices.services().activeTablePresentations.current(tableId) }
        debug.presentationGate.close(tableId)
        val submitted = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
        val matchId = submitted.matchId
        val revealedAtSubmit = revealedRounds(tableId, matchId)
        val loadGeneration = AutotestWorldServices.services().authoritativeStore.published.value.loadGeneration
        val resultCursor = AutotestClientResultLog.cursor()
        if (!check("[$name] Tsumo is accepted", submit(tsumo))) return null
        val held = waitUntil { debug.presentationGate.held(tableId).any { it.operation == WIN_OPERATION } }
        if (!check("[$name] The win presentation waits at the gate", held, debug.presentationGate.held(tableId).toString())) return null
        val pending = AutotestWorldServices.services().presentationBusyTracker.pendingOperations(tableId)
        check("[$name] The win presentation holds one lease while held", pending.count { it == WIN_OPERATION } == 1, pending.toString())

        val game = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
        val winnerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val winnerIndex = game.tableState.players.indexOfFirst { it.id == winnerId }
        val next = game.tableState.players[(winnerIndex + 1) % game.tableState.players.size]
        return HeldWin(
            name = name,
            tableId = tableId,
            matchId = game.matchId,
            winnerId = winnerId,
            nextPlayerId = next.id,
            nextIsAi = next.id in game.aiPlayerStrategyKeys,
            wallAtHold = game.tableState.tileWall.remainingCount,
            roundAtSubmit = submitted.round(),
            roundAtHold = game.round(),
            revealedAtSubmit = revealedAtSubmit,
            loadGeneration = loadGeneration,
            resultCursor = resultCursor,
        )
    }

    /**
     * 等客戶端在聊天欄顯示這次和牌的局結算：送出自摸之後記下的事件中，有以 [HeldWin.resultKey] 顯示的一則。只認這一局的身分，
     * 其他局晚到的結算不算數。
     *
     * @param held 停住過的和牌。
     */
    private suspend fun AutotestContext.checkRoundResultShown(held: HeldWin) {
        val key = held.resultKey
        val shown = waitUntil {
            AutotestClientResultLog.eventsSince(held.resultCursor).any { it is AutotestClientResultEvent.Line && it.key == key }
        }
        check("[${held.name}] The client shows this win's round result in chat", shown, "key $key")
    }

    /**
     * 這個事件是否屬於這次和牌或之後的局結算：同一場、揭曉順序不早於這次和牌的身分、正文或聊天訊息。沒有配對到身分的正文只要是這張牌桌的就算。
     *
     * @receiver 客戶端記下的事件。
     * @param held 停住過的和牌。
     * @return 屬於時為 true。
     */
    private fun AutotestClientResultEvent.isRoundResultOf(held: HeldWin): Boolean {
        fun RoundResultKey.ofThisWin() = match.matchId == held.matchId && sequence >= held.revealedAtSubmit
        return when (this) {
            is AutotestClientResultEvent.Identity -> key.ofThisWin()
            is AutotestClientResultEvent.Body -> key?.ofThisWin() ?: (gameId == held.tableId.toString())
            is AutotestClientResultEvent.Line -> key.ofThisWin()
            is AutotestClientResultEvent.Marker -> false
        }
    }

    /**
     * 放開閘門，等這次和牌演出的結算通知，並檢查忙碌標記。
     *
     * @param held 停住的和牌。
     * @param runsBody 演出本體是否走到收尾。為 true 時要求本體結束的快照，為 false 時要求沒有快照。
     * @return 結算結果。時限內沒有通知時為 null。
     */
    private suspend fun AutotestContext.release(held: HeldWin, runsBody: Boolean = true): SettledWin? {
        val debug = AutotestWorldServices.debug()
        val release = openGateMarked(held.tableId)
        if (!check("[${held.name}] The server marks the release", release != null) || release == null) return null
        var observed: Pair<DebugSettledWork, DebugWinSettledSnapshot?>? = null
        waitUntil {
            val observations = debug.winPresentationProbe.observations(held.tableId)
            val settled = observations.settled.lastOrNull { it.operation == WIN_OPERATION && it.matchId == held.matchId } ?: return@waitUntil false
            observed = settled to observations.wins.lastOrNull()
            true
        }
        val notification = observed
        if (!check("[${held.name}] The win presentation settles", notification != null) || notification == null) return null
        val recording = tableRecordingAfterNow(held.tableId)
        if (!check("[${held.name}] The server samples the table after the settlement", recording != null) || recording == null) return null
        checkPresentationSpawnsAfterRelease(held.name, recording, release)
        val settled = SettledWin(notification.first, notification.second, winEntities(recording), release)
        check(
            name = "[${held.name}] The win presentation lease is released before the settlement notification",
            passed = WIN_OPERATION !in settled.settled.pendingOperations,
            detail = settled.settled.pendingOperations.toString(),
        )
        val snapshot = settled.snapshot
        if (!runsBody) {
            check("[${held.name}] The presentation body does not reach its cleanup", snapshot == null)
            return settled
        }
        if (!check("[${held.name}] The presentation reports its cleanup", snapshot != null) || snapshot == null) return null
        check(
            name = "[${held.name}] The win presentation still holds one lease when its body ends",
            passed = snapshot.pendingOperations.count { it == WIN_OPERATION } == 1,
            detail = snapshot.pendingOperations.toString(),
        )
        return settled
    }

    /**
     * 案例 1，本局結束：停住時沒有呼叫調整器，放行後呼叫一次；整桌期限等於實際最晚結束，結算面板出現。
     * 也是局序前進案例的正向對照：伺服器收下這局的結算，客戶端收到。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkRoundEnds(tableId: Uuid) {
        val held = holdTsumo("round ends", tableId) ?: return
        val probe = AutotestWorldServices.debug().winPresentationProbe
        check("[round ends] The adjusters are not called before the presentation runs", probe.observations(tableId).adjusterCalls == 0)
        val settled = release(held) ?: return
        val revealed = revealedRounds(tableId, held.matchId)
        check("[round ends] The server accepts the round result", revealed == held.revealedAtSubmit + 1, "before=${held.revealedAtSubmit} after=$revealed")
        checkRoundResultShown(held)
        check("[round ends] The adjusters are called once", probe.observations(tableId).adjusterCalls == 1)
        check("[round ends] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[round ends] The settlement panel spawns", settled.entities.panels.isNotEmpty())
        val snapshot = settled.snapshot
        if (!check("[round ends] The presentation reports its cleanup", snapshot != null) || snapshot == null) return
        check(
            name = "[round ends] The table timeline ends at the latest presentation end",
            passed = snapshot.presentationBusyUntilGameTime == settled.entities.latestEnd,
            detail = "timeline=${snapshot.presentationBusyUntilGameTime} latest=${settled.entities.latestEnd}",
        )
    }

    /**
     * 讀檔接手演出：和牌演出開始播之後存檔離開再進入。
     *
     * - 存檔前等到桌子會寫入桌面紀錄，而且演出還沒播完。
     * - 重新進入、桌子可用時，桌上的演出實體都是存檔前的；伺服器紀錄到的和牌演出實體在那一刻還沒到結束時間的，全部都在。
     * - 之後這些實體在結束之前都重新確認；控制方塊的整桌期限不變，不是清掉重擺時收回的期限。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkReopenMidPresentation(tableId: Uuid) {
        val name = "reopen mid-presentation"
        val held = holdTsumo(name, tableId) ?: return
        val settled = release(held) ?: return
        val latestEnd = settled.entities.latestEnd
        if (!check("[$name] The presentation spawns entities", latestEnd != null) || latestEnd == null) return
        val ends = settled.entities.endsById
        stopWatchingTableTicks(tableId)
        waitUntil {
            onServer { server ->
                server.overworld().gameTime >= latestEnd ||
                    AutotestWorldServices.services(server).tableAdoptionCapture.capture(server).any { it.entry.tableId == tableId && it.presented != null }
            }
        }
        val before = onServer { server -> ReopenSnapshot(server.overworld().gameTime, presentationEntities(server, tableId).map { it.uuid }.toSet(), busyUntil(server, tableId)) }
        val recordedWhilePlaying = before.gameTime < latestEnd && before.presentations.isNotEmpty()
        if (!check("[$name] The table is recorded while the presentation still plays", recordedWhilePlaying, "now=${before.gameTime} end=$latestEnd entities=${before.presentations.size}")) return
        AutotestWorld.saveAndQuit(client)
        if (!waitToLeaveWorld("[$name] Saved and left the world")) return
        if (!waitToEnterWorld("[$name] Entered the world again", AutotestWorld.reenter(client))) return
        // 桌子可用的那一刻記下桌上演出，之後演出照常播完、下一局可能開始。
        var after: ReopenSnapshot? = null
        waitUntil {
            onServer { server ->
                val ready = AutotestWorldServices.services(server).tableSourceRegistry.get(tableId) is TableSource.Ready
                if (ready) after = ReopenSnapshot(server.overworld().gameTime, presentationEntities(server, tableId).map { it.uuid }.toSet(), busyUntil(server, tableId))
                ready
            }
        }
        val readySnapshot = after
        if (!check("[$name] The table is available again", readySnapshot != null) || readySnapshot == null) return
        val live = ends.filterValues { it > readySnapshot.gameTime }.keys.mapTo(HashSet()) { it.toJavaUuid() }
        val kept = readySnapshot.presentations
        check(
            name = "[$name] The saved presentation entities are taken over, with none spawned again or lost",
            passed = live.isNotEmpty() && kept.containsAll(live) && before.presentations.containsAll(kept),
            detail = "before=${before.presentations.size} live=${live.size} after=${kept.size} lost=${live.count { it !in kept }}",
        )
        // 每個還沒結束的實體都要在而且已確認；有一個在結束前消失就一直不成立。
        val confirmed = waitUntil {
            onServer { server ->
                val now = server.overworld().gameTime
                val present = presentationEntities(server, tableId).associateBy { it.uuid }
                ends.filter { (id, end) -> end > now + 1 && id.toJavaUuid() in live }.keys.all { present[it.toJavaUuid()]?.displayConfirmed == true }
            }
        }
        check("[$name] The taken-over presentation entities are confirmed again until they end", confirmed)
        check("[$name] The table keeps its presentation timeline", readySnapshot.busyUntil == before.busyUntil, "before=${before.busyUntil} after=${readySnapshot.busyUntil}")
    }

    /**
     * 存檔前或重新進入後的桌上演出。
     *
     * @property gameTime 當時的世界時間。
     * @property presentations 桌上演出實體的 UUID。
     * @property busyUntil 控制方塊的整桌期限。找不到控制方塊時為 null。
     */
    private class ReopenSnapshot(val gameTime: Long, val presentations: Set<UUID>, val busyUntil: Long?)

    /**
     * 桌子搜尋範圍內屬於 [tableId] 的演出實體。
     *
     * @param server 整合伺服器。
     * @param tableId 牌桌。
     * @return 演出實體。
     */
    private fun presentationEntities(server: MinecraftServer, tableId: Uuid): List<TablePresentationEntity> = server.overworld().getEntitiesOfClass(
        TablePresentationEntity::class.java,
        AABB(AutotestTable.POSITION).inflate(TablePresentationCleaner.SEARCH_RADIUS),
    ) { !it.isRemoved && it.managedTableId == tableId }

    /**
     * 控制方塊存下的整桌期限。
     *
     * @param server 整合伺服器。
     * @param tableId 牌桌。
     * @return 期限。找不到控制方塊時為 null。
     */
    private fun busyUntil(server: MinecraftServer, tableId: Uuid): Long? = (server.overworld().getBlockEntity(AutotestTable.POSITION) as? MahjongTableController)?.mahjongTableState?.takeIf { it.tableId == tableId }?.presentationBusyUntilGameTime

    /**
     * 案例 2，略過：停住期間讓桌子的表演識別碼失效，放行後不呼叫調整器，也不生成慶祝與結算面板。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkSkipped(tableId: Uuid) {
        val held = holdTsumo("skipped", tableId) ?: return
        onServer { _ -> AutotestWorldServices.services().activeTablePresentations.invalidate(tableId, held.matchId) }
        val settled = release(held, runsBody = false) ?: return
        check("[skipped] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[skipped] The adjusters are not called", AutotestWorldServices.debug().winPresentationProbe.observations(tableId).adjusterCalls == 0)
        check("[skipped] No celebration spawns", settled.entities.celebrations.isEmpty())
        check("[skipped] No settlement panel spawns", settled.entities.panels.isEmpty())
    }

    /**
     * 案例 3 與 4，續打：停住時下一家是可摸牌的 AI 而沒有摸牌；放行後依有沒有要求等待的展示檢查兩條時間軸與贏家立牌的租約。
     *
     * - 沒有展示：整桌期限不在未來，下一家在續打期限之前摸牌。
     * - 有展示：整桌期限等於展示舞台的結束時間。
     *
     * @param tableId 牌桌。
     * @param showcase 是否有要求等待的展示。
     */
    private suspend fun AutotestContext.checkContinuing(tableId: Uuid, showcase: Boolean) {
        val name = if (showcase) "continuing showcase" else "continuing"
        val held = holdTsumo(name, tableId, continuing = true, showcase = showcase) ?: return
        if (!checkNoDrawWhileHeld(held)) return
        val settled = release(held) ?: return
        check("[$name] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[$name] The settlement panel spawns", settled.entities.panels.isNotEmpty())
        val snapshot = settled.snapshot
        if (!check("[$name] The presentation reports its cleanup", snapshot != null) || snapshot == null) return
        if (showcase) {
            check("[$name] The showcase stage spawns", settled.entities.showcases.size == 1, settled.entities.showcases.toString())
            check(
                name = "[$name] The table timeline ends with the showcase stage",
                passed = snapshot.presentationBusyUntilGameTime == settled.entities.showcases.singleOrNull(),
                detail = "timeline=${snapshot.presentationBusyUntilGameTime} showcases=${settled.entities.showcases}",
            )
        } else {
            check("[$name] No showcase stage spawns", settled.entities.showcases.isEmpty(), settled.entities.showcases.toString())
            check(
                name = "[$name] The table timeline is not in the future",
                passed = (snapshot.presentationBusyUntilGameTime ?: Long.MAX_VALUE) <= (snapshot.gameTime ?: Long.MIN_VALUE),
                detail = "timeline=${snapshot.presentationBusyUntilGameTime} now=${snapshot.gameTime}",
            )
        }
        val continuingEnd = checkContinuingTimeline(name, snapshot, settled.entities) ?: return
        val winnerTiles = held.winnerTileIds()
        check(
            name = "[$name] The winner's standing tiles hold the non-blocking lease until the continuing end",
            passed = winnerTiles.isNotEmpty() && winnerTiles.all { snapshot.tiles[it]?.nonBlockingUntilGameTime == continuingEnd },
            detail = winnerTiles.associateWith { snapshot.tiles[it]?.nonBlockingUntilGameTime }.toString(),
        )
        if (!showcase) {
            val drawnAt = waitForNextDraw(held, settled.release)
            check(
                name = "[$name] The next player draws before the continuing presentation ends",
                passed = drawnAt != null && drawnAt < continuingEnd,
                detail = "drawnAt=$drawnAt continuingEnd=$continuingEnd",
            )
        } else {
            checkShowcaseStartsInHandOrder(name, tableId)
            checkOverlaysHiddenDuringShowcase(name, tableId)
        }
    }

    /**
     * 續打、只列分數變化：小面板照樣出現，但續打期限不等它，下一家在面板還在顯示時就摸牌。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkContinuingScoreChangesOnly(tableId: Uuid) {
        val name = "continuing score changes only"
        val held = holdTsumo(name, tableId, continuing = true, continuingMode = "brief") ?: return
        if (!checkNoDrawWhileHeld(held)) return
        val settled = release(held) ?: return
        check("[$name] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        val panelEnd = settled.entities.panels.singleOrNull()
        if (!check("[$name] One score panel spawns", panelEnd != null, settled.entities.panels.toString()) || panelEnd == null) return
        val snapshot = settled.snapshot
        if (!check("[$name] The presentation reports its cleanup", snapshot != null) || snapshot == null) return
        val celebrationEnd = (settled.entities.celebrations + settled.entities.showcases).maxOrNull()
        val expected = celebrationEnd?.plus(MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS)
        val continuingEnd = snapshot.continuingBusyUntilGameTime
        check(
            name = "[$name] The continuing timeline ends after the celebration and the laydown, not after the score panel",
            passed = expected != null && continuingEnd == expected && expected < panelEnd,
            detail = "continuing=$continuingEnd expected=$expected panel=$panelEnd",
        )
        val drawnAt = waitForNextDraw(held, settled.release)
        check(
            name = "[$name] The next player draws while the score panel still shows",
            passed = drawnAt != null && drawnAt < panelEnd,
            detail = "drawnAt=$drawnAt panelEnd=$panelEnd",
        )
    }

    /**
     * 案例 3b，孤兒續打等待：續打、沒有展示。一般後續流程移除續打等待之後、演出仍停住時，補上一個沒有工作接手的續打等待，
     * 再呼叫恢復流程：那個等待被移除；演出的忙碌標記仍在時下一家不摸牌，放行後下一家摸牌。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkOrphanContinuationWait(tableId: Uuid) {
        val name = "orphan continuation wait"
        val held = holdTsumo(name, tableId, continuing = true) ?: return
        if (!checkNoDrawWhileHeld(held)) return
        val services = AutotestWorldServices.services()
        val wait = services.authoritativeStore.writeVenue(tableId) { proof ->
            services.authoritativeStore.update(held = proof) { state ->
                val game = state.games[tableId]
                if (game == null || game.matchId != held.matchId || game.pendingTransition != null) return@update AuthoritativeStateUpdate(state, null)
                val added = PendingGameTransition.AwaitContinuationPresentation(game.nextDecisionRevision())
                AuthoritativeStateUpdate(state.copy(games = state.games + (tableId to game.copy(pendingTransition = added))), added)
            }
        }
        if (!check("[$name] An unclaimed continuation wait is written", wait != null) || wait == null) return
        val written = services.gameRepository.getGame(tableId)?.pendingTransition
        if (!check("[$name] The game holds the written wait", written == wait, written.toString())) return
        val debug = AutotestWorldServices.debug()
        val loadGeneration = services.authoritativeStore.published.value.loadGeneration
        val resumed = debug.gameplayAdmission.runAdmitted {
            // 等到准許之後，在呼叫恢復流程的同一個執行緒確認仍是這次載入、這一場與寫入的等待，不恢復換掉的對局。
            withContext(services.dispatchers.main) {
                val published = services.authoritativeStore.published.value
                val current = published.snapshot.games[tableId]
                if (published.loadGeneration != loadGeneration || current?.matchId != held.matchId || current.pendingTransition != wait) {
                    return@withContext "The fixture changed before the resume: $current"
                }
                debug.gameFlowCoordinator.resumePendingGameTransition(tableId)
            }
        }
        if (resumed is String) {
            check("[$name] The resume flow handles the wait", passed = false, detail = resumed)
            return
        }
        check("[$name] The resume flow handles the wait", resumed == true)
        val after = services.gameRepository.getGame(tableId)
        check(
            name = "[$name] The resume flow removes the written wait",
            passed = after != null && after.matchId == held.matchId && after.pendingTransition == null,
            detail = after?.pendingTransition.toString(),
        )
        if (!checkNoDrawWhileHeld(held)) return
        val settled = release(held) ?: return
        check("[$name] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[$name] The next player draws after the release", waitForNextDraw(held, settled.release) != null)
    }

    /**
     * 局序前進：本局結束的和牌停住時，對局換到下一局（局序或開局世代加一）。放行後舊局的演出不執行：沒有新的慶祝與結算面板、
     * 贏家的牌不動、伺服器沒有收下這局的結算、同步界線之後客戶端也沒收到、調整器沒有被呼叫。正向對照是案例 1。
     *
     * @param tableId 牌桌。
     * @param advance 前進的方式。
     */
    private suspend fun AutotestContext.checkRoundAdvance(tableId: Uuid, advance: AutotestRoundAdvance) {
        val name = if (advance == AutotestRoundAdvance.ROUND_SERIAL) "round serial advance" else "opening generation advance"
        val held = holdTsumo(name, tableId) ?: return
        val (matchId, roundSerial, openingGeneration) = held.roundAtSubmit
        val expected = heldRoundGame(tableId, matchId, roundSerial, openingGeneration)
        if (!check("[$name] The held round is the table's current game", expected != null) || expected == null) return
        val pending = AutotestWorldServices.services().presentationBusyTracker.pendingOperations(tableId)
        check("[$name] Only the win presentation and the table steps queued behind it hold leases before the advance", pending.sorted() == ADVANCE_WIN_LEASES, pending.toString())
        val winnerTileIds = expected.tableState.players.first { it.id == held.winnerId }.hand.let { hand -> hand.tiles.map { it.id } + listOfNotNull(hand.lastDrawn?.id) }
        val baselineMark = markTableRecording(tableId)
        val baseline = AutotestWorldServices.debug().tableTickRecorder.recording(tableId)
        if (!check("[$name] The server marks the table before the advance", baselineMark != null && baseline != null) || baselineMark == null || baseline == null) return
        val baselineStates = winnerTileIds.associateWith { id -> baseline.tiles[DebugTileKey(held.matchId, id)]?.lastOrNull { it.sequence <= baselineMark.sequence }?.state }
        if (!check("[$name] The winner's tiles are on the table", baselineStates.values.none { it == null }, baselineStates.toString())) return
        check("[$name] The server has accepted no round result while held", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        if (!advanceRoundIdentity(name, tableId, expected, advance)) return
        val settled = release(held, runsBody = false) ?: return
        check("[$name] The stale presentation settles without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[$name] No celebration spawns", settled.entities.celebrations.isEmpty())
        check("[$name] No showcase stage spawns", settled.entities.showcases.isEmpty())
        check("[$name] No settlement panel spawns", settled.entities.panels.isEmpty())
        val after = tableRecordingAfterNow(tableId)
        val changed = after?.let { recording ->
            winnerTileIds.associateWith { id -> recording.tiles[DebugTileKey(held.matchId, id)].orEmpty().filter { it.sequence > baselineMark.sequence && it.state != baselineStates[id] } }.filterValues { it.isNotEmpty() }
        }
        check("[$name] The winner's tiles keep their place and queue", changed?.isEmpty() == true, "before=$baselineStates changes=$changed")
        check("[$name] The server accepts no round result", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        check("[$name] The adjusters are not called", AutotestWorldServices.debug().winPresentationProbe.observations(tableId).adjusterCalls == 0)
        if (!check("[$name] The client reaches the sync boundary", awaitSyncBoundary())) return
        val received = AutotestClientResultLog.eventsSince(held.resultCursor).filter { it.isRoundResultOf(held) }
        check("[$name] The client receives no round result for this win", received.isEmpty(), received.toString())
    }

    /**
     * 案例 5，調整器丟錯：記錄與展示覆寫都執行了、故障確實觸發，照原始請求演出，沒有展示舞台。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkAdjusterFault(tableId: Uuid) {
        val probe = AutotestWorldServices.debug().winPresentationProbe
        val override = AutotestWorldServices.debug().winShowcaseOverride
        val held = holdTsumo("adjuster fault", tableId, showcase = true) { probe.armAdjusterFault(tableId) } ?: return
        val settled = release(held) ?: return
        val observations = probe.observations(tableId)
        check("[adjuster fault] The recording adjuster runs", observations.adjusterCalls == 1)
        check("[adjuster fault] The showcase override is consumed", tableId !in override.armedTableIds())
        check("[adjuster fault] The fault fires", observations.adjusterFaultFired)
        check("[adjuster fault] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[adjuster fault] The ordinary celebration spawns", settled.entities.celebrations.isNotEmpty())
        check("[adjuster fault] The settlement panel spawns", settled.entities.panels.isNotEmpty())
        check("[adjuster fault] No showcase stage spawns", settled.entities.showcases.isEmpty())
    }

    /**
     * 案例 6 與 7，展示隱形第一張牌之後丟錯：收尾照常排好時間軸、那張牌的租約與恢復可見，結算面板不生成。
     *
     * - 一般例外：發布端記錄並吞下，結算通知沒有失敗。
     * - 取消例外：從本體丟出，結算通知的失敗就是丟出的那個例外。
     *
     * @param tableId 牌桌。
     * @param cancellation 是否丟取消例外。
     */
    private suspend fun AutotestContext.checkHideFault(tableId: Uuid, cancellation: Boolean) {
        val name = if (cancellation) "hide cancellation" else "hide fault"
        val probe = AutotestWorldServices.debug().winPresentationProbe
        val held = holdTsumo(name, tableId, continuing = true, showcase = true) { probe.armHideFault(tableId, cancellation) } ?: return
        val settled = release(held) ?: return
        val observations = probe.observations(tableId)
        val tileId = observations.hideFaultTileId
        if (!check("[$name] The fault fires", tileId != null) || tileId == null) return
        if (cancellation) {
            val thrown = observations.hideFaultThrown
            check("[$name] The settlement reports the thrown cancellation", thrown != null && settled.settled.failure === thrown, settled.settled.failure.toString())
        } else {
            check("[$name] The settlement reports no failure", settled.settled.failure == null, settled.settled.failure.toString())
        }
        check("[$name] No settlement panel spawns", settled.entities.panels.isEmpty())
        val snapshot = settled.snapshot
        if (!check("[$name] The presentation reports its cleanup", snapshot != null) || snapshot == null) return
        check("[$name] The presentation reports an abnormal end", !snapshot.settlement.completedNormally)
        check(
            name = "[$name] The table timeline ends with the showcase stage",
            passed = settled.entities.showcases.size == 1 && snapshot.presentationBusyUntilGameTime == settled.entities.showcases.single(),
            detail = "timeline=${snapshot.presentationBusyUntilGameTime} showcases=${settled.entities.showcases}",
        )
        val continuingEnd = checkContinuingTimeline(name, snapshot, settled.entities) ?: return
        val tile = snapshot.tiles[tileId]
        check("[$name] The hidden tile holds the lease until the continuing end", tile?.nonBlockingUntilGameTime == continuingEnd, tile?.nonBlockingUntilGameTime.toString())
        val steps = tile?.queuedSteps.orEmpty()
        val latestEnd = checkNotNull(settled.entities.latestEnd)
        val hide = steps.indexOfFirst { it == AnimationStep.SetInvisible(true) }
        val restore = steps.indexOfLast { it == AnimationStep.SetInvisible(false) }
        check(
            name = "[$name] The hidden tile queues its hide and then its restore at the latest presentation end",
            passed = hide >= 0 && restore > hide && steps.getOrNull(restore - 1) == AnimationStep.WaitUntil(latestEnd),
            detail = steps.toString(),
        )
        val recording = tableRecordingUntil(tableId, latestEnd)
        if (!check("[$name] The server samples the table until the latest presentation end", recording != null) || recording == null) return
        val visibility = visibilitySince(recording.tiles[DebugTileKey(held.matchId, tileId)].orEmpty(), settled.release)
        val detail = "visibility=$visibility latest=$latestEnd"
        check(
            name = "[$name] The tile is visible on the table when the gate opens",
            passed = visibility.firstOrNull()?.second == false,
            detail = detail,
        )
        val hiddenAt = visibility.getOrNull(1)?.takeIf { it.second == true }?.first
        val restoredAt = visibility.getOrNull(2)?.takeIf { it.second == false }?.first
        check("[$name] The tile turns invisible before the latest presentation end", hiddenAt != null && hiddenAt < latestEnd, detail)
        check("[$name] The tile turns visible again at the latest presentation end", restoredAt == latestEnd, detail)
        checkOverlaysHiddenDuringShowcase(name, tableId)
    }

    /**
     * 案例 8，恢復可見之前丟錯：目標牌已可見，測試排入的哨兵與無關移動仍在，展示的隱形步驟已移除；另一張隱形牌照常恢復可見。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkRestoreFault(tableId: Uuid) {
        val name = "restore fault"
        val probe = AutotestWorldServices.debug().winPresentationProbe
        val held = holdTsumo(name, tableId, continuing = true, showcase = true) { probe.armRestoreFault(tableId) } ?: return
        val settled = release(held) ?: return
        check("[$name] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[$name] The settlement panel spawns", settled.entities.panels.isNotEmpty())
        val fault = probe.observations(tableId).restoreFault
        val targetId = fault?.targetTileId
        if (!check("[$name] The fault fires on its target tile", fault != null && fault.fired && targetId != null) || fault == null || targetId == null) return
        check("[$name] The sentinel was queued ahead of the showcase hide", fault.sentinelQueuedBefore && fault.showcaseHideQueuedBefore && fault.sentinelBeforeShowcaseHide)
        val snapshot = settled.snapshot
        if (!check("[$name] The presentation reports its cleanup", snapshot != null) || snapshot == null) return
        val target = snapshot.tiles[targetId]
        check("[$name] The target tile is visible", target?.invisible == false)
        val steps = target?.queuedSteps.orEmpty()
        check("[$name] The sentinel and the unrelated move stay queued", steps.any { it === fault.sentinel } && steps.any { it === fault.unrelatedMove }, steps.toString())
        check("[$name] The showcase hide step is removed", fault.showcaseHideStep != null && steps.none { it === fault.showcaseHideStep }, steps.toString())
        val others = snapshot.settlement.hiddenTiles.keys - targetId
        check(
            name = "[$name] The other hidden tiles queue their restore",
            passed = others.isNotEmpty() && others.all { id -> snapshot.tiles[id]?.queuedSteps.orEmpty().any { it == AnimationStep.SetInvisible(false) } },
            detail = others.toString(),
        )
        check(
            name = "[$name] The table timeline ends with the showcase stage",
            passed = settled.entities.showcases.size == 1 && snapshot.presentationBusyUntilGameTime == settled.entities.showcases.single(),
            detail = "timeline=${snapshot.presentationBusyUntilGameTime} showcases=${settled.entities.showcases}",
        )
        val continuingEnd = checkContinuingTimeline(name, snapshot, settled.entities) ?: return
        check("[$name] The target tile holds the lease until the continuing end", target?.nonBlockingUntilGameTime == continuingEnd, target?.nonBlockingUntilGameTime.toString())
        checkOverlaysHiddenDuringShowcase(name, tableId)
    }

    /**
     * 案例 9，理牌排好之後丟錯：本局結束、沒有展示；整桌期限等於理牌開始加上自摸倒牌時間，沒有結算面板，贏家的牌仍有理牌步驟。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkReorderFault(tableId: Uuid) {
        val name = "reorder fault"
        val probe = AutotestWorldServices.debug().winPresentationProbe
        val held = holdTsumo(name, tableId) { probe.armReorderFault(tableId) } ?: return
        val settled = release(held) ?: return
        val observations = probe.observations(tableId)
        check("[$name] The fault fires", observations.reorderFaultFired)
        check("[$name] No settlement panel spawns", settled.entities.panels.isEmpty())
        check("[$name] No showcase stage spawns", settled.entities.showcases.isEmpty())
        val snapshot = settled.snapshot
        if (!check("[$name] The presentation reports its cleanup", snapshot != null) || snapshot == null) return
        val expected = snapshot.settlement.startGameTime + HandRevealSteps.winTimings(isTsumo = true).end
        check(
            name = "[$name] The table timeline ends with the tsumo laydown",
            passed = snapshot.presentationBusyUntilGameTime == expected,
            detail = "timeline=${snapshot.presentationBusyUntilGameTime} expected=$expected",
        )
        val reordered = observations.reorderedTileIds
        val reorderStart = AnimationStep.WaitUntil(snapshot.settlement.startGameTime + HandRevealSteps.winTimings(isTsumo = true).reorder)
        check(
            name = "[$name] The winner's tiles keep their reorder placement",
            passed = reordered.isNotEmpty() &&
                reordered.all { id ->
                    val steps = snapshot.tiles[id]?.queuedSteps.orEmpty()
                    val wait = steps.indexOf(reorderStart)
                    wait >= 0 && steps.getOrNull(wait + 1) is AnimationStep.Teleport
                },
            detail = reordered.associateWith { snapshot.tiles[it]?.queuedSteps }.toString(),
        )
    }

    /**
     * 案例 10，展示舞台生成被拒：續打；拒絕確實觸發，沒有舞台與隱形牌，整桌期限不在未來，照常蓋牌。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkShowcaseRefused(tableId: Uuid) {
        val name = "showcase refused"
        val refusals = AtomicInteger()
        val spawnFault = AutotestWorldServices.debug().spawnFault
        val held = holdTsumo(name, tableId, continuing = true, showcase = true) {
            spawnFault.fail(tableId, SHOWCASE_SPAWN_SOURCE) { refusals.incrementAndGet() }
        } ?: return
        val settled = release(held) ?: return
        check("[$name] The showcase spawn is refused", refusals.get() > 0, "${refusals.get()} refusals")
        check("[$name] No showcase stage spawns", settled.entities.showcases.isEmpty())
        val snapshot = settled.snapshot
        if (!check("[$name] The presentation reports its cleanup", snapshot != null) || snapshot == null) return
        check("[$name] No tile is hidden", snapshot.settlement.hiddenTiles.isEmpty(), snapshot.settlement.hiddenTiles.keys.toString())
        check(
            name = "[$name] The table timeline is not in the future",
            passed = (snapshot.presentationBusyUntilGameTime ?: Long.MAX_VALUE) <= (snapshot.gameTime ?: Long.MIN_VALUE),
            detail = "timeline=${snapshot.presentationBusyUntilGameTime} now=${snapshot.gameTime}",
        )
        checkContinuingTimeline(name, snapshot, settled.entities)
        val winnerTiles = held.winnerTileIds()
        check(
            name = "[$name] The winner's standing tiles are visible",
            passed = winnerTiles.isNotEmpty() && winnerTiles.all { snapshot.tiles[it]?.invisible == false },
            detail = winnerTiles.associateWith { snapshot.tiles[it]?.invisible }.toString(),
        )
        val cleanupStart = AnimationStep.WaitUntil(checkNotNull(settled.entities.latestEnd))
        check(
            name = "[$name] The winner's standing tiles queue no hide and turn face down right at the latest presentation end over the laydown time",
            passed = winnerTiles.isNotEmpty() &&
                winnerTiles.all { id ->
                    val steps = snapshot.tiles[id]?.queuedSteps.orEmpty()
                    val wait = steps.lastIndexOf(cleanupStart)
                    val motion = steps.getOrNull(wait + 2)
                    steps.none { it == AnimationStep.SetInvisible(true) } &&
                        wait >= 0 &&
                        steps.getOrNull(wait + 1) == AnimationStep.Custom(MahjongTilePose.FACE_DOWN) &&
                        motion is AnimationStep.PlayMotion &&
                        motion.durationTicks == MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS &&
                        motion.endPoseRotationDegrees == TilePose.FACE_DOWN.rotationDegrees
                },
            detail = winnerTiles.associateWith { snapshot.tiles[it]?.queuedSteps }.toString(),
        )
    }

    /**
     * 案例 11，提示解析失敗：開發用規則的自摸一發，故障確實觸發一次；伺服器收下這局的結算，客戶端收到，慶祝與結算面板出現。
     *
     * @param tableId 牌桌。
     * @param mode 故障方式。
     */
    private suspend fun AutotestContext.checkCueFault(tableId: Uuid, mode: DebugCueResolverFault.Mode) {
        val name = if (mode == DebugCueResolverFault.Mode.THROW) "cue resolver throws" else "cue list throws"
        val held = holdTsumo(name, tableId, scenarioId = NOTEN_SCENARIO_ID) { DebugCueResolverFault.arm(mode) } ?: return
        val settled = release(held) ?: return
        val failures = DebugCueResolverFault.resolverFailures() to DebugCueResolverFault.listFailures()
        check("[$name] The fault fires once", failures == if (mode == DebugCueResolverFault.Mode.THROW) 1 to 0 else 0 to 1, failures.toString())
        val revealed = revealedRounds(tableId, held.matchId)
        check("[$name] The server accepts the round result", revealed == held.revealedAtSubmit + 1, "before=${held.revealedAtSubmit} after=$revealed")
        checkRoundResultShown(held)
        check("[$name] The ordinary celebration spawns", settled.entities.celebrations.isNotEmpty())
        check("[$name] The settlement panel spawns", settled.entities.panels.isNotEmpty())
    }

    /**
     * 停住期間下一家是可摸牌的 AI，且伺服器上的桌況在 [HELD_OBSERVATION_TICKS] 刻內沒有改變。
     * 觀察從開始檢查時的標記算起；那時還沒輪到下一家時，從輪到下一家的那一刻算起。
     *
     * @param held 停住的和牌。
     * @return 檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkNoDrawWhileHeld(held: HeldWin): Boolean {
        if (!check("[${held.name}] The next player is an AI with tiles left to draw", held.nextIsAi && held.wallAtHold > 0)) return false
        val recorder = AutotestWorldServices.debug().tableTickRecorder
        val mark = markTableRecording(held.tableId)
        if (!check("[${held.name}] The server marks the start of the hold", mark != null) || mark == null) return false
        var startIndex = -1
        var games: List<DebugTableGameSample> = emptyList()
        val awaiting = waitUntil {
            games = recorder.recording(held.tableId)?.games.orEmpty()
            val from = games.indexOfLast { it.sequence <= mark.sequence }.coerceAtLeast(0)
            startIndex = (from until games.size).firstOrNull { index ->
                val game = games[index].game
                game != null &&
                    game.matchId == held.matchId &&
                    game.pendingTransition == null &&
                    game.tableState.turnPhase == TurnPhase.AwaitingDraw &&
                    game.tableState.currentPlayer.id == held.nextPlayerId
            } ?: -1
            startIndex >= 0
        }
        val start = games.getOrNull(startIndex)?.takeIf { awaiting }
        val startGame = start?.game
        if (!check("[${held.name}] The turn passes to the next player, waiting for a draw", startGame != null, games.lastOrNull()?.game?.tableState?.turnPhase.toString()) || start == null || startGame == null) return false
        val startWall = startGame.tableState.tileWall.remainingCount
        if (!check("[${held.name}] Nobody draws before the turn reaches the next player", startWall == held.wallAtHold, "wall=$startWall hold=${held.wallAtHold}")) return false
        val observedFrom = maxOf(start.gameTime, mark.gameTime)
        val observedUntil = observedFrom + HELD_OBSERVATION_TICKS
        val recording = tableRecordingUntil(held.tableId, observedUntil + 1)
        if (!check("[${held.name}] The server samples the table while the presentation is held", recording != null) || recording == null) return false
        val deviation = recording.games.filter { it.sequence >= start.sequence && it.gameTime <= observedUntil }.firstNotNullOfOrNull { sample ->
            val game = sample.game
            when {
                game == null -> "the game is gone at ${sample.gameTime}"
                game.matchId != held.matchId -> "another match ${game.matchId} at ${sample.gameTime}"
                game.tableState != startGame.tableState -> "turn=${game.tableState.turnPhase} wall=${game.tableState.tileWall.remainingCount} at ${sample.gameTime}"
                else -> null
            }
        }
        return check("[${held.name}] The table state stays unchanged while the presentation is held", deviation == null, deviation)
    }

    /**
     * 展示接手時手牌維持攤開的順序：依編隊順序相鄰的兩張手牌，起點也相鄰，方向與間距都一樣。
     *
     * @param name 案例名稱。
     * @param tableId 牌桌。
     */
    private fun AutotestContext.checkShowcaseStartsInHandOrder(name: String, tableId: Uuid) {
        val stage = AutotestWorldServices.debug().tableTickRecorder.recording(tableId)?.spawnedEntities()?.singleOrNull { it.kind == DebugPresentationEntityKind.SHOWCASE }
        val starts = stage?.showcaseCards.orEmpty().filter { it.group == 0 }.map { Vec3(it.startOffsetX, it.startOffsetY, it.startOffsetZ) }
        val steps = starts.zipWithNext { from, to -> to.subtract(from) }
        check(
            name = "[$name] The showcase picks the hand up in the order it was laid down",
            passed = steps.size > 1 && steps.all { it.distanceTo(steps.first()) < SHOWCASE_START_TOLERANCE },
            detail = starts.toString(),
        )
    }

    /**
     * 展示舞台播放期間，桌上的局況顯示都保持隱形：舞台加入世界之後到舞台結束之前的每一次取樣，
     * 當時存在的每個局況顯示都是隱形的。舞台生成時各家資訊與場況顯示都要在桌上。
     *
     * @param name 案例名稱。
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkOverlaysHiddenDuringShowcase(name: String, tableId: Uuid) {
        val stage = AutotestWorldServices.debug().tableTickRecorder.recording(tableId)?.spawnedEntities()?.singleOrNull { it.kind == DebugPresentationEntityKind.SHOWCASE }
        if (!check("[$name] The server records one showcase stage spawn", stage != null) || stage == null) return
        val recording = tableRecordingUntil(tableId, stage.endGameTime)
        if (!check("[$name] The server samples the table until the showcase ends", recording != null) || recording == null) return
        check(
            name = "[$name] Both kinds of table overlay are on the table when the showcase stage spawns",
            passed = stage.overlaysPresent == DebugOverlayKind.entries.toSet(),
            detail = stage.overlaysPresent.toString(),
        )
        fun stateAt(samples: List<DebugOverlaySample>, sequence: Long) = samples.lastOrNull { it.sequence <= sequence }?.invisible
        val points = recording.samples.filter { it.sequence > stage.sequence && it.gameTime < stage.endGameTime }
        val shown = points.flatMap { point ->
            recording.overlays.filterValues { stateAt(it.samples, point.sequence) == false }.keys.map { point to it }
        }
        check(
            name = "[$name] The table overlays stay hidden while the showcase plays",
            passed = points.isNotEmpty() && shown.isEmpty(),
            detail = "spawn=${stage.sequence}@${stage.gameTime} end=${stage.endGameTime} samples=${points.size} shown=${shown.take(SHOWN_DETAIL_LIMIT)}",
        )
    }

    /**
     * 一張牌從 [since] 標記那時起的可見狀態改變：第一筆是標記那時的狀態，之後每一筆是可見與否或在不在主世界改變的時間。
     *
     * @param samples 伺服器記到的這張牌的狀態。
     * @param since 開始看的標記。
     * @return 依先後排列的遊戲時間與是否隱形；牌不在主世界時為 null。標記那時還沒追蹤這張牌時為空。
     */
    private fun visibilitySince(samples: List<DebugTileSample>, since: DebugRecordingMark): List<Pair<Long, Boolean?>> {
        val start = samples.indexOfLast { it.sequence <= since.sequence }
        if (start < 0) return emptyList()
        return samples.drop(start).map { it.gameTime to it.state?.invisible }.fold(emptyList()) { changes, change ->
            if (changes.isNotEmpty() && changes.last().second == change.second) changes else changes + change
        }
    }

    /**
     * 等放行後第一次摸牌，並檢查它是下一家在停住時那一局的一次摸牌：前後都是停住時的場次、局序與開局世代，牌山只少一張，
     * 只有下一家的摸牌次數多一次。依伺服器記到的對局比對前後兩份，摸完牌立刻打出也認得到。
     *
     * @param held 停住的和牌。
     * @param since 打開等待點之前的標記。
     * @return 伺服器記到這次摸牌的遊戲時間。時限內沒有摸牌、對局或局換掉，或不是這次摸牌時為 null。
     */
    private suspend fun AutotestContext.waitForNextDraw(held: HeldWin, since: DebugRecordingMark): Long? {
        val recorder = AutotestWorldServices.debug().tableTickRecorder
        var draw: Pair<DebugTableGameSample, DebugTableGameSample>? = null
        waitUntil {
            val games = recorder.recording(held.tableId)?.games.orEmpty()
            val index = games.indices.firstOrNull { index ->
                index > 0 && games[index].sequence > since.sequence && games[index].game.drawProgress() != games[index - 1].game.drawProgress()
            }
            draw = index?.let { games[it - 1] to games[it] }
            draw != null
        }
        val observed = draw
        val before = observed?.first?.game
        val after = observed?.second?.game
        val expected = before?.tableState?.drawCounts()?.let { counts -> counts + (held.nextPlayerId to (counts[held.nextPlayerId] ?: 0) + 1) }
        val passed = before != null &&
            after != null &&
            before.round() == held.roundAtHold &&
            after.round() == held.roundAtHold &&
            before.tableState.tileWall.remainingCount == held.wallAtHold &&
            after.tableState.tileWall.remainingCount == held.wallAtHold - 1 &&
            after.tableState.drawCounts() == expected
        check(
            name = "[${held.name}] The first draw after the win is the next player's single draw in this round",
            passed = passed,
            detail = "at=${observed?.second?.gameTime} hold=${held.roundAtHold}/${held.wallAtHold} next=${held.nextPlayerId} " +
                "before=${before.drawProgress()} after=${after.drawProgress()}",
        )
        return observed?.second?.gameTime?.takeIf { passed }
    }

    /**
     * 對局所在的局：場次、局序與開局世代。
     *
     * @return 三者。
     */
    private fun Game.round(): Triple<Uuid, Int, Long> = Triple(matchId, tableState.roundSerial, openingGeneration)

    /**
     * 判斷有沒有摸牌用的對局狀態：所在的局、牌山剩餘張數與各家摸牌次數。
     *
     * @return 三者；沒有對局時為 null。
     */
    private fun Game?.drawProgress(): Triple<Triple<Uuid, Int, Long>, Int, Map<Uuid, Int>>? = this?.let { Triple(it.round(), it.tableState.tileWall.remainingCount, it.tableState.drawCounts()) }

    /**
     * 各家這一局摸牌的次數。
     *
     * @return 玩家與次數。
     */
    private fun TableState.drawCounts(): Map<Uuid, Int> = players.associate { player -> player.id to player.actionHistory.count { it == GameAction.Draw } }

    /**
     * 續打期限等於實際最晚結束加上蓋牌時間。
     *
     * @param name 案例名稱。
     * @param snapshot 演出本體結束時的快照。
     * @param entities 放行後伺服器每一刻的紀錄記到的演出實體。
     * @return 續打期限。檢查失敗時為 null。
     */
    private fun AutotestContext.checkContinuingTimeline(name: String, snapshot: DebugWinSettledSnapshot, entities: WinEntities): Long? {
        val expected = entities.latestEnd?.plus(MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS)
        val actual = snapshot.continuingBusyUntilGameTime
        return actual.takeIf {
            check("[$name] The continuing timeline ends after the latest presentation end and the laydown", expected != null && actual == expected, "continuing=$actual expected=$expected")
        }
    }

    /**
     * 贏家的立牌：這次演出理牌排好的牌。
     *
     * @return 牌的識別碼。快照少了其中一張時，用到它的檢查會失敗。
     */
    private fun HeldWin.winnerTileIds(): List<Uuid> = AutotestWorldServices.debug().winPresentationProbe.observations(tableId).reorderedTileIds

    /**
     * 案例中伺服器記到確實加入世界的和牌演出實體的結束時間。
     *
     * @param recording 伺服器上的紀錄。
     * @return 演出實體。
     */
    private fun winEntities(recording: DebugTableTickRecording): WinEntities {
        val spawned = recording.spawnedEntities()
        fun ends(kind: DebugPresentationEntityKind): List<Long> = spawned.filter { it.kind == kind }.map { it.endGameTime }
        return WinEntities(
            celebrations = ends(DebugPresentationEntityKind.CELEBRATION),
            showcases = ends(DebugPresentationEntityKind.SHOWCASE),
            panels = ends(DebugPresentationEntityKind.WIN_PANEL),
            endsById = recording.entities.filter { record -> record.spawns.any { it.inserted } }.associate { it.id to it.endGameTime },
        )
    }

    /** 這個步驟中止對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_win_presentations"

    /** 立直後自摸一發的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/ippatsu_tsumo"

    /** 同上，改用開發用可宣告不聽的規則，提示解析經過一層可以讓它故意失敗的包裝。 */
    private const val NOTEN_SCENARIO_ID = "mahjongcraft:riichi/debug/ippatsu_tsumo_noten_declaration"

    /** 和牌演出在等待點與忙碌標記上的操作名稱。 */
    private const val WIN_OPERATION = "publishWinPresentation"

    /** 局序前進之前預期的忙碌標記：和牌演出，以及自摸之後排在它後面的桌面步驟，依名稱排序。 */
    private val ADVANCE_WIN_LEASES: List<String> = listOf("publishTableSteps", WIN_OPERATION).sorted()

    /** 展示舞台的生成來源。 */
    private const val SHOWCASE_SPAWN_SOURCE = "win-celebration-showcase"

    /** 判斷相鄰手牌的起點方向與間距相同時容許的誤差。 */
    private const val SHOWCASE_START_TOLERANCE = 1.0E-3

    /** 要求續打期間等它播完的展示理由。 */
    private val SHOWCASE_CUE: String = RiichiWinCelebrationCueIds.yakuman(RiichiYakuType.Tsuuiisou)

    /** 局況顯示檢查失敗時列出的取樣數上限。 */
    private const val SHOWN_DETAIL_LIMIT = 10

    /** 停住期間在伺服器上觀察下一家沒有摸牌的遊戲刻數。 */
    private const val HELD_OBSERVATION_TICKS = 40
}
