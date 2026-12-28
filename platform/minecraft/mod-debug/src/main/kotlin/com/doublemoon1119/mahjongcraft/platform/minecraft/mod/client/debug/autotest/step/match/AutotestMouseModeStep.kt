package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.armHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.awaitHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enterMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.inMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.leaveMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.loadOwnSeatScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCameraSettled
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.serverDecisionKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.scrollScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeWall
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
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
 * - 設定為自動進入時，第一局還在擲骰與發牌就進入，發完牌手牌移到鏡頭前面。
 * - 按鍵進入後鏡頭移到牌桌上方。滾輪可以放大，開啟聊天後回到滑鼠模式，按 Esc 離開後鏡頭回到玩家。
 * - 游標指著的手牌就是選到的牌，點一下就打出那一張。
 * - 拖曳手牌只改變順序，不會打出。自動整理手牌隨之關閉，重新開啟後恢復原本的順序。
 * - 設定為點兩下打出時，點一下只升起那張牌。設定以右鍵打出剛摸的牌時，點在資訊框上沒有作用，點在空白處才打出。
 * - 在空白處按住左鍵時顯示分差，放開後恢復，也不算點擊。
 * - 可以碰的時候響一次提示音，畫面上有碰的按鈕。指著按鈕時會用到的手牌浮起，點下去就碰。
 * - 被傳送走時自動離開。
 */
