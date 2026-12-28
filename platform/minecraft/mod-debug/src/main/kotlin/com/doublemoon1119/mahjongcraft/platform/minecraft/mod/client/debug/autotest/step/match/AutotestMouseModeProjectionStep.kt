package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.logic.tile.component.platform.BuiltInTileComponentViews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enterMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.leaveMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.loadOwnSeatScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCameraSettled
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.serverDecisionKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileFaceProjectionPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式把別家手上透明牌的牌面投影到桌面上，沒有牌牆與有牌牆時各看一次。
 *
 * - 別家手上的每張透明牌都有投影，自己的牌與不透明的牌沒有。
 * - 關閉設定或離開滑鼠模式後不再顯示。
 */
internal object AutotestMouseModeProjectionStep : AutotestStep {
    override val id: String = "mouse-mode-projection"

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
            configStore.save(config.copy(mouseMode = MouseModeConfig()))
            if (!context.checkMatch(tableId, original, buildsWall = false)) return
            context.checkMatch(tableId, original, buildsWall = true)
        } finally {
            withContext(NonCancellable) {
                AutotestCursor.release()
                context.client.setScreen(null)
                context.leaveMouseMode()
                configStore.save(config)
                if (context.check("The table is a room at the end of the step", context.endMatch(tableId))) {
                    context.applyRoomSettings(tableId, original, "The room uses its original settings")
                }
            }
        }
    }

    /**
     * 以透明牌開一場對局，輪到自己時進入滑鼠模式檢查投影。
     *
     * @param tableId 牌桌。
     * @param original 房間原本的設定。
     * @param buildsWall 是否有牌牆。
     * @return 檢查完成時為 true。
     */
    private suspend fun AutotestContext.checkMatch(tableId: Uuid, original: GameConfig, buildsWall: Boolean): Boolean {
        val name = if (buildsWall) "wall" else "no-wall"
        val settings = original.copy(
            ruleConfig = RiichiRuleConfig(transparentTiles = true, buildsWall = buildsWall, redDoraCount = 0),
            flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong),
        )
        if (!check("The table is a room before the $name match", endMatch(tableId))) return false
        if (!applyRoomSettings(tableId, settings, "The $name room plays with transparent tiles")) return false
        if (!check("The $name game is ready", ensureGameRunning()) || !loadOwnSeatScenario(SCENARIO_ID)) return false
        AutotestWorldServices.debug().decisionTimeoutHold.open(tableId).use {
            val asked = waitUntil { currentPrompt?.decisionKey?.let { it == serverDecisionKey() } == true }
            if (!check("The local player is asked in the $name match", asked, offeredActions())) return false
            check("Nothing is projected in first person of the $name match", handLayout.projectedFaces.isEmpty())
            if (!enterMouseMode("$name match")) return false
            check("The hand moves to the camera in the $name match", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
            val expected = transparentTilesOfOthers(tableId)
            check("The other hands have transparent tiles in the $name match", expected.isNotEmpty())
            val shown = waitUntil(MOUSE_MODE_CAMERA_TICKS) { projectedTiles() == expected && handLayout.projectedFaces.all { it.projection.opacity == 1.0f } }
            check("Every one of them is projected in the $name match", shown, "${projectedTiles().size} of ${expected.size}")
            val pass = GlobalContext.get().get<TileFaceProjectionPass>()
            check("They are drawn in the $name match", waitUntil(MOUSE_MODE_TICKS) { pass.drawnFaces == expected.size }, "${pass.drawnFaces} of ${expected.size}")
            screenshot(name)

            val current = configStore.current
            configStore.save(current.copy(mouseMode = current.mouseMode.copy(tileProjectionEnabled = false)))
            check("Turning the setting off hides them in the $name match", waitUntil(MOUSE_MODE_TICKS) { handLayout.projectedFaces.isEmpty() && pass.drawnFaces == 0 })
            configStore.save(current)
            check("Turning it on shows them again in the $name match", waitUntil(MOUSE_MODE_TICKS) { projectedTiles() == expected })
            leaveMouseMode()
            check("Leaving the mode hides them in the $name match", waitUntil(MOUSE_MODE_TICKS) { handLayout.projectedFaces.isEmpty() })
        }
        return true
    }

    /** 本幀有投影的牌。 */
    private fun projectedTiles(): Set<Uuid> = handLayout.projectedFaces.mapTo(mutableSetOf()) { it.tileId }

    /**
     * 別家手上的透明牌。
     *
     * @param tableId 牌桌。
     * @return 牌的識別碼。
     */
    private fun AutotestContext.transparentTilesOfOthers(tableId: Uuid): Set<Uuid> {
        val ownId = checkNotNull(client.player).uuid.toKotlinUuid()
        val players = GlobalContext.get().get<ClientMahjongStateStore>().gameSnapshot(tableId)?.players.orEmpty().filter { it.id != ownId }
        return players.flatMap { it.hand.standingTiles + listOfNotNull(it.hand.lastDrawn) }
            .filter { it.face?.views?.get(BuiltInTileComponentViews.TRANSPARENT) != null }
            .mapTo(mutableSetOf()) { it.id }
    }

    /** 中止對局讓牌桌回到房間。 */
    private suspend fun AutotestContext.endMatch(tableId: Uuid): Boolean = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the tile projection")

    /** 客戶端個人設定。 */
    private val configStore: MahjongClientConfigStore get() = GlobalContext.get().get()

    /** 手牌實際顯示的位置與投影。 */
    private val handLayout: ClientHandTileLayoutController get() = GlobalContext.get().get()

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_mouse_mode_projection"

    /** 各家手上都有透明牌、輪到本人出牌的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/washizu_tiles"
}
