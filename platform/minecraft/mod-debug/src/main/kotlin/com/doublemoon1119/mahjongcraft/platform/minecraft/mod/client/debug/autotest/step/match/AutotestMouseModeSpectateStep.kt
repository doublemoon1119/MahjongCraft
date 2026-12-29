package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraOrbit
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.figure.FigureOpacity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enterMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.inMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.leaveMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCameraSettled
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.openBotRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.startBotMatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import org.lwjgl.glfw.GLFW
import kotlin.uuid.Uuid

/**
 * 滑鼠模式的旁觀：機器人在另一張牌桌對局，本機玩家沒有對局，站在旁邊以按鍵進入。
 *
 * - 方向鍵與點資訊框都可以換到另一家的方向。
 * - 只能看，點牌桌不會離開。看得到牌面時，正在看的那一家的手牌移到鏡頭前面，換方向後換成另一家的。
 * - 開啟設定後，其他人的手牌攤開平放。按住右鍵拖曳可以轉動鏡頭，擋住牌桌的人變成半透明，按方向鍵後回到正對著一家。
 * - 對局結束後自動離開。
 */
internal object AutotestMouseModeSpectateStep : AutotestStep {
    override val id: String = "mouse-mode-spectate"

    override suspend fun run(context: AutotestContext) {
        val ownTable = AutotestTable.tableId
        if (ownTable != null && !context.check("The player has no match before the step", context.endMatch(ownTable))) return
        val table = AutotestServerTable(rule = RiichiRuleModuleIds.RIICHI, botName = BOT_NAME, position = TABLE_POSITION, seedNumbers = listOf(1))
        val bot = context.onServer { server -> AutotestBotPlayer.join(server, BOT_NAME) }
        try {
            val tableId = context.onServer { table.place(bot) }
            if (!context.check("The bot places a table", tableId != null) || tableId == null) return
            if (!context.check("The table location is registered", context.waitUntil { AutotestWorldServices.services().tableLocationRegistry.get(tableId) != null })) return
            if (!context.openBotRoom(table, bot, tableId)) return
            val matchId = context.startBotMatch(table, bot, tableId) ?: return
            if (!context.teleport(x = TABLE_POSITION.x + 0.5, y = TABLE_POSITION.y.toDouble(), z = TABLE_POSITION.z + STANDING_DISTANCE, yaw = -180f, pitch = 30f)) return
            val synced = context.awaitWhileMatchAt("The match reaches the spectator", tableId, matchId) {
                // 桌面中央的面板在發完牌後出現，這時才能進入。
                GlobalContext.get().get<ClientMahjongStateStore>().allowsSpectating(tableId) &&
                    context.client.level?.entitiesForRendering()?.any { it is MahjongTableStatusEntity && it.managedTableId == tableId } == true
            }
            if (synced) context.watch(tableId)
        } finally {
            withContext(NonCancellable) {
                AutotestCursor.release()
                context.client.setScreen(null)
                context.leaveMouseMode()
                context.onServer { AutotestBotPlayer.leave(bot) }
            }
        }
    }

