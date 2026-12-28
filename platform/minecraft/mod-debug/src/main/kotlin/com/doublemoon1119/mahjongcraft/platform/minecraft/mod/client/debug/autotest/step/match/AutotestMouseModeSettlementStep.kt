package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.holdWorldWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AFTER_RANKING_SETTLED_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.confirmedOn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.drawSettlement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endRoundByCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enterMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.inMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.leaveMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.loadOwnSeatScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCameraSettled
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.winSettlement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.WinSettlementPresentationEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.PagedSettlementPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugNotenDeclarationRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.EntityHitResult
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式的自動進入與結算：開局時自動進入，自摸後手牌回到桌上，結算面板固定在畫面上。
 *
 * - 分數排行顯示時停住世界，點一位玩家的那一行就停在他的明細，再點一次恢復輪流。
 * - 房間裡只有本機玩家是真人，點結算面板的空白處就馬上換到下一頁：胡牌明細、分數排行、流局結算與整場結算都一樣。
 *   房間改成一局戰，打完一局就出現整場結算，最後一頁換頁之後回到房間。
 */
internal object AutotestMouseModeSettlementStep : AutotestStep {
    override val id: String = "mouse-mode-settlement"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatch(tableId))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        val config = configStore.current
        try {
            val settings = original.copy(ruleConfig = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame), flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong))
            if (!context.applyRoomSettings(tableId, settings, "The room plays riichi with a long time limit")) return
            configStore.save(config.copy(mouseMode = MouseModeConfig(autoEnterEnabled = true)))
            if (!context.check("A game is ready", context.ensureGameRunning())) return
            if (!context.loadOwnSeatScenario(WIN_SCENARIO)) return
            if (!context.check("The mode starts by itself with a new match", context.waitUntil { context.inMouseMode() })) return
            context.playWin(tableId)
            context.playDraw(tableId)
            context.playRevealedDraw(tableId)
        } finally {
            withContext(NonCancellable) {
                context.releaseWorld()
                AutotestCursor.release()
                context.client.setScreen(null)
                configStore.save(config)
                context.leaveMouseMode()
                if (context.check("The table is a room at the end of the step", context.endMatch(tableId))) {
                    context.applyRoomSettings(tableId, original, "The room uses its original settings")
                }
            }
        }
    }

    /** 個人設定，步驟結束時還原。 */
    private val configStore: MahjongClientConfigStore get() = GlobalContext.get().get()

    /**
     * 點自摸的按鈕，在分數排行落定時停住世界，再點玩家的那一行。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.playWin(tableId: Uuid) {
        val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
        if (!check("Tsumo is offered", tsumo != null, offeredActions()) || tsumo == null) return
        try {
            val shown = waitUntil(MOUSE_MODE_TICKS) { mouseMode.buttonCenter(client, tsumo.action.token) != null && mouseMode.acceptsClicks(client) }
            if (!check("The tsumo button is shown", shown)) return
            val button = checkNotNull(mouseMode.buttonCenter(client, tsumo.action.token))
            AutotestMouse.click(client, button.first, button.second)
        } finally {
            tsumo.timeoutHold.close()
            decisionTimeoutHolds -= tsumo.timeoutHold
        }
        val detailed = holdWorldWhen("the mouse mode hand details") { server ->
            winSettlement(server, tableId)?.let { server.overworld().gameTime >= it.startGameTime + it.rankingStartTick() - DETAILS_BEFORE_RANKING_TICKS } == true
        }
        if (!detailed) return
        check("The camera settles for the hand details", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() })
        screenshot("details")
        continueAtOnce("the hand details") { server -> winSettlement(server, tableId) }
        releaseWorld()
        val ranked = holdWorldWhen("the mouse mode ranking") { server ->
            winSettlement(server, tableId)?.let { server.overworld().gameTime >= it.startGameTime + it.rankingSettledTick() + AFTER_RANKING_SETTLED_TICKS } == true
        }
        if (!ranked) return
        check("The mode goes on during the settlement", inMouseMode())
        check("The hand is back on the table", mouseModeCamera.handTarget == null)
        check("The camera settles for the settlement", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() })
        screenshot("ranking")

        val panel = client.level?.entitiesForRendering()?.filterIsInstance<WinSettlementPresentationEntity>()?.firstOrNull { it.managedTableId == tableId }
        if (!check("The settlement is on the client", panel != null) || panel == null) return
        val renderer = client.entityRenderDispatcher.getRenderer(panel) as WinSettlementPresentationEntityRenderer
        val column = client.window.guiScaledWidth / 2
        val row = pinnedRow(renderer, panel, column)
        if (!check("Clicking a player keeps the details of that player", row != null) || row == null) return
        check("The cursor does not point at tiles behind the panel", client.hitResult !is EntityHitResult)
        screenshot("pinned")
        AutotestMouse.click(client, column, row)
        check("Clicking the player again lets the details take turns", waitUntil(MOUSE_MODE_TICKS) { renderer.pinnedPlayer(panel) == null })
        reenter(tableId)
        continueAtOnce("the score ranking") { server -> winSettlement(server, tableId) }
        finishMatch(tableId, "standings")
    }

    /**
     * 點過面板之後離開再進入滑鼠模式，確認重新進入不會被當成點了空白處。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.reenter(tableId: Uuid) {
        val before = onServer { server -> winSettlement(server, tableId)?.endGameTime }
        leaveMouseMode()
        if (!enterMouseMode("settlement again")) return
        waitClientTicks(PIN_TICKS)
        check("Entering the mode again does not move on", before != null && onServer { server -> winSettlement(server, tableId)?.endGameTime } == before)
    }

    /**
     * 再打一場，載入輪到本機玩家的牌局並強制流局，流局結算也可以點空白處換頁。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.playDraw(tableId: Uuid) {
        if (!check("Another game is ready", ensureGameRunning())) return
        if (!check("The mode starts by itself with another match", waitUntil { inMouseMode() })) return
        // 固定的牌局一開始就輪到本機玩家，不會先等本機玩家回應別人的捨牌。
        if (!loadOwnSeatScenario(WIN_SCENARIO)) return
        if (holdLocalTurn()?.use { endRoundByCommand() } != true) return
        if (continueDrawRanking(tableId, "draw")) finishMatch(tableId, "draw-standings")
    }

    /**
     * 摸完牌牆流局，先公開聽牌再顯示分數排行，兩頁都可以點空白處換頁。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.playRevealedDraw(tableId: Uuid) {
        if (!check("A game for the revealed draw is ready", ensureGameRunning())) return
        if (!check("The mode starts by itself before the revealed draw", waitUntil { inMouseMode() })) return
        if (!loadOwnSeatScenario(DRAW_SCENARIO)) return
        if (!check("The hand is played to an exhaustive draw", waitUntil { drawAndRevealTenpai(tableId) })) return
        val informed = holdWorldWhen("the mouse mode draw information") { server ->
            drawSettlement(server, tableId)?.let {
                it.hasInformationPhase && server.overworld().gameTime >= it.startGameTime + ExhaustiveDrawSettlementPresentationEntity.INFORMATION_FADE_OUT_TICK - INFORMATION_BEFORE_FADE_OUT_TICKS
            } == true
        }
        if (!informed) return
        check("The camera settles for the draw information", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() })
        screenshot("draw-information")
        continueAtOnce("the draw information") { server -> drawSettlement(server, tableId) }
        releaseWorld()
        continueDrawRanking(tableId, "draw-revealed")
        releaseWorld()
    }

    /**
     * 對局在等本機玩家時替他回應：打出剛摸的牌、不鳴牌，流局前選擇公開聽牌。
     *
     * @param tableId 牌桌。
     * @return 這一局已經結束時為 true。
     */
    private suspend fun AutotestContext.drawAndRevealTenpai(tableId: Uuid): Boolean {
        val game = AutotestWorldServices.services().gameRepository.getGame(tableId) ?: return false
        val state = game.tableState
        val phase = state.turnPhase
        if (phase is TurnPhase.RoundOver) return true
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val identity = game.playerDecisionIdentity(playerId, PlayerActionContextResolver()) ?: return false
        val decision = game.pendingRuleDecision
        val command = when {
            decision != null -> GameCommand.SubmitRuleDecision(decision.id, RuleDecisionSubmission.Choice(DebugNotenDeclarationRuleDecisionResolver.REVEAL_TENPAI_OPTION))
            phase is TurnPhase.AwaitingDiscardReaction -> GameCommand.RespondToDiscard(action = GameAction.Pass, reactionId = phase.reaction.id)
            else -> GameCommand.Discard(state.currentPlayer.hand.lastDrawn?.id ?: return false)
        }
        // 牌桌還在播放演出時會被拒絕，下一次再送。
        AutotestWorldServices.debug().gameplayAdmission.runAdmitted {
            AutotestWorldServices.debug().gameFlowCoordinator.dispatch(
                gameId = tableId,
                playerId = playerId,
                command = command,
                expectedDecision = identity,
                expectedMatchId = game.matchId,
            )
        }
        return false
    }

    /**
     * 等流局結算的分數排行落定，點空白處換頁。
     *
     * @param tableId 牌桌。
     * @param name 截圖名稱。
     * @return 停在分數排行時為 true。
     */
    private suspend fun AutotestContext.continueDrawRanking(tableId: Uuid, name: String): Boolean {
        val settled = holdWorldWhen("the mouse mode $name ranking") { server ->
            drawSettlement(server, tableId)?.let {
                server.overworld().gameTime >= it.startGameTime + ExhaustiveDrawSettlementPresentationEntity.rankingSettledSoundTick(it.hasInformationPhase) + AFTER_RANKING_SETTLED_TICKS
            } == true
        }
        if (!settled) return false
        check("The camera settles for the $name settlement", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() })
        screenshot(name)
        continueAtOnce("the $name ranking") { server -> drawSettlement(server, tableId) }
        return true
    }

    /**
     * 等整場結算的名次都出現，點空白處換頁，牌桌回到房間。
     *
     * @param tableId 牌桌。
     * @param name 截圖名稱。
     */
    private suspend fun AutotestContext.finishMatch(tableId: Uuid, name: String) {
        val shown = holdWorldWhen("the mouse mode $name") { server ->
            matchSettlement(server, tableId)?.let { panel ->
                val lastRow = MatchSettlementPresentationEntity.rowRevealTick(panel.players.lastIndex, panel.rowRevealIntervalTicks)
                server.overworld().gameTime >= panel.startGameTime + lastRow + AFTER_RANKING_SETTLED_TICKS
            } == true
        }
        if (!shown) return
        screenshot(name)
        continueAtOnce("the final standings") { server -> matchSettlement(server, tableId) }
        releaseWorld()
        check("The table is a room after the final standings", waitUntil { AutotestWorldServices.services().roomRepository.getRoom(tableId) != null })
    }

    /**
     * 世界停住時點結算面板的空白處，確認伺服器馬上把面板提早。
     *
     * @param subject 面板目前這一頁，寫入檢查名稱。
     * @param find 找出伺服器上的面板。
     */
    private suspend fun AutotestContext.continueAtOnce(subject: String, find: (MinecraftServer) -> PagedSettlementPanel?) {
        val before = onServer { server -> find(server)?.endGameTime }
        if (!check("$subject is on the server before the click", before != null) || before == null) return
        AutotestMouse.click(client, client.window.guiScaledWidth / 2, BLANK_ROW)
        val moved = waitUntil(MOUSE_MODE_TICKS) { onServer { server -> find(server)?.let { it.endGameTime < before } == true } }
        check("Clicking a blank area moves on from $subject", moved)
    }

    /**
     * 牌桌上已確認顯示的整場結算。
     *
     * @param server 伺服器。
     * @param tableId 牌桌。
     * @return 結算實體。沒有時為 null。
     */
    private fun matchSettlement(server: MinecraftServer, tableId: Uuid): MatchSettlementPresentationEntity? = confirmedOn(server, tableId)

    /**
     * 從畫面正中央往下點，直到停在一位玩家的明細。正中央就在排名列上，不會先點到空白處而換頁。
     *
     * @param renderer 結算面板的繪製器。
     * @param panel 結算面板。
     * @param column 點擊的 GUI 水平位置。
     * @return 點到玩家那一行的 GUI 垂直位置。都沒有時為 null。
     */
    private suspend fun AutotestContext.pinnedRow(renderer: WinSettlementPresentationEntityRenderer, panel: WinSettlementPresentationEntity, column: Int): Int? {
        for (row in client.window.guiScaledHeight / 2 until client.window.guiScaledHeight step ROW_STEP) {
            AutotestMouse.click(client, column, row)
            waitClientTicks(PIN_TICKS)
            if (renderer.pinnedPlayer(panel) != null) return row
        }
        return null
    }

    /** 中止對局讓牌桌回到房間。 */
    private suspend fun AutotestContext.endMatch(tableId: Uuid): Boolean = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the mouse mode settlement")

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_mouse_mode_settlement"

    /** 本人可以自摸的情境。一本場，每位玩家都有收付明細。 */
    private const val WIN_SCENARIO = "mahjongcraft:riichi/debug/showcase_tsumo_repeat"

    /** 輪流摸切幾張就流局，而且有人聽牌的情境。 */
    private const val DRAW_SCENARIO = "mahjongcraft:riichi/debug/noten_declaration_exhaustive_draw"

    /** 聽牌資訊頁開始淡出前多久停住世界。 */
    private const val INFORMATION_BEFORE_FADE_OUT_TICKS = 14

    /** 分數排行開始前多久截取胡牌的明細，這時所有內容都已經出現，面板還沒開始淡出。 */
    private const val DETAILS_BEFORE_RANKING_TICKS = 16

    /** 面板上方空白處的 GUI 垂直位置。 */
    private const val BLANK_ROW = 2

    /** 每次往下移動多少再點，小於一行的高度。 */
    private const val ROW_STEP = 6

    /** 每次點擊後等幾個 tick 讓面板畫過一次。 */
    private const val PIN_TICKS = 4
}
