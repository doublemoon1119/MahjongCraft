package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.logic.tile.component.platform.BuiltInTileComponentViews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import net.minecraft.client.KeyMapping
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/** 等介面隨操作改變的上限。介面照實際時間更新，加速時一刻很短，所以上限取得寬。 */
internal const val MOUSE_MODE_TICKS = 600

/** 操作之後停一下，讓不該發生的反應有機會發生，或讓畫面更新。 */
internal const val MOUSE_MODE_PAUSE_TICKS = 60

/** 等待鏡頭移動結束的最長 tick 數。鏡頭依真正的時間移動，加速測試時同樣的時間經過更多 tick。 */
internal const val MOUSE_MODE_CAMERA_TICKS = 2000

/** 鏡頭離目標多近算停好。 */
private const val SETTLED_DISTANCE = 0.002

/** 滑鼠模式。 */
internal val mouseMode: MouseModeController get() = GlobalContext.get().get()

/** 滑鼠模式的鏡頭。 */
internal val mouseModeCamera: MouseModeCamera get() = GlobalContext.get().get()

/**
 * 以按鍵進入滑鼠模式，等鏡頭停好。
 *
 * @param name 檢查名稱裡的稱呼。
 * @return 進入成功時為 true。
 */
internal suspend fun AutotestContext.enterMouseMode(name: String): Boolean {
    client.setScreen(null)
    KeyMapping.click(mouseMode.toggleKey.defaultKey)
    if (!check("The key enters the mode for the $name", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() }, "player at ${client.player?.position()}")) return false
    return check(
        name = "The camera settles for the $name",
        passed = waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() },
        detail = "${mouseModeCamera.current} -> ${mouseModeCamera.target}",
    )
}

/** 還在滑鼠模式時離開。 */
internal suspend fun AutotestContext.leaveMouseMode() {
    if (!mouseMode.isActive) return
    mouseMode.leave()
    client.setScreen(null)
    waitUntil(MOUSE_MODE_CAMERA_TICKS) { !mouseModeCamera.isAway }
}

/**
 * 滑鼠模式的畫面是否開著。
 *
 * @return 在滑鼠模式中而且沒有開著其他畫面時為 true。
 */
internal fun AutotestContext.inMouseMode(): Boolean = mouseMode.isActive && client.screen?.javaClass?.simpleName == "MouseModeScreen"

/**
 * 鏡頭是否已經停在要停的位置。
 *
 * @return 還在移動或不在滑鼠模式中時為 false。
 */
internal fun mouseModeCameraSettled(): Boolean {
    val current = mouseModeCamera.current?.pose ?: return false
    val target = mouseModeCamera.target?.pose ?: return false
    return abs(current.x - target.x) + abs(current.y - target.y) + abs(current.z - target.z) < SETTLED_DISTANCE
}

/**
 * 載入固定牌面的情境，本人坐在上次的座位，並等演出播完。
 *
 * @param scenarioId 情境識別碼。
 * @return 載入成功而且演出播完時為 true。
 */
internal suspend fun AutotestContext.loadOwnSeatScenario(scenarioId: String): Boolean {
    val seat = stepTable.lastSeat ?: return check("Scenario $scenarioId has a recorded seat", passed = false)
    if (!loadScenario(scenarioId, "Scenario $scenarioId loads", seat = seat)) return false
    return check("Scenario $scenarioId finishes its presentation", waitUntilTableIdle())
}

/**
 * 一張牌在畫面上顯示的中心。自己的手牌由本機排列，與伺服器上的位置不同。
 *
 * @param tile 牌。
 * @return 世界座標。
 */
internal fun shownCenter(tile: MahjongTileEntity): Vec3 = GlobalContext.get().get<ClientHandTileLayoutController>().adjustedBox(tile).center

/**
 * 世界中的一點在滑鼠模式畫面上的位置。
 *
 * @param point 世界座標。
 * @return GUI 座標。在畫面外時為 null。
 */
internal fun AutotestContext.screenPoint(point: Vec3): Pair<Int, Int>? {
    val window = client.window
    val (right, up) = mouseModeCamera.current?.screenPosition(point.x, point.y, point.z, window.width.toDouble() / window.height) ?: return null
    val x = (right + 1) / 2 * window.guiScaledWidth
    val y = (1 - up) / 2 * window.guiScaledHeight
    return (x.roundToInt() to y.roundToInt()).takeIf { x in 0.0..window.guiScaledWidth.toDouble() && y in 0.0..window.guiScaledHeight.toDouble() }
}

/**
 * 用戶端看得到的各家手上的透明牌。
 *
 * @param tableId 牌桌。
 * @return 各家手上透明牌的識別碼。
 */
internal fun transparentHandTiles(tableId: Uuid): Map<Uuid, Set<Uuid>> = GlobalContext.get().get<ClientMahjongStateStore>().gameSnapshot(tableId)?.players.orEmpty().associate { player ->
    player.id to (player.hand.standingTiles + listOfNotNull(player.hand.lastDrawn))
        .filter { it.face?.views?.get(BuiltInTileComponentViews.TRANSPARENT) != null }
        .mapTo(mutableSetOf()) { it.id }
}
