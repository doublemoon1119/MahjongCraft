package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.holdWorldWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AFTER_RANKING_SETTLED_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.world.phys.EntityHitResult
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 滑鼠模式的自動進入與結算：開局時自動進入，自摸後手牌回到桌上，結算面板固定在畫面上。
 *
 * 分數排行顯示時停住世界，點一位玩家的那一行就停在他的明細，再點一次恢復輪流。
 */
internal object AutotestMouseModeSettlementStep : AutotestStep {
    override val id: String = "mouse-mode-settlement"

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
            val settings = original.copy(ruleConfig = RiichiRuleConfig(), flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong))
            if (!context.applyRoomSettings(tableId, settings, "The room plays riichi with a long time limit")) return
            configStore.save(config.copy(mouseMode = MouseModeConfig(autoEnterEnabled = true)))
            if (!context.check("A game is ready", context.ensureGameRunning())) return
            if (!context.loadOwnSeatScenario(WIN_SCENARIO)) return
            if (!context.check("The mode starts by itself with a new match", context.waitUntil { context.inMouseMode() })) return
            context.playWin(tableId)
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
    }

    /**
     * 由上往下點畫面中央，直到停在一位玩家的明細。
     *
     * @param renderer 結算面板的繪製器。
     * @param panel 結算面板。
     * @param column 點擊的 GUI 水平位置。
     * @return 點到玩家那一行的 GUI 垂直位置。整個畫面都沒有時為 null。
     */
    private suspend fun AutotestContext.pinnedRow(renderer: WinSettlementPresentationEntityRenderer, panel: WinSettlementPresentationEntity, column: Int): Int? {
        for (row in 0 until client.window.guiScaledHeight step ROW_STEP) {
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

    /** 分數排行開始前多久截取胡牌的明細，這時所有內容都已經出現，面板還沒開始淡出。 */
    private const val DETAILS_BEFORE_RANKING_TICKS = 16

    /** 每次往下移動多少再點，小於一行的高度。 */
    private const val ROW_STEP = 6

    /** 每次點擊後等幾個 tick 讓面板畫過一次。 */
    private const val PIN_TICKS = 4
}
