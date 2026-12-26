package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.player.Player
import org.koin.core.context.GlobalContext
import org.lwjgl.glfw.GLFW
import kotlin.uuid.Uuid

/**
 * 滑鼠模式的旁觀：機器人在另一張牌桌對局，本機玩家沒有對局，站在旁邊以按鍵進入。
 *
 * - 方向鍵與點資訊框都可以換到另一家的方向。
 * - 只能看，點牌桌不會離開。看得到牌面時，正在看的那一家的手牌移到鏡頭前面，換方向後換成另一家的。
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
        check("The watched player does not block the camera", others.isNotEmpty() && others.all(MouseModeHook::hides), "${others.map { it.position() }}")
        screenshot("watching")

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
        check("The player on the side is shown", others.none(MouseModeHook::hides))
        screenshot("next-seat")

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

    /** 牌桌的座位數。 */
    private const val SEAT_COUNT = 4
}