    /**
     * 進入旁觀、換方向，再等對局結束時自動離開。
     *
     * @param tableId 機器人的牌桌。
     */
    private suspend fun AutotestContext.watch(tableId: Uuid) {
        if (!enterMouseMode("spectated table")) return
        check("The mode only watches", mouseMode.isSpectating)
        check("The watched hand moves to the camera", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
        val others = client.level?.entitiesForRendering()?.toList().orEmpty().filter { it is Player && it !== client.player }
        check("The watched player does not block the camera", others.isNotEmpty() && waitUntil(MOUSE_MODE_CAMERA_TICKS) { others.all(MouseModeHook::hides) }, "${others.map { it.position() }}")
        screenshot("watching")
        checkSettingsList()

        val first = mouseModeCamera.target
        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0)
        check("The arrow key looks from the next seat", waitUntil(MOUSE_MODE_TICKS) { mouseModeCamera.target != first })
        val turned = mouseModeCamera.target
        // 按住時會重複收到按鍵，只轉一次。
        repeat(KEY_REPEATS) { checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0) }
        waitTicks(MOUSE_MODE_TICKS)
        check("Holding the arrow key turns only once", mouseModeCamera.target == turned)
        checkNotNull(client.screen).keyReleased(GLFW.GLFW_KEY_RIGHT, 0, 0)
        check("The camera settles at the next seat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
        check("The player on the side is shown", waitUntil(MOUSE_MODE_CAMERA_TICKS) { others.all { MouseModeHook.opacity(it) == 1f } })
        screenshot("next-seat")

        checkLaidHands(tableId)
        checkTurning()

        val second = mouseModeCamera.target
        val info = GlobalContext.get().get<MouseModeInfoRenderer>()
        val changed = (0 until SEAT_COUNT).any { seat ->
            val box = info.boxCenter(seat) ?: return@any false
            AutotestMouse.click(client, box.first, box.second)
            waitUntil(MOUSE_MODE_TICKS) { mouseModeCamera.target != second }
        }
        check("Clicking a player looks from that seat", changed)
        check("The camera settles at the clicked seat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() })

        AutotestMouse.click(client, client.window.guiScaledWidth / 2, client.window.guiScaledHeight / 2)
        waitTicks(MOUSE_MODE_TICKS)
        check("Clicking the table does not leave the mode", inMouseMode())

        if (!endMatch(tableId)) return
        check("The end of the match leaves the mode", waitUntil { !mouseMode.isActive && client.screen == null })
        check("The camera returns to the player", waitUntil(MOUSE_MODE_CAMERA_TICKS) { !mouseModeCamera.isAway })
    }

    /** 旁觀時展開的設定清單列出攤開其他手牌的開關，不列出只用於遊玩的打牌方式。 */
    private suspend fun AutotestContext.checkSettingsList() {
        val config = configStore.current

        /** 顯示這個文字的按鈕是否在畫面上。 */
        fun shown(label: Component): Boolean = mouseMode.settingsButtonCenter(client, label.string) != null
        val opener = mouseMode.settingsButtonCenter(client, Component.translatable(MinecraftMouseModeKeys.SETTINGS).string)
        if (!check("The settings button is shown while watching", opener != null) || opener == null) return
        // 只有攤開其他手牌是關閉的，畫面上的「關閉」就是它的開關。
        val onlyLaidHandsOff = config.mouseMode.copy(
            autoEnterEnabled = true,
            wallEnabled = true,
            tileProjectionEnabled = true,
            handAnalysisEnabled = true,
            laidHandsEnabled = false,
            discardStyle = MouseModeDiscardStyle.SINGLE_CLICK,
        )
        try {
            configStore.save(config.copy(mouseMode = onlyLaidHandsOff))
            AutotestMouse.click(client, opener.first, opener.second)
            check("The settings list opens while watching", waitUntil(MOUSE_MODE_TICKS) { shown(Component.translatable(MinecraftMouseModeKeys.MORE_SETTINGS)) })
            check("The settings list shows the options for watching", shown(Component.translatable(MinecraftClientConfigScreenKeys.DISABLED)))
            check("The settings list leaves out the options for playing", !shown(Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE_SINGLE)))
            screenshot("settings")
            checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0)
            check("Escape closes the settings list while watching", waitUntil(MOUSE_MODE_TICKS) { !shown(Component.translatable(MinecraftMouseModeKeys.MORE_SETTINGS)) } && inMouseMode())
        } finally {
            configStore.save(config)
        }
    }

    /**
     * 開啟攤開其他手牌的設定，確認只有正在看的那一家立著。換方向後換成另一家立著，關閉後全部立起來。
     *
     * @param tableId 機器人的牌桌。
     */
    private suspend fun AutotestContext.checkLaidHands(tableId: Uuid) {
        val config = configStore.current
        try {
            configStore.save(config.copy(mouseMode = config.mouseMode.copy(laidHandsEnabled = true)))
            check("The other hands lie flat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { flatHands(tableId) == SEAT_COUNT - 1 && mouseModeCameraSettled() }, "${flatHands(tableId)} hands")
            screenshot("laid-hands")
            val before = mouseModeCamera.target
            checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0)
            checkNotNull(client.screen).keyReleased(GLFW.GLFW_KEY_RIGHT, 0, 0)
            check("The camera turns to another seat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.target != before && mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
            check("Only the watched hand stands", waitUntil(MOUSE_MODE_CAMERA_TICKS) { flatHands(tableId) == SEAT_COUNT - 1 }, "${flatHands(tableId)} hands")
            drag(right = TURN_PIXELS, down = 0.0)
            check("Every hand lies flat while the camera is turned", waitUntil(MOUSE_MODE_CAMERA_TICKS) { flatHands(tableId) == SEAT_COUNT && mouseModeCameraSettled() }, "${flatHands(tableId)} hands")
            screenshot("laid-hands-turned")
            checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0)
            checkNotNull(client.screen).keyReleased(GLFW.GLFW_KEY_RIGHT, 0, 0)
        } finally {
            configStore.save(config)
        }
        check("Turning the setting off stands every hand up", waitUntil(MOUSE_MODE_CAMERA_TICKS) { flatHands(tableId) == 0 }, "${flatHands(tableId)} hands")
    }

    /** 按住右鍵拖曳轉動鏡頭，手牌回到桌上。按方向鍵後回到正對著一家。 */
    private suspend fun AutotestContext.checkTurning() {
        check("A hand is at the camera before turning", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
        drag(right = TURN_PIXELS, down = -LOW_PIXELS)
        check("Turning the camera puts the hand back on the table", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget == null && mouseModeCamera.handProgress <= 0.0 && mouseModeCameraSettled() })
        check("The camera looks almost level", mouseModeCamera.target?.pose?.pitch == TableCameraOrbit.PITCH_RANGE.start, "${mouseModeCamera.target?.pose}")
        val low = { figures().map(MouseModeHook::opacity).toSet() }
        check("Only the people in front of the low camera turn translucent", waitUntil(MOUSE_MODE_CAMERA_TICKS) { low() == setOf(FigureOpacity.TRANSLUCENT, 1f) }, "${low()}")
        screenshot("turned-low")
        val player = figures().filterIsInstance<Player>().single()
        val faded = (0 until SEAT_COUNT).any {
            drag(right = QUARTER_PIXELS, down = 0.0)
            waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() }
            waitTicks(FADE_TICKS)
            MouseModeHook.opacity(player) == FigureOpacity.TRANSLUCENT
        }
        check("A player in front of the camera turns translucent", faded)
        screenshot("turned-low-player")
        drag(right = 0.0, down = LOW_PIXELS * 2)
        check("The camera looks almost straight down", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.target?.pose?.pitch == TableCameraOrbit.PITCH_RANGE.endInclusive && mouseModeCameraSettled() })
        check("Nobody blocks the high camera", waitUntil(MOUSE_MODE_CAMERA_TICKS) { figures().all { MouseModeHook.opacity(it) == 1f } })
        screenshot("turned-high")
        drag(right = 0.0, down = -MIDDLE_PIXELS)
        check("The camera settles in the middle", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() })
        waitTicks(MOUSE_MODE_TICKS)
        screenshot("turned-middle")
        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_LEFT, 0, 0)
        checkNotNull(client.screen).keyReleased(GLFW.GLFW_KEY_LEFT, 0, 0)
        check("The arrow key returns to the front of a seat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
    }

    /** 坐在牌桌旁的玩家與機器人，不含本機玩家。 */
    private fun AutotestContext.figures(): List<Entity> = client.level?.entitiesForRendering()?.toList().orEmpty()
        .filter { (it is Player || it is MahjongBotEntity) && it !== client.player && it.distanceToSqr(Vec3.atCenterOf(TABLE_POSITION)) < SEATED_DISTANCE * SEATED_DISTANCE }

    /**
     * 按住右鍵從畫面中央拖曳。
     *
     * @param right 往右的距離。
     * @param down 往下的距離。
     */
    private fun AutotestContext.drag(right: Double, down: Double) {
        val screen = checkNotNull(client.screen)
        val x = client.window.guiScaledWidth / 2.0
        val y = client.window.guiScaledHeight / 2.0
        screen.mouseClicked(x, y, GLFW.GLFW_MOUSE_BUTTON_RIGHT)
        screen.mouseMoved(x + right, y + down)
        screen.mouseReleased(x + right, y + down, GLFW.GLFW_MOUSE_BUTTON_RIGHT)
    }

    /**
     * 手牌全部平放的有幾家。
     *
     * @param tableId 牌桌。
     * @return 家數。
     */
    private fun AutotestContext.flatHands(tableId: Uuid): Int {
        val layout = GlobalContext.get().get<ClientHandTileLayoutController>()
        val tiles = currentMatchTiles(client, tableId)
        return GlobalContext.get().get<ClientMahjongStateStore>().gameSnapshot(tableId)?.players.orEmpty().count { player ->
            player.hand.standingTiles.all { tile -> tiles[tile.id]?.let(layout::display)?.poseDegrees == FLAT_DEGREES }
        }
    }

    /** 個人設定，檢查結束時還原。 */
    private val configStore: MahjongClientConfigStore get() = GlobalContext.get().get()

    /** 中止對局讓牌桌回到房間。 */
    private suspend fun AutotestContext.endMatch(tableId: Uuid): Boolean = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the watched match")

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_mouse_mode_spectate"

    /** 機器人玩家的名稱。 */
    private const val BOT_NAME = "MahjongBot3"

    /** 機器人牌桌的位置，離其他步驟的牌桌夠遠。 */
    private val TABLE_POSITION = BlockPos(24, -60, -6)

    /** 本機玩家站在牌桌南方多遠。 */
    private const val STANDING_DISTANCE = 3.5

    /** 按住按鍵時重複收到幾次。 */
    private const val KEY_REPEATS = 3

    /** 轉動鏡頭時往旁邊拖曳的距離。 */
    private const val TURN_PIXELS = 70.0

    /** 轉到接近平視時往上拖曳的距離，超過能轉到的範圍。 */
    private const val LOW_PIXELS = 200.0

    /** 從最高的角度轉回大約 45 度時往上拖曳的距離。 */
    private const val MIDDLE_PIXELS = 80.0

    /** 鏡頭停好後多久，人物一定已經變淡或恢復。 */
    private const val FADE_TICKS = 20

    /** 繞牌桌轉大約四分之一圈時往旁邊拖曳的距離。 */
    private const val QUARTER_PIXELS = 180.0

    /** 坐著的人離牌桌多近。 */
    private const val SEATED_DISTANCE = 3.0

    /** 平放的牌的翻轉角。 */
    private const val FLAT_DEGREES = 90.0f

    /** 牌桌的座位數。 */
    private const val SEAT_COUNT = 4
}