internal object AutotestMouseModeStep : AutotestStep {
    override val id: String = "mouse-mode"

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
            val settings = original.copy(ruleConfig = RiichiRuleConfig(), flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong))
            if (!context.applyRoomSettings(tableId, settings, "The room plays riichi with a long time limit")) return
            if (!context.watchOpening()) return
            if (!context.loadOwnSeatScenario(DISCARD_SCENARIO)) return
            context.awaitOwnTurn(tableId)?.use { context.playDiscard(tableId) }
            if (!context.loadOwnSeatScenario(DISCARD_SCENARIO)) return
            context.awaitOwnTurn(tableId)?.use { context.playQuickDiscard(tableId) }
            val sounds = AutotestRuntime.peekSounds().size
            if (!context.loadOwnSeatScenario(PON_SCENARIO)) return
            context.playPon(tableId, sounds)
            context.checkTeleport()
        } finally {
            withContext(NonCancellable) {
                AutotestCursor.release()
                context.client.setScreen(null)
                context.leaveMouseMode()
                configStore.save(config)
                context.restoreRoom(tableId, original)
            }
        }
    }

    /**
     * 設定為自動進入後開局，在滑鼠模式中看完擲骰與發牌。
     *
     * @return 對局開始時為 true。
     */
    private suspend fun AutotestContext.watchOpening(): Boolean = coroutineScope {
        val config = configStore.current
        configStore.save(config.copy(mouseMode = MouseModeConfig(autoEnterEnabled = true, wallEnabled = false)))
        // 結果面板淡入完成時停住世界，加速時也截得到。
        val dice = armHold { server ->
            server.overworld().allEntities.any { it is DiceRollPresentationEntity && it.displayConfirmed && it.level().gameTime >= it.revealGameTime + DICE_SHOWN_TICKS }
        }
        val opening = async {
            if (!check("The mode starts by itself with the match", waitUntil { inMouseMode() })) return@async
            check("The mode starts before the round information appears", client.level?.entitiesForRendering()?.none { it is MahjongTableStatusEntity } == true)
            // 加速時鏡頭停穩之前可能已經發完牌，牌牆一出現就確認。
            val wallAppeared = waitUntil { client.level?.entitiesForRendering()?.any { it is MahjongTileEntity && !it.isInvisible } == true }
            check("The wall is shown while it is built", wallAppeared && hiddenWallTiles() == 0, "appeared $wallAppeared, hidden ${hiddenWallTiles()}")
            try {
                if (!awaitHold("the dice result", dice)) return@async
                waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() }
                screenshot("opening")
            } finally {
                withContext(NonCancellable) { releaseWorld() }
            }
        }
        val running = check("A game is ready", ensureGameRunning())
        opening.await()
        if (running) {
            check("The mode goes on after the deal", inMouseMode())
            check("The hand comes to the camera after the deal", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null })
            check("The wall is hidden after the deal", waitUntil(MOUSE_MODE_CAMERA_TICKS) { hiddenWallTiles() > 0 })
        }
        leaveMouseMode()
        // 之後的檢查以按鍵進入，不再自動進入。
        configStore.save(config)
        running
    }

    /** 目前在畫面上藏起來的牌有幾張。 */
    private fun AutotestContext.hiddenWallTiles(): Int = client.level?.entitiesForRendering()?.count { it is MahjongTileEntity && MouseModeHook.hides(it) } ?: 0

    /** 關閉牌牆後整副牌牆都看不到，翻開的指示牌仍列在本局資訊中。 */
    private suspend fun AutotestContext.checkHiddenWall(tableId: Uuid) {
        val config = configStore.current
        val expected = GlobalContext.get().get<ClientMahjongStateStore>().gameSnapshot(tableId)?.tileWall?.tiles?.size
        check("The wall is shown by default", hiddenWallTiles() == 0)
        configStore.save(config.copy(mouseMode = config.mouseMode.copy(wallEnabled = false, handAnalysisEnabled = false)))
        check("Turning the wall off hides every tile of it", waitUntil(MOUSE_MODE_TICKS) { hiddenWallTiles() == expected }, "${hiddenWallTiles()} of $expected")
        check("The face-up wall tiles are still listed", GlobalContext.get().get<MouseModeWall>().faceUpTiles(client, tableId).isNotEmpty())
        val roundInfo = client.level?.entitiesForRendering()?.filterIsInstance<MahjongRoundInfoEntity>()?.firstOrNull { it.managedTableId == tableId }
        check("The round info knows how many wall tiles can be revealed", roundInfo?.maximumFaceUpWallTiles == RiichiWallProgress.MAX_DORA_INDICATOR_COUNT, "${roundInfo?.maximumFaceUpWallTiles}")
        screenshot("wall-hidden")
        configStore.save(config)
        check("Turning the wall on shows it again", waitUntil(MOUSE_MODE_TICKS) { hiddenWallTiles() == 0 })
    }

    /** 個人設定，步驟結束時還原。 */
    private val configStore: MahjongClientConfigStore get() = GlobalContext.get().get()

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

    /** 進入、放大、聊天、離開，再點一張手牌打出。 */
    private suspend fun AutotestContext.playDiscard(tableId: Uuid) {
        if (!enterMouseMode("discard")) return
        screenshot("table")

        val before = mouseModeCamera.target
        scrollScreen(checkNotNull(client.screen), 0.0, 0.0, ZOOM_NOTCHES)
        check("The wheel moves the camera", waitUntil(MOUSE_MODE_TICKS) { mouseModeCamera.target != before })
        scrollScreen(checkNotNull(client.screen), 0.0, 0.0, -ZOOM_NOTCHES)
        check("The camera returns to its distance", waitUntil(MOUSE_MODE_TICKS) { mouseModeCameraSettled() })

        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_T, 0, 0)
        check("The chat key opens the chat", waitUntil(MOUSE_MODE_TICKS) { client.screen is ChatScreen })
        check("The mode goes on behind the chat", mouseMode.isActive && mouseModeCamera.isAway)
        client.setScreen(null)
        check("Closing the chat returns to the mode", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() })

        checkSettings()
        checkHiddenWall(tableId)
        checkLayoutEditing()

        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0)
        check("Escape leaves the mode", waitUntil(MOUSE_MODE_TICKS) { !mouseMode.isActive && client.screen == null })
        check("The camera returns to the player", waitUntil(MOUSE_MODE_CAMERA_TICKS) { !mouseModeCamera.isAway })

        if (!enterMouseMode("discard again")) return
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val hand = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }?.hand
        val chosen = hand?.standingTiles?.getOrNull(CHOSEN_TILE)
        val entity = chosen?.let { currentMatchTiles(client, tableId)[it.id] }
        if (!check("A hand tile is on the table", entity != null, "${hand?.standingTiles?.size} tiles") || entity == null) return
        val point = screenPoint(shownCenter(entity))
        if (!check("The tile is on the screen", point != null) || point == null) return
        AutotestCursor.placeAt(client, point.first, point.second)
        val pointed = waitUntil(MOUSE_MODE_TICKS) { (client.hitResult as? EntityHitResult)?.entity === entity }
        if (!check("The cursor is on the tile", pointed, "$point ${(client.hitResult as? EntityHitResult)?.entity}")) return
        screenshot("pointing")
        if (!check("Clicks are accepted", waitUntil(MOUSE_MODE_TICKS) { mouseMode.acceptsClicks(client) })) return
        checkComparing(tableId)
        AutotestCursor.placeAt(client, point.first, point.second)
        waitUntil(MOUSE_MODE_TICKS) { (client.hitResult as? EntityHitResult)?.entity === entity }
        checkArranging(tableId, chosen.id, point)
        AutotestCursor.placeAt(client, point.first, point.second)
        waitUntil(MOUSE_MODE_TICKS) { (client.hitResult as? EntityHitResult)?.entity === entity }
        val screen = checkNotNull(client.screen)
        screen.mouseClicked(point.first.toDouble(), point.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
        waitTicks(NOTHING_HAPPENS_TICKS)
        check("Pressing a tile does not discard it yet", ownPlayer(tableId)?.hand == hand)
        screen.mouseReleased(point.first.toDouble(), point.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
        val discarded = waitUntil {
            val player = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }
            player?.discardPile?.entries?.lastOrNull()?.tile?.id == chosen.id
        }
        check("Clicking the tile discards it", discarded)
        AutotestCursor.release()
        leaveMouseMode()
    }

    /**
     * 在空白處按住左鍵看分差，放開後恢復。設定為雙擊空白處打出剛摸的牌時，看完放開後馬上再點一下，也不會打出。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkComparing(tableId: Uuid) {
        val config = configStore.current
        configStore.save(config.copy(mouseMode = config.mouseMode.copy(quickDiscardDrawn = MouseModeQuickInput.DOUBLE_CLICK_BLANK)))
        val hand = ownPlayer(tableId)?.hand
        val x = client.window.guiScaledWidth * BLANK_X
        val y = client.window.guiScaledHeight * BLANK_Y
        AutotestCursor.placeAt(client, x.roundToInt(), y.roundToInt())
        waitTicks(POINTING_TICKS)
        val screen = checkNotNull(client.screen)
        screen.mouseClicked(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT)
        check("A press does not change the scores at once", !mouseMode.comparesScores(client))
        check("Holding an empty area compares the scores", waitUntil(MOUSE_MODE_TICKS) { mouseMode.comparesScores(client) })
        screenshot("comparing")
        screen.mouseReleased(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT)
        check("Releasing shows the scores again", !mouseMode.comparesScores(client))
        // 緊接著點一下。前面的放開如果也算點擊，就會合成連點兩下。
        screen.mouseClicked(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT)
        screen.mouseReleased(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT)
        waitTicks(NOTHING_HAPPENS_TICKS)
        check("Comparing the scores is not a double click", ownPlayer(tableId)?.hand == hand)
        configStore.save(config)
    }

    /**
     * 把一張手牌往右拖過幾張牌，確認只改變順序、不會打出，並關閉自動整理手牌。重新開啟後恢復原本的順序。
     *
     * @param tableId 牌桌。
     * @param tileId 要拖曳的牌。
     * @param point 牌在畫面上的位置。
     */
    private suspend fun AutotestContext.checkArranging(tableId: Uuid, tileId: Uuid, point: Pair<Int, Int>) {
        val handSort = GlobalContext.get().get<ClientAutoSortHandPreferenceService>()
        val arrangement = GlobalContext.get().get<ClientHandTileLayoutController>().rearrangement
        val sorted = handSort.current()
        handSort.set(true)
        waitTicks(MOUSE_MODE_TICKS)
        val before = arrangement.arranged
        val hand = ownPlayer(tableId)?.hand
        val target = before.getOrNull(before.indexOf(tileId) + DRAGGED_COLUMNS)?.let { currentMatchTiles(client, tableId)[it] }?.let { screenPoint(shownCenter(it)) }
        if (!check("The place to drag to is on the screen", target != null) || target == null) return

        val screen = checkNotNull(client.screen)
        screen.mouseClicked(point.first.toDouble(), point.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
        listOf(target, point).forEach { screen.mouseMoved(it.first.toDouble(), it.second.toDouble()) }
        screen.mouseReleased(point.first.toDouble(), point.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
        waitTicks(NOTHING_HAPPENS_TICKS)
        check("Dragging a tile back to its place does nothing", ownPlayer(tableId)?.hand == hand && arrangement.arranged == before && handSort.current())

        screen.mouseClicked(point.first.toDouble(), point.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
        AutotestCursor.placeAt(client, target.first, target.second)
        screen.mouseMoved((point.first + target.first) / 2.0, target.second.toDouble())
        // 拖曳中按到別的按鍵不會中斷拖曳，之後繼續跟著滑鼠。
        screen.mouseClicked(target.first.toDouble(), target.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_RIGHT)
        screen.mouseReleased(target.first.toDouble(), target.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_RIGHT)
        screen.mouseMoved(target.first.toDouble(), target.second.toDouble())
        waitTicks(POINTING_TICKS)
        check("The dragged tile moves past the others", arrangement.isDragging && arrangement.arranged.indexOf(tileId) == before.indexOf(tileId) + DRAGGED_COLUMNS)
        screenshot("arranging")
        screen.mouseReleased(target.first.toDouble(), target.second.toDouble(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
        waitTicks(NOTHING_HAPPENS_TICKS)
        check("Dragging a tile does not discard it", ownPlayer(tableId)?.hand == hand)
        check("The new order stays", arrangement.arranged == before.toMutableList().apply { add(before.indexOf(tileId) + DRAGGED_COLUMNS, removeAt(before.indexOf(tileId))) })
        check("Auto sort is turned off", !handSort.current())
        screenshot("arranged")
        handSort.set(true)
        check("Turning auto sort on restores the order", waitUntil(MOUSE_MODE_TICKS) { arrangement.arranged == before })
        handSort.set(sorted)
        waitTicks(POINTING_TICKS)
    }

    /** 展開設定面板，改一個選項、捲動、收起，再從面板開啟完整的客戶端設定並返回。 */
    private suspend fun AutotestContext.checkSettings() {
        val settings = Component.translatable(MinecraftMouseModeKeys.SETTINGS).string
        val more = Component.translatable(MinecraftMouseModeKeys.MORE_SETTINGS).string
        if (!clickSetting(settings)) return
        if (!check("The settings button opens the panel", waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, more) != null })) return
        AutotestCursor.placeAt(client, 1, 1)
        waitTicks(POINTING_TICKS)
        screenshot("settings")

        val pitch = configStore.current.mouseMode.pitchDegrees
        val before = mouseModeCamera.target
        if (!clickSetting("+", occurrence = PITCH_STEP_BUTTON)) return
        check("A change in the panel is saved at once", configStore.current.mouseMode.pitchDegrees == pitch + 1, "${configStore.current.mouseMode}")
        check("The camera follows the change", waitUntil(MOUSE_MODE_TICKS) { mouseModeCamera.target != before && mouseModeCameraSettled() })
        waitTicks(POINTING_TICKS)
        screenshot("settings-pointing")
        val changed = mouseModeCamera.target
        val button = mouseMode.settingsButtonCenter(client, more) ?: return
        scrollScreen(checkNotNull(client.screen), button.first.toDouble(), button.second.toDouble(), ZOOM_NOTCHES)
        waitTicks(NOTHING_HAPPENS_TICKS)
        check("The wheel over the panel does not move the camera", mouseModeCamera.target == changed)

        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0)
        check("Escape closes only the panel", waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, more) == null } && inMouseMode())

        if (!clickSetting(settings)) return
        waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, more) != null }
        AutotestMouse.click(client, client.window.guiScaledWidth / 4, client.window.guiScaledHeight / 2)
        check("Clicking the table only closes the panel", waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, more) == null } && inMouseMode())

        if (!clickSetting(settings)) return
        waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, more) != null }
        if (!clickSetting(more)) return
        check("More settings opens the client settings", waitUntil(MOUSE_MODE_TICKS) { client.screen is MahjongClientConfigScreen })
        checkNotNull(client.screen).onClose()
        check("Closing the client settings returns to the mode", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() })
        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0)
        AutotestCursor.release()
    }

    /** 在牌桌上編輯畫面配置：拖動倒數，復原後再拖一次，按完成回到對局。 */
    private suspend fun AutotestContext.checkLayoutEditing() {
        /** 保存在個人設定中的位置。 */
        fun saved() = configStore.current.hudLayout.mouseMode
        val original = saved()
        if (!startLayoutEditing()) return
        AutotestCursor.placeAt(client, 1, client.window.guiScaledHeight - 1)
        waitTicks(POINTING_TICKS)
        screenshot("editing")

        if (!dragCountdown()) return
        check("Releasing saves the new position", saved().countdownX != original.countdownX && saved().countdownY != original.countdownY, "${saved()}")
        waitTicks(POINTING_TICKS)
        screenshot("editing-dragged")
        val moved = mouseMode.editedArea(client, MouseModeHudElement.COUNTDOWN)
        if (!clickSetting(Component.translatable(MinecraftClientConfigScreenKeys.UNDO).string)) return
        check("Undo returns to the positions before the edit", saved() == original, "${saved()}")
        check("The countdown moves back", waitUntil(MOUSE_MODE_TICKS) { mouseMode.editedArea(client, MouseModeHudElement.COUNTDOWN) != moved })

        if (!dragCountdown()) return
        if (!clickSetting(CommonComponents.GUI_DONE.string)) return
        check("Done returns to the match", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() && mouseMode.editedArea(client, MouseModeHudElement.COUNTDOWN) == null })
        check("Done keeps the new positions", saved() != original)
        configStore.save(configStore.current.copy(hudLayout = configStore.current.hudLayout.copy(mouseMode = original)))

        if (!startLayoutEditing() || !dragCountdown(releases = false)) return
        checkNotNull(client.screen).onClose()
        check("Esc ends editing without leaving mouse mode", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() && mouseMode.editedArea(client, MouseModeHudElement.COUNTDOWN) == null })
        check("An unfinished drag is not saved", saved() == original, "${saved()}")
        checkMovedSettingsButton()
        configStore.save(configStore.current.copy(hudLayout = configStore.current.hudLayout.copy(mouseMode = original)))
        AutotestCursor.release()
    }

    /** 把設定按鈕拖到左下方，編輯時按它不會展開面板，之後面板從它上方展開。 */
    private suspend fun AutotestContext.checkMovedSettingsButton() {
        if (!startLayoutEditing()) return
        val area = mouseMode.editedArea(client, MouseModeHudElement.SETTINGS_BUTTON) ?: return
        drag(area, toX = SETTINGS_BUTTON_LEFT, toY = client.window.guiScaledHeight * 0.6)
        val more = Component.translatable(MinecraftMouseModeKeys.MORE_SETTINGS).string
        check("Dragging the settings button does not open the panel", mouseMode.settingsButtonCenter(client, more) == null)
        if (!clickSetting(CommonComponents.GUI_DONE.string)) return
        val settings = Component.translatable(MinecraftMouseModeKeys.SETTINGS).string
        waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, settings)?.let { it.first < area.left() } == true }
        if (!clickSetting(settings)) return
        if (!check("The moved settings button opens the panel", waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, more) != null })) return
        val button = checkNotNull(mouseMode.settingsButtonCenter(client, settings))
        val last = checkNotNull(mouseMode.settingsButtonCenter(client, more))
        check("The panel opens above the moved button", last.second < button.second, "$last $button")
        AutotestCursor.placeAt(client, 1, 1)
        waitTicks(POINTING_TICKS)
        screenshot("settings-moved")
        checkNotNull(client.screen).onClose()
    }

    /**
     * 從設定面板開始編輯畫面配置。
     *
     * @return 每一個 HUD 都可以拖動時為 true。
     */
    private suspend fun AutotestContext.startLayoutEditing(): Boolean {
        if (!clickSetting(Component.translatable(MinecraftMouseModeKeys.SETTINGS).string)) return false
        val edit = Component.translatable(MinecraftMouseModeKeys.EDIT_LAYOUT).string
        waitUntil(MOUSE_MODE_TICKS) { mouseMode.settingsButtonCenter(client, edit) != null }
        if (!clickSetting(edit)) return false
        val shown = waitUntil(MOUSE_MODE_TICKS) { MouseModeHudElement.entries.all { mouseMode.editedArea(client, it) != null } }
        return check("Every part of the layout can be edited", shown)
    }

    /**
     * 把倒數往左上方拖到牌桌中間附近。
     *
     * @param releases 拖完是否放開。
     * @return 倒數有顯示時為 true。
     */
    private fun AutotestContext.dragCountdown(releases: Boolean = true): Boolean {
        val area = mouseMode.editedArea(client, MouseModeHudElement.COUNTDOWN)
        if (!check("The countdown can be dragged", area != null) || area == null) return false
        drag(area, toX = area.left() - DRAG_DISTANCE, toY = area.top() - DRAG_DISTANCE, releases = releases)
        return true
    }

    /**
     * 拖動一個 HUD。
     *
     * @param area HUD 目前的範圍。
     * @param toX 拖到哪裡，HUD 的左界。
     * @param toY 拖到哪裡，HUD 的上界。
     * @param releases 拖完是否放開。
     */
    private fun AutotestContext.drag(area: ScreenRectangle, toX: Double, toY: Double, releases: Boolean = true) {
        val screen = checkNotNull(client.screen)
        val x = area.left() + 2.0
        val y = area.top() + 2.0
        val endX = toX + 2.0
        val endY = toY + 2.0
        AutotestCursor.placeAt(client, endX.toInt(), endY.toInt())
        screen.mouseClicked(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT)
        screen.mouseDragged(endX, endY, GLFW.GLFW_MOUSE_BUTTON_LEFT, endX - x, endY - y)
        if (releases) screen.mouseReleased(endX, endY, GLFW.GLFW_MOUSE_BUTTON_LEFT)
    }

    /**
     * 點設定按鈕或設定面板上的一顆按鈕。
     *
     * @param label 按鈕上的文字。
     * @param occurrence 相同文字的按鈕中由上而下的第幾顆。
     * @return 按鈕有顯示時為 true。
     */
    private fun AutotestContext.clickSetting(label: String, occurrence: Int = 0): Boolean {
        val center = mouseMode.settingsButtonCenter(client, label, occurrence)
        if (!check("The $label button is shown", center != null) || center == null) return false
        AutotestCursor.placeAt(client, center.first, center.second)
        AutotestMouse.click(client, center.first, center.second)
        return true
    }

    /** 點兩下打出的第一下只升起牌；右鍵打出剛摸的牌時，資訊框上的右鍵沒有作用。 */
    private suspend fun AutotestContext.playQuickDiscard(tableId: Uuid) {
        val settings = MouseModeConfig(discardStyle = MouseModeDiscardStyle.DOUBLE_CLICK, quickDiscardDrawn = MouseModeQuickInput.RIGHT_CLICK)
        configStore.save(configStore.current.copy(mouseMode = settings))
        if (!enterMouseMode("quick discard")) return
        val before = ownPlayer(tableId)
        val drawn = before?.hand?.lastDrawn
        if (!check("A tile was just drawn", drawn != null, "${before?.hand}") || drawn == null) return
        val drawnEntity = currentMatchTiles(client, tableId)[drawn.id]
        val drawnPoint = drawnEntity?.let { screenPoint(shownCenter(it)) }
        if (!check("The drawn tile is on the screen", drawnPoint != null) || drawnPoint == null) return
        AutotestCursor.placeAt(client, drawnPoint.first, drawnPoint.second)
        check("The cursor is on the drawn tile", waitUntil(MOUSE_MODE_TICKS) { (client.hitResult as? EntityHitResult)?.entity === drawnEntity })
        screenshot("analysis")
        val chosen = before.hand.standingTiles[CHOSEN_TILE]
        val point = currentMatchTiles(client, tableId)[chosen.id]?.let { screenPoint(shownCenter(it)) }
        if (!check("The tile to raise is on the screen", point != null) || point == null) return
        if (!check("Clicks are accepted for the raise", waitUntil(MOUSE_MODE_TICKS) { mouseMode.acceptsClicks(client) })) return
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
        leaveMouseMode()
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
            if (!enterMouseMode("pon")) return
            check("The pon button is shown", waitUntil(MOUSE_MODE_TICKS) { mouseMode.buttonCenter(client, pon.action.token) != null })
            val heard = AutotestRuntime.peekSounds().drop(sounds).count { it.soundId == DecisionSounds.CHOICE_OFFERED }
            check("The choice sound plays once", heard == 1, "heard $heard")
            screenshot("pon")
            val center = mouseMode.buttonCenter(client, pon.action.token) ?: return
            if (!check("Clicks are accepted for the pon", waitUntil(MOUSE_MODE_TICKS) { mouseMode.acceptsClicks(client) })) return
            val before = ownPlayer(tableId)?.hand?.melds?.size
            checkHiddenInterface(center) { ownPlayer(tableId)?.hand?.melds?.size == before }
            val resting = handHeights(tableId)
            AutotestCursor.placeAt(client, center.first, center.second)
            val called = pon.action.previewTileAssetKeys.drop(1)
            check("Pointing at pon raises the two tiles it uses", waitUntil(MOUSE_MODE_TICKS) { raisedTiles(tableId, resting) == called }, "${raisedTiles(tableId, resting)} instead of $called")
            waitTicks(POINTING_TICKS)
            screenshot("pon-hover")
            AutotestCursor.placeAt(client, 1, 1)
            check("Leaving the button lowers them", waitUntil(MOUSE_MODE_TICKS) { raisedTiles(tableId, resting).isEmpty() })
            AutotestMouse.click(client, center.first, center.second)
            check("Clicking pon calls it", waitUntil { ownPlayer(tableId)?.hand?.melds?.size == before?.plus(1) })
            check("The mode goes on after the call", inMouseMode())
            AutotestCursor.release()
            waitUntilTableIdle()
            check("The hand stays clear of the called tiles", waitUntil(MOUSE_MODE_CAMERA_TICKS) { handIsClear(tableId) }, "${handCenterOnScreen(tableId)} -> ${mouseModeCamera.handTarget}")
            screenshot("pon-called")
        } finally {
            pon.timeoutHold.close()
            decisionTimeoutHolds -= pon.timeoutHold
        }
    }

    /** 自己的每一張立牌在畫面上顯示的高度，以牌的識別碼為鍵。 */
    private suspend fun AutotestContext.handHeights(tableId: Uuid): Map<Uuid, Double> {
        val tiles = currentMatchTiles(client, tableId)
        return ownPlayer(tableId)?.hand?.standingTiles.orEmpty().mapNotNull { tile -> tiles[tile.id]?.let { tile.id to shownCenter(it).y } }.toMap()
    }

    /**
     * 顯示得比原本高的立牌。
     *
     * @param tableId 牌桌。
     * @param resting 原本的高度，見 [handHeights]。
     * @return 牌面素材鍵。
     */
    private suspend fun AutotestContext.raisedTiles(tableId: Uuid, resting: Map<Uuid, Double>): List<String> {
        val heights = handHeights(tableId)
        val assets = GlobalContext.get().get<MinecraftTileAssetRegistry>()
        return ownPlayer(tableId)?.hand?.standingTiles.orEmpty()
            .filter { tile -> heights.getValue(tile.id) > resting.getValue(tile.id) + RAISED_HEIGHT }
            .map { it.tile.toAssetKey(assets) }
    }

    /**
     * 按 F1 隱藏介面後，看不見的按鈕不能點，再按一次恢復。
     *
     * @param button 按鈕中心的 GUI 座標。
     * @param unchanged 對局是否還沒有收到選擇。
     */
    private suspend fun AutotestContext.checkHiddenInterface(button: Pair<Int, Int>, unchanged: suspend () -> Boolean) {
        val options = client.options
        try {
            // 按住時會重複收到按鍵，只切換一次。
            repeat(KEY_REPEATS) { checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_F1, 0, 0) }
            checkNotNull(client.screen).keyReleased(GLFW.GLFW_KEY_F1, 0, 0)
            check("F1 hides the interface", options.hideGui && inMouseMode())
            screenshot("interface-hidden")
            AutotestMouse.click(client, button.first, button.second)
            waitTicks(NOTHING_HAPPENS_TICKS)
            check("A hidden button cannot be clicked", unchanged())
            checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_F1, 0, 0)
            checkNotNull(client.screen).keyReleased(GLFW.GLFW_KEY_F1, 0, 0)
            check("F1 shows the interface again", !options.hideGui)
        } finally {
            options.hideGui = false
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
        val target = mouseModeCamera.handTarget ?: return false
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
        if (!check("The mode is on before the teleport", mouseMode.isActive)) return
        val player = checkNotNull(client.player)
        val home = player.position()
        val yaw = Mth.wrapDegrees(player.yRot)
        val pitch = player.xRot
        try {
            teleport(home.x, home.y, home.z - TELEPORT_DISTANCE, yaw, pitch)
            check("Being teleported leaves the mode", waitUntil(MOUSE_MODE_TICKS) { !mouseMode.isActive && !mouseModeCamera.isAway && client.screen == null })
        } finally {
            withContext(NonCancellable) { teleport(home.x, home.y, home.z, yaw, pitch) }
        }
    }

    /**
     * 世界中的一點在畫面上的位置。
     *
     * @param point 世界座標。
     * @return GUI 座標。在畫面外時為 null。
     */
    private fun AutotestContext.screenPoint(point: Vec3): Pair<Int, Int>? {
        val window = client.window
        val (right, up) = mouseModeCamera.current?.screenPosition(point.x, point.y, point.z, window.width.toDouble() / window.height) ?: return null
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

    /** 擲骰結果揭示後過幾刻截圖，已經完整顯示。 */
    private const val DICE_SHOWN_TICKS = 15L

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_mouse_mode"

    /** 輪到本人出牌的情境。 */
    private const val DISCARD_SCENARIO = "mahjongcraft:riichi/debug/showcase_midgame"

    /** 上家打出的牌可以碰的情境。 */
    private const val PON_SCENARIO = "mahjongcraft:riichi/debug/before_pao_pon"

    /** 高度相差多少才算升起，單位是方塊。 */
    private const val RAISED_HEIGHT = 0.001

    /** 牌桌外空白處的水平位置，佔畫面寬度的比例。 */
    private const val BLANK_X = 0.3

    /** 牌桌外空白處的垂直位置，佔畫面高度的比例。 */
    private const val BLANK_Y = 0.02

    /** 編輯畫面配置時拖動多遠，單位是 GUI 像素。 */
    private const val DRAG_DISTANCE = 60.0

    /** 設定按鈕拖到離畫面左緣多遠。 */
    private const val SETTINGS_BUTTON_LEFT: Double = 20.0

    /** 設定面板的「+」按鈕中，俯視角度是第幾顆。 */
    private const val PITCH_STEP_BUTTON = 1

    /** 打出手牌中的第幾張，從 0 起算。 */
    private const val CHOSEN_TILE = 4

    /** 滾輪轉幾格。 */
    private const val ZOOM_NOTCHES = 3.0

    /** 確認點擊沒有作用時等多久。 */
    private const val NOTHING_HAPPENS_TICKS = 20

    /** 按住按鍵時重複送出幾次。 */
    private const val KEY_REPEATS = 4

    /** 游標移到按鈕上後，等多久才截圖。 */
    private const val POINTING_TICKS = 5

    /** 手牌的中間離要去的位置多近算停好。 */
    private const val HAND_SETTLED_DISTANCE = 0.02

    /** 拖曳手牌時越過幾張牌。 */
    private const val DRAGGED_COLUMNS = 4

    /** 傳送到多遠的地方。 */
    private const val TELEPORT_DISTANCE = 12.0
}
