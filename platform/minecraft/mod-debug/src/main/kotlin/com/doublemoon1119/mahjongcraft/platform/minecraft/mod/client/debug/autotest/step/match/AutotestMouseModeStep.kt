package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.serverDecisionKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.scrollScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.util.Mth
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import org.lwjgl.glfw.GLFW
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式：以按鍵進入，用游標打牌與鳴牌。
 *
 * - 按鍵進入後鏡頭移到牌桌上方。滾輪可以放大，開啟聊天後回到滑鼠模式，按 Esc 離開後鏡頭回到玩家。
 * - 游標指著的手牌就是選到的牌，點一下就打出那一張。
 * - 設定為點兩下打出時，點一下只升起那張牌。設定以右鍵打出剛摸的牌時，點在資訊框上沒有作用，點在空白處才打出。
 * - 可以碰的時候響一次提示音，畫面上有碰的按鈕，點下去就碰。
 * - 被傳送走時自動離開。
 */
internal object AutotestMouseModeStep : AutotestStep {
    override val id: String = "mouse-mode"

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
            if (!context.check("A game is ready", context.ensureGameRunning())) return
            if (!context.load(DISCARD_SCENARIO)) return
            context.awaitOwnTurn(tableId)?.use { context.playDiscard(tableId) }
            if (!context.load(DISCARD_SCENARIO)) return
            context.awaitOwnTurn(tableId)?.use { context.playQuickDiscard(tableId) }
            val sounds = AutotestRuntime.peekSounds().size
            if (!context.load(PON_SCENARIO)) return
            context.playPon(tableId, sounds)
            context.checkTeleport()
        } finally {
            withContext(NonCancellable) {
                AutotestCursor.release()
                context.client.setScreen(null)
                context.leaveIfActive()
                configStore.save(config)
                context.restoreRoom(tableId, original)
            }
        }
    }

    /** 滑鼠模式。 */
    private val mode: MouseModeController get() = GlobalContext.get().get()

    /** 個人設定，步驟結束時還原。 */
    private val configStore: MahjongClientConfigStore get() = GlobalContext.get().get()

    /** 滑鼠模式的鏡頭。 */
    private val camera: MouseModeCamera get() = GlobalContext.get().get()

    /**
     * 等到本機收到輪到自己出牌的提示，並擋住逾時代打。計時不能停住，停住時伺服器不送出提示。
     *
     * @param tableId 牌桌。
     * @return 持有，關掉時恢復逾時代打。等不到時已記錄失敗並回傳 null。
     */
    private suspend fun AutotestContext.awaitOwnTurn(tableId: Uuid): AutoCloseable? {
        val hold = AutotestWorldServices.debug().decisionTimeoutHold.open(tableId)
        val ready = waitUntil { currentPrompt?.decisionKey?.let { it == serverDecisionKey() } == true }
        if (check("The local player is asked to discard", ready, offeredActions())) return hold
        hold.close()
        return null
    }

    /** 一張牌在畫面上顯示的中心。自己的手牌由本機排列，與伺服器上的位置不同。 */
    private fun shownCenter(tile: MahjongTileEntity): Vec3 = GlobalContext.get().get<ClientHandTileLayoutController>().adjustedBox(tile).center

    /** 載入固定牌面的情境並等演出播完。 */
    private suspend fun AutotestContext.load(scenarioId: String): Boolean {
        val seat = AutotestTable.lastSeat ?: return check("Scenario $scenarioId has a recorded seat", passed = false)
        val feedback = runCommand("mahjongcraft debug scenario load $scenarioId recover $seat")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        if (!check("Scenario $scenarioId loads", answered && feedback.succeeded, feedback.failures.joinToString())) return false
        return check("Scenario $scenarioId finishes its presentation", waitUntilTableIdle())
    }

    /** 進入、放大、聊天、離開，再點一張手牌打出。 */
    private suspend fun AutotestContext.playDiscard(tableId: Uuid) {
        if (!enter("discard")) return
        screenshot("table")

        val before = camera.target
        scrollScreen(checkNotNull(client.screen), 0.0, 0.0, ZOOM_NOTCHES)
        check("The wheel moves the camera", waitUntil(SHORT_TICKS) { camera.target != before })
        scrollScreen(checkNotNull(client.screen), 0.0, 0.0, -ZOOM_NOTCHES)
        check("The camera returns to its distance", waitUntil(SHORT_TICKS) { settled() })

        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_T, 0, 0)
        check("The chat key opens the chat", waitUntil(SHORT_TICKS) { client.screen is ChatScreen })
        check("The mode goes on behind the chat", mode.isActive && camera.isAway)
        client.setScreen(null)
        check("Closing the chat returns to the mode", waitUntil(SHORT_TICKS) { inMode() })

        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0)
        check("Escape leaves the mode", waitUntil(SHORT_TICKS) { !mode.isActive && client.screen == null })
        check("The camera returns to the player", waitUntil(CAMERA_TICKS) { !camera.isAway })

        if (!enter("discard again")) return
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val hand = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }?.hand
        val chosen = hand?.standingTiles?.getOrNull(CHOSEN_TILE)
        val entity = chosen?.let { currentMatchTiles(client, tableId)[it.id] }
        if (!check("A hand tile is on the table", entity != null, "${hand?.standingTiles?.size} tiles") || entity == null) return
        val point = screenPoint(shownCenter(entity))
        if (!check("The tile is on the screen", point != null) || point == null) return
        AutotestCursor.placeAt(client, point.first, point.second)
        val pointed = waitUntil(SHORT_TICKS) { (client.hitResult as? EntityHitResult)?.entity === entity }
        if (!check("The cursor is on the tile", pointed, "$point ${(client.hitResult as? EntityHitResult)?.entity}")) return
        screenshot("pointing")
        if (!check("Clicks are accepted", waitUntil(SHORT_TICKS) { mode.acceptsClicks(client) })) return
        AutotestMouse.click(client, point.first, point.second)
        val discarded = waitUntil {
            val player = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }
            player?.discardPile?.entries?.lastOrNull()?.tile?.id == chosen.id
        }
        check("Clicking the tile discards it", discarded)
        AutotestCursor.release()
        leaveIfActive()
    }

    /** 點兩下打出的第一下只升起牌；右鍵打出剛摸的牌時，資訊框上的右鍵沒有作用。 */
    private suspend fun AutotestContext.playQuickDiscard(tableId: Uuid) {
        val mouseMode = MouseModeConfig(discardStyle = MouseModeDiscardStyle.DOUBLE_CLICK, quickDiscardDrawn = MouseModeQuickInput.RIGHT_CLICK)
        configStore.save(configStore.current.copy(mouseMode = mouseMode))
        if (!enter("quick discard")) return
        val before = ownPlayer(tableId)
        val drawn = before?.hand?.lastDrawn
        if (!check("A tile was just drawn", drawn != null, "${before?.hand}") || drawn == null) return
        val chosen = before.hand.standingTiles[CHOSEN_TILE]
        val point = currentMatchTiles(client, tableId)[chosen.id]?.let { screenPoint(shownCenter(it)) }
        if (!check("The tile to raise is on the screen", point != null) || point == null) return
        if (!check("Clicks are accepted for the raise", waitUntil(SHORT_TICKS) { mode.acceptsClicks(client) })) return
        AutotestMouse.click(client, point.first, point.second)
        waitTicks(NOTHING_HAPPENS_TICKS)
        check("The first click only raises the tile", ownPlayer(tableId)?.hand == before.hand)
        screenshot("raised")

        val seat = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.indexOfFirst { it.id == before.id } ?: return
        val box = GlobalContext.get().get<MouseModeInfoRenderer>().boxCenter(seat)
        if (!check("The own information is shown", box != null) || box == null) return
        AutotestMouse.click(client, box.first, box.second, GLFW.GLFW_MOUSE_BUTTON_RIGHT)
        waitTicks(NOTHING_HAPPENS_TICKS)
        check("A right click on the information does nothing", ownPlayer(tableId)?.hand == before.hand)

        AutotestMouse.click(client, client.window.guiScaledWidth / 2, client.window.guiScaledHeight / 2, GLFW.GLFW_MOUSE_BUTTON_RIGHT)
        check("A right click on the table discards the drawn tile", waitUntil { ownPlayer(tableId)?.discardPile?.entries?.lastOrNull()?.tile?.id == drawn.id })
        AutotestCursor.release()
        leaveIfActive()
    }

    /** 伺服器上本人目前的狀態。 */
    private suspend fun AutotestContext.ownPlayer(tableId: Uuid) = checkNotNull(client.player).uuid.toKotlinUuid().let { playerId ->
        AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }
    }

    /**
     * 可以碰的時候響一次提示音，再點畫面上的碰。
     *
     * @param tableId 牌桌。
     * @param sounds 載入情境之前已經播放過的聲音數量。
     */
    private suspend fun AutotestContext.playPon(tableId: Uuid, sounds: Int) {
        val pon = waitForAction(BuiltInGameActionIds.PON)
        if (!check("Pon is offered", pon != null, offeredActions()) || pon == null) return
        try {
            if (!enter("pon")) return
            check("The pon button is shown", waitUntil(SHORT_TICKS) { mode.buttonCenter(client, pon.action.token) != null })
            val heard = AutotestRuntime.peekSounds().drop(sounds).count { it.soundId == DecisionSounds.CHOICE_OFFERED }
            check("The choice sound plays once", heard == 1, "heard $heard")
            screenshot("pon")
            val center = mode.buttonCenter(client, pon.action.token) ?: return
            if (!check("Clicks are accepted for the pon", waitUntil(SHORT_TICKS) { mode.acceptsClicks(client) })) return
            AutotestMouse.click(client, center.first, center.second)
            val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
            val called = waitUntil {
                AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }?.hand?.melds?.isNotEmpty() == true
            }
            check("Clicking pon calls it", called)
            check("The mode goes on after the call", inMode())
            AutotestCursor.release()
            waitUntilTableIdle()
            check("The hand stays clear of the called tiles", waitUntil(CAMERA_TICKS) { handIsClear(tableId) }, "${handCenterOnScreen(tableId)} -> ${camera.handTarget}")
            screenshot("pon-called")
        } finally {
            pon.timeoutHold.close()
            decisionTimeoutHolds -= pon.timeoutHold
        }
    }

    /**
     * 自己整排立牌的中間在畫面的哪裡。
     *
     * @param tableId 牌桌。
     * @return 水平位置，畫面中央為 0，左右邊緣為 -1 與 1。沒有手牌時為 null。
     */
    private fun AutotestContext.handCenterOnScreen(tableId: Uuid): Double? {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val snapshot = GlobalContext.get().get<ClientMahjongStateStore>().gameSnapshot(tableId)
        val hand = snapshot?.players?.firstOrNull { it.id == playerId }?.hand ?: return null
        val tiles = currentMatchTiles(client, tableId)
        val columns = hand.standingTiles.mapNotNull { tiles[it.id] }.mapNotNull { tile -> screenPoint(shownCenter(tile))?.first }
        if (columns.isEmpty()) return null
        return (columns.min() + columns.max()).toDouble() / client.window.guiScaledWidth - 1
    }

    /**
     * 整排手牌是否停在要去的位置，而且全部在副露的左邊。
     *
     * @param tableId 牌桌。
     * @return 手牌還在移動或蓋住副露時為 false。
     */
    private fun AutotestContext.handIsClear(tableId: Uuid): Boolean {
        val target = camera.handTarget ?: return false
        val shown = handCenterOnScreen(tableId) ?: return false
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val hand = GlobalContext.get().get<ClientMahjongStateStore>().gameSnapshot(tableId)?.players?.firstOrNull { it.id == playerId }?.hand ?: return false
        val tiles = currentMatchTiles(client, tableId)
        val columns = { ids: List<Uuid> -> ids.mapNotNull { tiles[it] }.mapNotNull { screenPoint(shownCenter(it))?.first } }
        val standing = columns(hand.standingTiles.map { it.id })
        val called = columns(hand.melds.flatMap { meld -> meld.tiles.map { it.id } })
        return abs(shown - target.right) < HAND_SETTLED_DISTANCE && called.isNotEmpty() && standing.max() < called.min()
    }

    /** 被傳送走時自動離開，鏡頭立刻回到玩家。 */
    private suspend fun AutotestContext.checkTeleport() {
        if (!check("The mode is on before the teleport", mode.isActive)) return
        val player = checkNotNull(client.player)
        val home = player.position()
        val yaw = Mth.wrapDegrees(player.yRot)
        val pitch = player.xRot
        try {
            teleport(home.x, home.y, home.z - TELEPORT_DISTANCE, yaw, pitch)
            check("Being teleported leaves the mode", waitUntil(SHORT_TICKS) { !mode.isActive && !camera.isAway && client.screen == null })
        } finally {
            withContext(NonCancellable) { teleport(home.x, home.y, home.z, yaw, pitch) }
        }
    }

    /**
     * 以按鍵進入滑鼠模式，等鏡頭停好。
     *
     * @param name 檢查名稱裡的稱呼。
     * @return 進入成功時為 true。
     */
    private suspend fun AutotestContext.enter(name: String): Boolean {
        client.setScreen(null)
        KeyMapping.click(mode.toggleKey.defaultKey)
        if (!check("The key enters the mode for the $name", waitUntil(SHORT_TICKS) { inMode() }, "player at ${client.player?.position()}")) return false
        return check("The camera settles for the $name", waitUntil(CAMERA_TICKS) { settled() }, "${camera.current} -> ${camera.target}")
    }

    /** 還在滑鼠模式時離開。 */
    private suspend fun AutotestContext.leaveIfActive() {
        if (!mode.isActive) return
        mode.leave()
        client.setScreen(null)
        waitUntil(CAMERA_TICKS) { !camera.isAway }
    }

    /** 滑鼠模式的畫面是否開著。 */
    private fun AutotestContext.inMode(): Boolean = mode.isActive && client.screen?.javaClass?.simpleName == "MouseModeScreen"

    /** 鏡頭是否已經停在要停的位置。 */
    private fun settled(): Boolean {
        val current = camera.current?.pose ?: return false
        val target = camera.target?.pose ?: return false
        return abs(current.x - target.x) + abs(current.y - target.y) + abs(current.z - target.z) < SETTLED_DISTANCE
    }

    /**
     * 世界中的一點在畫面上的位置。
     *
     * @param point 世界座標。
     * @return GUI 座標。在畫面外時為 null。
     */
    private fun AutotestContext.screenPoint(point: Vec3): Pair<Int, Int>? {
        val window = client.window
        val (right, up) = camera.current?.screenPosition(point.x, point.y, point.z, window.width.toDouble() / window.height) ?: return null
        val x = (right + 1) / 2 * window.guiScaledWidth
        val y = (1 - up) / 2 * window.guiScaledHeight
        return (x.roundToInt() to y.roundToInt()).takeIf { x in 0.0..window.guiScaledWidth.toDouble() && y in 0.0..window.guiScaledHeight.toDouble() }
    }

    /** 中止對局讓牌桌回到房間。 */
    private suspend fun AutotestContext.endMatch(tableId: Uuid): Boolean = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the mouse mode")

    /** 牌桌回到房間並換回原本的設定。 */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        if (!check("The table is a room at the end of the step", endMatch(tableId))) return
        applyRoomSettings(tableId, original, "The room uses its original settings")
    }

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_mouse_mode"

    /** 輪到本人出牌的情境。 */
    private const val DISCARD_SCENARIO = "mahjongcraft:riichi/debug/showcase_midgame"

    /** 上家打出的牌可以碰的情境。 */
    private const val PON_SCENARIO = "mahjongcraft:riichi/debug/before_pao_pon"

    /** 打出手牌中的第幾張，從 0 起算。 */
    private const val CHOSEN_TILE = 4

    /** 滾輪轉幾格。 */
    private const val ZOOM_NOTCHES = 3.0

    /** 等待按鍵、點擊與畫面更新生效的最長 tick 數。 */
    private const val SHORT_TICKS = 60

    /** 確認點擊沒有作用時等多久。 */
    private const val NOTHING_HAPPENS_TICKS = 20

    /** 等待鏡頭移動結束的最長 tick 數。鏡頭依真正的時間移動，加速測試時同樣的時間經過更多 tick。 */
    private const val CAMERA_TICKS = 2000

    /** 鏡頭離目標多近算停好。 */
    private const val SETTLED_DISTANCE = 0.002

    /** 手牌的中間離要去的位置多近算停好。 */
    private const val HAND_SETTLED_DISTANCE = 0.02

    /** 傳送到多遠的地方。 */
    private const val TELEPORT_DISTANCE = 12.0
}
