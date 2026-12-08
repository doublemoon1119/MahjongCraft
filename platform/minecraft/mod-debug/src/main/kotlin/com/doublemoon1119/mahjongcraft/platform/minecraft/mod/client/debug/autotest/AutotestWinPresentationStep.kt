@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.riichi.RiichiWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiGameAction
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.tile.component.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.WinCelebrationEffectEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugCueResolverFault
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugSettledWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugWinSettledSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.HandRevealSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.rotationDegrees
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.AABB
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 和牌演出的收尾，包括各種中途失敗：自摸一發的和牌演出停在呈現閘門上，故障案例先武裝一個故障，放行後檢查伺服器端快照與畫面。
 *
 * - 每個案例重新開一局、載入情境，結束時（包括檢查失敗而提早結束時）放開閘門、清掉故障與覆寫、關閉續打模式並中止對局。
 * - 停住時和牌演出的忙碌標記有一筆，本體走到收尾的案例在本體結束時的快照仍有一筆，結算通知到達時已不在。自摸之後排在它後面的其他呈現工作
 *   也可能持有忙碌標記，不影響判斷。
 * - 期望的期限由實際生成的實體推得：慶祝特效、展示舞台與結算面板各自結束時間中最晚者，稱為實際最晚結束。
 */
internal object AutotestWinPresentationStep : AutotestStep {
    override val id: String = "win-presentations"

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table"))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        for (case in WIN_CASES) {
            if (!context.runCase(tableId, case, checkNotNull(original))) return
        }
    }

    /**
     * 執行一個案例。開始前清掉探針紀錄，之前在這張桌子上的和牌與流局不算進案例。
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
        var cleaned = false
        try {
            case.run(this, tableId)
        } finally {
            cleaned = withContext(NonCancellable) { cleanUpCase(tableId, case.name, original) }
        }
        return cleaned
    }

    /**
     * [runCase] 的收拾。不論前面的步驟如何，最後都清掉探針紀錄。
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
                cleanupStep(name, "clear the probe") { AutotestWorldServices.debug().winPresentationProbe.clear(tableId) } != null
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
        val inRoom = cleanupStep(name, "end the match") { endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends a win presentation case") } == true
        if (!check("[$name] The table is a room at the end of the case", inRoom)) return false
        if (cleanupStep(name, "check the table is cleared") { checkTableCleared(name, tableId, presentationBefore) } != true) return false
        val sentinelRemoved = cleanupStep(name, "check the test sentinel") {
            val sentinelTileId = debug.winPresentationProbe.observations(tableId).restoreFault?.targetTileId ?: return@cleanupStep true
            val removed = waitUntil(SYNC_TIMEOUT) { onServer { server -> findTile(server, sentinelTileId) == null } }
            check("[$name] The tile carrying the test sentinel is removed with the match", removed)
        } == true
        cleaned = sentinelRemoved && cleaned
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
     * @property run 案例內容。
     */
    private class WinCase(val name: String, val run: suspend AutotestContext.(Uuid) -> Unit)

    /** 所有案例，依執行順序。 */
    private val WIN_CASES: List<WinCase> = listOf(
        WinCase("round ends") { tableId -> checkRoundEnds(tableId) },
        WinCase("skipped") { tableId -> checkSkipped(tableId) },
        WinCase("continuing") { tableId -> checkContinuing(tableId, showcase = false) },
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
     * @property revealedAtSubmit 送出自摸之前伺服器收下這一場的局結算次數。
     */
    private class HeldWin(
        val name: String,
        val tableId: Uuid,
        val matchId: Uuid,
        val winnerId: Uuid,
        val nextPlayerId: Uuid,
        val nextIsAi: Boolean,
        val wallAtHold: Int,
        val revealedAtSubmit: Int,
    )

    /**
     * 演出結算後收集的結果。
     *
     * @property settled 這次和牌演出的結算通知。
     * @property snapshot 演出本體結束時的快照。本體沒有走到收尾時為 null。
     * @property entities 測試讀到探針的結算紀錄之後，在伺服器讀到的桌旁這張桌子的演出實體。
     */
    private class SettledWin(val settled: DebugSettledWork, val snapshot: DebugWinSettledSnapshot?, val entities: WinEntities)

    /**
     * 放行後第一次在伺服器看到的牌山變少或對局換掉。
     *
     * @property matchId 讀到的場次。對局不存在時為 null。
     * @property wall 剩餘牌數。對局換掉時為 null。
     * @property drawer 剛摸牌的玩家。目前玩家沒有剛摸的牌或對局換掉時為 null。
     * @property gameTime 讀取時的世界時間。
     */
    private data class ObservedDraw(val matchId: Uuid?, val wall: Int?, val drawer: Uuid?, val gameTime: Long)

    /**
     * 桌旁這張桌子的演出實體的結束時間。
     *
     * @property celebrations 慶祝特效。
     * @property showcases 展示舞台。
     * @property panels 結算面板。
     */
    private class WinEntities(val celebrations: List<Long>, val showcases: List<Long>, val panels: List<Long>) {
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
     * @param showcase 是否以要求等待的展示理由覆寫這次和牌。
     * @param arm 送出自摸之前武裝故障。
     * @return 停住的和牌。任一步失敗時為 null。
     */
    private suspend fun AutotestContext.holdTsumo(
        name: String,
        tableId: Uuid,
        scenarioId: String = SCENARIO_ID,
        continuing: Boolean = false,
        showcase: Boolean = false,
        arm: () -> Unit = {},
    ): HeldWin? {
        if (!check("[$name] A game is ready", ensureGameRunning())) return null
        val feedback = runCommand("mahjongcraft debug scenario load $scenarioId")
        val answered = waitUntil(LOAD_TIMEOUT) { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result within $LOAD_TIMEOUT" }
        if (!check("[$name] The scenario loads", answered && feedback.succeeded, detail)) return null
        if (!check("[$name] The scenario presentation finishes", waitUntilTableIdle())) return null
        if (continuing && !check("[$name] The continuing win mode is set", runCheckedCommand("mahjongcraft debug continuing_win full"))) return null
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
        val matchId = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId)).matchId
        val revealedAtSubmit = revealedRounds(tableId, matchId)
        if (!check("[$name] Tsumo is accepted", submit(tsumo))) return null
        val held = waitUntil(SYNC_TIMEOUT) { debug.presentationGate.held(tableId).any { it.operation == WIN_OPERATION } }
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
            revealedAtSubmit = revealedAtSubmit,
        )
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
        debug.presentationGate.open(held.tableId)
        var result: SettledWin? = null
        waitUntil(SETTLEMENT_TIMEOUT) {
            val observations = debug.winPresentationProbe.observations(held.tableId)
            val settled = observations.settled.lastOrNull { it.operation == WIN_OPERATION && it.matchId == held.matchId } ?: return@waitUntil false
            result = SettledWin(settled, observations.wins.lastOrNull(), onServer { server -> winEntities(server, held.tableId) })
            true
        }
        val settled = result
        if (!check("[${held.name}] The win presentation settles", settled != null) || settled == null) return null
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
        val chatBaseline = roundResultLines()
        val held = holdTsumo("round ends", tableId) ?: return
        val probe = AutotestWorldServices.debug().winPresentationProbe
        check("[round ends] The adjusters are not called before the presentation runs", probe.observations(tableId).adjusterCalls == 0)
        val settled = release(held) ?: return
        val revealed = revealedRounds(tableId, held.matchId)
        check("[round ends] The server accepts the round result", revealed == held.revealedAtSubmit + 1, "before=${held.revealedAtSubmit} after=$revealed")
        check("[round ends] The client receives the round result", waitUntil(SYNC_TIMEOUT) { roundResultLines() > chatBaseline })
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
     * 案例 2，略過：停住期間讓桌子的表演識別碼失效，放行後不呼叫調整器，也不生成慶祝與結算面板。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkSkipped(tableId: Uuid) {
        val held = holdTsumo("skipped", tableId) ?: return
        onServer { _ -> AutotestWorldServices.services().activeTablePresentations.invalidate(tableId) }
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
            val drawnAt = waitForNextDraw(held)
            check(
                name = "[$name] The next player draws before the continuing presentation ends",
                passed = drawnAt != null && drawnAt < continuingEnd,
                detail = "drawnAt=$drawnAt continuingEnd=$continuingEnd",
            )
        }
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
        val wait = services.authoritativeStore.update { state ->
            val game = state.games[tableId]
            if (game == null || game.matchId != held.matchId || game.pendingTransition != null) return@update AuthoritativeStateUpdate(state, null)
            val added = PendingGameTransition.AwaitContinuationPresentation(game.nextDecisionRevision())
            AuthoritativeStateUpdate(state.copy(games = state.games + (tableId to game.copy(pendingTransition = added))), added)
        }
        if (!check("[$name] An unclaimed continuation wait is written", wait != null) || wait == null) return
        val written = services.gameRepository.getGame(tableId)?.pendingTransition
        if (!check("[$name] The game holds the written wait", written == wait, written.toString())) return
        val resumed = withContext(services.dispatchers.main) { AutotestWorldServices.debug().gameFlowCoordinator.resumePendingGameTransition(tableId) }
        check("[$name] The resume flow handles the wait", resumed)
        val after = services.gameRepository.getGame(tableId)
        check(
            name = "[$name] The resume flow removes the written wait",
            passed = after != null && after.matchId == held.matchId && after.pendingTransition == null,
            detail = after?.pendingTransition.toString(),
        )
        if (!checkNoDrawWhileHeld(held)) return
        val settled = release(held) ?: return
        check("[$name] The body ends without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[$name] The next player draws after the release", waitForNextDraw(held) != null)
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
        val chatBaseline = roundResultLines()
        val held = holdTsumo(name, tableId) ?: return
        val expected = waitUntilGameSettles(tableId, held.matchId)
        if (!check("[$name] The game stops changing while the presentation is held", expected != null) || expected == null) return
        val pending = AutotestWorldServices.services().presentationBusyTracker.pendingOperations(tableId)
        check("[$name] Only the win presentation and the table steps queued behind it hold leases before the advance", pending.sorted() == ADVANCE_WIN_LEASES, pending.toString())
        val winnerTileIds = expected.tableState.players.first { it.id == held.winnerId }.hand.let { hand -> hand.tiles.map { it.id } + listOfNotNull(hand.lastDrawn?.id) }
        val baseline = onServer { server -> winnerTileIds.associateWith { id -> findTile(server, id)?.let { it.position() to it.queuedSteps() } } }
        if (!check("[$name] The winner's tiles are on the table", baseline.values.none { it == null }, baseline.toString())) return
        check("[$name] The server has accepted no round result while held", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        if (!advanceRoundIdentity(name, tableId, expected, advance)) return
        val settled = release(held, runsBody = false) ?: return
        check("[$name] The stale presentation settles without failure", settled.settled.failure == null, settled.settled.failure.toString())
        check("[$name] No celebration spawns", settled.entities.celebrations.isEmpty())
        check("[$name] No showcase stage spawns", settled.entities.showcases.isEmpty())
        check("[$name] No settlement panel spawns", settled.entities.panels.isEmpty())
        val now = onServer { server -> winnerTileIds.associateWith { id -> findTile(server, id)?.let { it.position() to it.queuedSteps() } } }
        check("[$name] The winner's tiles keep their place and queue", now == baseline, "before=$baseline after=$now")
        check("[$name] The server accepts no round result", revealedRounds(tableId, held.matchId) == held.revealedAtSubmit)
        check("[$name] The adjusters are not called", AutotestWorldServices.debug().winPresentationProbe.observations(tableId).adjusterCalls == 0)
        if (!check("[$name] The client reaches the sync boundary", awaitSyncBoundary())) return
        check("[$name] The client receives no round result", roundResultLines() == chatBaseline, "${roundResultLines() - chatBaseline} new")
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
        var hiddenAt: Long? = null
        var restoredAt: Long? = null
        waitUntil(SETTLEMENT_TIMEOUT) {
            onServer { server ->
                val invisible = findTile(server, tileId)?.isInvisible
                val now = server.overworld().gameTime
                if (invisible == true && hiddenAt == null) hiddenAt = now
                if (invisible == false && hiddenAt != null) restoredAt = now
            }
            restoredAt != null
        }
        check("[$name] The tile turns invisible before the latest presentation end", (hiddenAt ?: Long.MAX_VALUE) < latestEnd, "hiddenAt=$hiddenAt latest=$latestEnd")
        check(
            name = "[$name] The tile turns visible again at the latest presentation end",
            passed = restoredAt?.let { it in latestEnd..latestEnd + RESTORE_TOLERANCE_TICKS } == true,
            detail = "restoredAt=$restoredAt latest=$latestEnd",
        )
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
                        motion.durationTicks == MahjongTileTableLayout.WIN_LAYDOWN_DURATION_TICKS &&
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
        val chatBaseline = roundResultLines()
        val held = holdTsumo(name, tableId, scenarioId = NOTEN_SCENARIO_ID) { DebugCueResolverFault.arm(mode) } ?: return
        val settled = release(held) ?: return
        val failures = DebugCueResolverFault.resolverFailures() to DebugCueResolverFault.listFailures()
        check("[$name] The fault fires once", failures == if (mode == DebugCueResolverFault.Mode.THROW) 1 to 0 else 0 to 1, failures.toString())
        val revealed = revealedRounds(tableId, held.matchId)
        check("[$name] The server accepts the round result", revealed == held.revealedAtSubmit + 1, "before=${held.revealedAtSubmit} after=$revealed")
        check("[$name] The client receives the round result", waitUntil(SYNC_TIMEOUT) { roundResultLines() > chatBaseline })
        check("[$name] The ordinary celebration spawns", settled.entities.celebrations.isNotEmpty())
        check("[$name] The settlement panel spawns", settled.entities.panels.isNotEmpty())
    }

    /**
     * 停住期間下一家是可摸牌的 AI，且一段時間內沒有摸牌。
     *
     * @param held 停住的和牌。
     * @return 檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkNoDrawWhileHeld(held: HeldWin): Boolean {
        if (!check("[${held.name}] The next player is an AI with tiles left to draw", held.nextIsAi && held.wallAtHold > 0)) return false
        val repository = AutotestWorldServices.services().gameRepository
        var baseline: Game? = null
        val awaiting = waitUntil(SYNC_TIMEOUT) {
            val game = repository.getGame(held.tableId)
            baseline = game
            game != null &&
                game.matchId == held.matchId &&
                game.pendingTransition == null &&
                game.tableState.turnPhase == TurnPhase.AwaitingDraw &&
                game.tableState.currentPlayer.id == held.nextPlayerId
        }
        val start = baseline
        if (!check("[${held.name}] The turn passes to the next player, waiting for a draw", awaiting && start != null, start?.tableState?.turnPhase.toString()) || start == null) return false
        val startWall = start.tableState.tileWall.remainingCount
        if (!check("[${held.name}] Nobody draws before the turn reaches the next player", startWall == held.wallAtHold, "wall=$startWall hold=${held.wallAtHold}")) return false
        var deviation: String? = null
        repeat(HELD_OBSERVATION_TICKS) {
            waitTicks(1)
            val game = repository.getGame(held.tableId)
            if (deviation == null) {
                deviation = when {
                    game == null -> "the game is gone"
                    game.matchId != held.matchId -> "another match ${game.matchId}"
                    game.tableState != start.tableState -> "turn=${game.tableState.turnPhase} wall=${game.tableState.tileWall.remainingCount}"
                    else -> null
                }
            }
        }
        return check("[${held.name}] The table state stays unchanged while the presentation is held", deviation == null, deviation)
    }

    /**
     * 等放行後第一次摸牌：同一場次、牌山只少一張、摸牌的是下一家，記下看到這次摸牌之後的世界時間。
     *
     * @param held 停住的和牌。
     * @return 看到摸牌時的世界時間，不早於摸牌。時限內沒有摸牌時為 null。
     */
    private suspend fun AutotestContext.waitForNextDraw(held: HeldWin): Long? {
        var draw: ObservedDraw? = null
        waitUntil(SETTLEMENT_TIMEOUT) {
            val game = AutotestWorldServices.services().gameRepository.getGame(held.tableId)
            val state = game?.tableState
            // 讀到對局之後才取時間，取到的時間不早於摸牌。
            draw = when {
                game == null || game.matchId != held.matchId -> ObservedDraw(matchId = game?.matchId, wall = null, drawer = null, gameTime = serverWorldTime())
                state == null || state.tileWall.remainingCount >= held.wallAtHold -> null
                else -> ObservedDraw(
                    matchId = game.matchId,
                    wall = state.tileWall.remainingCount,
                    drawer = state.currentPlayer.takeIf { it.hand.lastDrawn != null }?.id,
                    gameTime = serverWorldTime(),
                )
            }
            draw != null
        }
        val observed = draw
        check(
            name = "[${held.name}] The first draw after the win is the next player's single draw in this match",
            passed = observed != null && observed.matchId == held.matchId && observed.wall == held.wallAtHold - 1 && observed.drawer == held.nextPlayerId,
            detail = "observed=$observed hold=${held.wallAtHold} next=${held.nextPlayerId}",
        )
        return observed?.gameTime
    }

    /**
     * 續打期限等於實際最晚結束加上蓋牌時間。
     *
     * @param name 案例名稱。
     * @param snapshot 演出本體結束時的快照。
     * @param entities 客戶端看到結算通知之後，在伺服器讀到的演出實體。
     * @return 續打期限。檢查失敗時為 null。
     */
    private fun AutotestContext.checkContinuingTimeline(name: String, snapshot: DebugWinSettledSnapshot, entities: WinEntities): Long? {
        val expected = entities.latestEnd?.plus(MahjongTileTableLayout.WIN_LAYDOWN_DURATION_TICKS)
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
     * 桌旁這張桌子的演出實體的結束時間。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     * @param tableId 牌桌。
     * @return 演出實體。
     */
    private fun winEntities(server: MinecraftServer, tableId: Uuid): WinEntities {
        val area = AABB(AutotestTable.POSITION).inflate(SEARCH_RADIUS)
        val level = server.overworld()
        return WinEntities(
            celebrations = level.getEntitiesOfClass(WinCelebrationEffectEntity::class.java, area) { it.managedTableId == tableId }.map { it.endGameTime },
            showcases = level.getEntitiesOfClass(WinCelebrationShowcaseEntity::class.java, area) { it.managedTableId == tableId }.map { it.endGameTime },
            panels = level.getEntitiesOfClass(WinSettlementPresentationEntity::class.java, area) { it.managedTableId == tableId }.map { it.endGameTime },
        )
    }

    /** 這個步驟中止對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_win_presentations"

    /** 立直後自摸一發的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/ippatsu_tsumo"

    /** 同上，改用開發用可宣告不聽的規則，提示解析經過可武裝的失敗外層。 */
    private const val NOTEN_SCENARIO_ID = "mahjongcraft:riichi/debug/ippatsu_tsumo_noten_declaration"

    /** 和牌演出在等待點與忙碌標記上的操作名稱。 */
    private const val WIN_OPERATION = "publishWinPresentation"

    /** 局序前進之前預期的忙碌標記：和牌演出，以及自摸之後排在它後面的桌面步驟，依名稱排序。 */
    private val ADVANCE_WIN_LEASES: List<String> = listOf("publishTableSteps", WIN_OPERATION).sorted()

    /** 展示舞台的生成來源。 */
    private const val SHOWCASE_SPAWN_SOURCE = "win-celebration-showcase"

    /** 要求續打期間等它播完的展示理由。 */
    private val SHOWCASE_CUE: String = RiichiWinCelebrationCueIds.yakuman(RiichiYakuType.Tsuuiisou)

    /** 找桌旁演出實體的水平與垂直範圍。 */
    private const val SEARCH_RADIUS = 16.0

    /** 收尾恢復可見時，伺服器端觀察允許晚於預定時間的遊戲刻數，是客戶端輪詢的間隔。 */
    private const val RESTORE_TOLERANCE_TICKS = 2L

    /** 停住期間觀察下一家沒有摸牌的遊戲刻數。 */
    private const val HELD_OBSERVATION_TICKS = 40

    /** 等伺服器處理與用戶端收到變化的最長時間。 */
    private val SYNC_TIMEOUT = 10.seconds

    /** 等場景載入結果的最長時間。 */
    private val LOAD_TIMEOUT = 3.minutes

    /** 放行後等演出結算與收尾的最長時間。 */
    private val SETTLEMENT_TIMEOUT = 60.seconds
}
