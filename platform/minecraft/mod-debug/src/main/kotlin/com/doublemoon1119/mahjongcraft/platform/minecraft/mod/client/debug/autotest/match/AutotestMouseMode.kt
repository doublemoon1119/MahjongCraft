package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeController
import net.minecraft.client.KeyMapping
import org.koin.core.context.GlobalContext
import kotlin.math.abs

/** 等待按鍵、點擊與畫面更新生效的最長 tick 數。 */
internal const val MOUSE_MODE_TICKS = 60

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
    val seat = AutotestTable.lastSeat ?: return check("Scenario $scenarioId has a recorded seat", passed = false)
    val feedback = runCommand("mahjongcraft debug scenario load $scenarioId recover $seat")
    // 指令只排程載入，結果之後才以回饋送回。
    val answered = waitUntil { feedback.answered }
    if (!check("Scenario $scenarioId loads", answered && feedback.succeeded, feedback.failures.joinToString())) return false
    return check("Scenario $scenarioId finishes its presentation", waitUntilTableIdle())
}
