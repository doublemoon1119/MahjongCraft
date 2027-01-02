package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraOrbit
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.figure.FigureOpacity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.areSeparate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.withSmallInterface
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_PAUSE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.botRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enterMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.inMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.leaveMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.loadBotScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCameraSettled
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.openBotRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.startBotMatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.transparentHandTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.releaseKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MouseModeDealInTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.releaseMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.mojang.blaze3d.platform.InputConstants
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式的旁觀：機器人在另一張牌桌對局，本機玩家沒有對局，站在旁邊以按鍵進入。
 *
 * - 方向鍵與點資訊框都可以換到另一家的方向。
 * - 只能看，點牌桌不會離開。看得到牌面時，正在看的那一家的手牌移到鏡頭前面，換方向後換成另一家的。
 * - 開啟設定後，其他人的手牌攤開平放。按住右鍵拖曳可以轉動鏡頭，擋住牌桌的人變成半透明，按方向鍵後回到正對著一家。
 * - 透明牌的牌面投影在桌面上，正在看的那一家除外，轉動鏡頭後四家都有。
 * - 各家的資訊列出聽的牌，會放銃的手牌染成紅色，都可以在設定中關閉。
 * - 對局結束後自動離開。
 */
internal object AutotestMouseModeSpectateStep : AutotestStep {
    override val id: String = "mouse-mode-spectate"

    override suspend fun run(context: AutotestContext) {
        val ownTable = stepTable.tableId
        if (ownTable != null && !context.check("The player has no match before the step", context.endMatch(ownTable))) return
        val table = AutotestServerTable(rule = RiichiRuleModuleIds.RIICHI, botName = BOT_NAME, position = TABLE_POSITION, seedNumbers = listOf(1))
        val bot = context.onServer { server -> AutotestBotPlayer.join(server, BOT_NAME) }
        try {
            val tableId = context.onServer { table.place(bot) }
            if (!context.check("The bot places a table", tableId != null) || tableId == null) return
            if (!context.check("The table location is registered", context.waitUntil { AutotestWorldServices.services().tableLocationRegistry.get(tableId) != null })) return
            if (!context.openBotRoom(table, bot, tableId)) return
            // 情境需要牌牆，透明牌的玩法沒有牌牆，所以直接寫入兩者都有的設定。
            val settings = checkNotNull(botRoom(tableId)).gameConfig.copy(ruleConfig = RiichiRuleConfig(transparentTiles = true))
            if (!context.applyRoomSettings(tableId, settings, "The bot's room plays with transparent tiles", operatorId = bot.uuid.toKotlinUuid())) return
            val matchId = context.startBotMatch(table, bot, tableId) ?: return
            if (!context.teleport(x = TABLE_POSITION.x + 0.5, y = TABLE_POSITION.y.toDouble(), z = TABLE_POSITION.z + STANDING_DISTANCE, yaw = -180f, pitch = 30f)) return
            val synced = context.awaitWhileMatchAt("The match reaches the spectator", tableId, matchId) {
                // 桌面中央的面板在發完牌後出現，這時才能進入。
                GlobalContext.get().get<ClientMahjongStateStore>().allowsSpectating(tableId) &&
                    context.client.level?.entitiesForRendering()?.any { it is MahjongTableStatusEntity && it.managedTableId == tableId } == true
            }
            if (!synced) return
            if (!context.check("The opening presentation finishes", context.waitUntilIdle(tableId))) return
            // 機器人聽一萬到九萬，兩家聽二、五、八萬，另一家聽一、四筒但是振聽。
            if (!context.loadBotScenario(bot, SCENARIO_ID)) return
            // 輪到機器人打牌。加速時思考時間很快用完，不暫停的話對局會在檢查完之前打完。
            AutotestWorldServices.debug().decisionTimeoutHold.open(tableId).use {
                if (!context.check("The scenario presentation finishes", context.waitUntilIdle(tableId))) return
                // 載入情境會換成新的一場。
                val scenarioMatchId = context.onServer { server -> AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId]?.matchId }
                if (!context.check("The scenario match is at the table", scenarioMatchId != null) || scenarioMatchId == null) return
                context.watch(tableId, scenarioMatchId, botId = bot.uuid.toKotlinUuid())
            }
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
     * @param matchId 正在旁觀的對局。
     * @param botId 聽牌的機器人。
     */
    private suspend fun AutotestContext.watch(tableId: Uuid, matchId: Uuid, botId: Uuid) {
        if (!enterMouseMode("spectated table")) return
        check("The mode only watches", mouseMode.isSpectating)
        check("The watched hand moves to the camera", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
        val others = client.level?.entitiesForRendering()?.toList().orEmpty().filter { it is Player && it !== client.player }
        check("The watched player does not block the camera", others.isNotEmpty() && waitUntil(MOUSE_MODE_CAMERA_TICKS) { others.all(MouseModeHook::hides) }, "${others.map { it.position() }}")
        check("Every hand except the watched one is projected on the table", waitUntil(MOUSE_MODE_CAMERA_TICKS) { projectsAllButWatched(tableId) }, "${unprojectedHands(tableId)}")
        val firstUnprojected = unprojectedHands(tableId)
        checkWaits(tableId, matchId, botId)
        screenshot("watching")
        checkSmallPanels("watching")
        checkSettingsList()

        val first = mouseModeCamera.target
        checkNotNull(client.screen).pressKey(InputConstants.KEY_RIGHT, 0, 0)
        check("The arrow key looks from the next seat", waitUntil(MOUSE_MODE_TICKS) { mouseModeCamera.target != first })
        val turned = mouseModeCamera.target
        // 按住時會重複收到按鍵，只轉一次。
        repeat(KEY_REPEATS) { checkNotNull(client.screen).pressKey(InputConstants.KEY_RIGHT, 0, 0) }
        waitTicks(MOUSE_MODE_PAUSE_TICKS)
        check("Holding the arrow key turns only once", mouseModeCamera.target == turned)
        checkNotNull(client.screen).releaseKey(InputConstants.KEY_RIGHT, 0, 0)
        check("The camera settles at the next seat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
        check("The player on the side is shown", waitUntil(MOUSE_MODE_CAMERA_TICKS) { others.all { MouseModeHook.opacity(it) == 1f } })
        check("The next seat keeps the waits and the marked tiles", shownWaits(tableId, botId) > 0 && markedTiles(tableId) > 0)
        val nextUnprojected = unprojectedHands(tableId)
        check("The next hand is the one that is not projected", projectsAllButWatched(tableId) && nextUnprojected != firstUnprojected, "$firstUnprojected, now $nextUnprojected")
        screenshot("next-seat")
        checkSmallPanels("next-seat")

        checkLaidHands(tableId)
        checkTurning(tableId)

        val second = mouseModeCamera.target
        // 點正在看的那一家不會移動鏡頭，所以點右邊那一家。
        val right = GlobalContext.get().get<MouseModeInfoRenderer>().shownAreas(client.window.guiScaledWidth, client.window.guiScaledHeight)[MouseModeHudElement.PLAYER_RIGHT]
        if (!check("The player on the right is listed", right != null) || right == null) return
        AutotestMouse.click(client, (right.left() + right.right()) / 2, (right.top() + right.bottom()) / 2)
        check("Clicking a player looks from that seat", waitUntil(MOUSE_MODE_TICKS) { mouseModeCamera.target != second })
        check("The camera settles at the clicked seat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCameraSettled() })

        AutotestMouse.click(client, client.window.guiScaledWidth / 2, client.window.guiScaledHeight / 2)
        waitTicks(MOUSE_MODE_PAUSE_TICKS)
        check("Clicking the table does not leave the mode", inMouseMode())

        if (!endMatch(tableId)) return
        check("The end of the match leaves the mode", waitUntil { !mouseMode.isActive && client.screen == null })
        check("The camera returns to the player", waitUntil(MOUSE_MODE_CAMERA_TICKS) { !mouseModeCamera.isAway })
    }

    /**
     * 可用的空間很小時，本局資訊與列出聽的牌的四家資訊都畫出來，彼此不重疊。
     *
     * @param name 截圖名稱的結尾。
     */
    private suspend fun AutotestContext.checkSmallPanels(name: String) {
        /** 目前顯示的各個資訊的範圍。 */
        fun shown(): List<ScreenRectangle> = GlobalContext.get().get<MouseModeInfoRenderer>().shownAreas(client.window.guiScaledWidth, client.window.guiScaledHeight).values.toList()
        val full = shown()
        val areas = withSmallInterface {
            waitTicks(MOUSE_MODE_PAUSE_TICKS)
            screenshot("small-$name")
            shown()
        }
        check("The panels of the small $name view are smaller", areas.maxOfOrNull { it.width() }.let { it != null && it < full.maxOf(ScreenRectangle::width) }, "$areas, was $full")
        check("The panels of the small $name view do not overlap", areas.size == SEAT_COUNT + 1 && areas.areSeparate(), "$areas")
    }

    /**
     * 只有聽牌的那一家列出聽的牌，別家手上的萬子都標示會放銃。關閉設定後兩者都不顯示。
     *
     * @param tableId 機器人的牌桌。
     * @param matchId 正在旁觀的對局。
     * @param botId 聽牌的機器人。
     */
    private suspend fun AutotestContext.checkWaits(tableId: Uuid, matchId: Uuid, botId: Uuid) {
        val config = configStore.current
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        if (!awaitWhileMatchAt("The waits reach the spectator", tableId, matchId) { store.spectatorHandAnalysis(tableId)?.readiness?.size == SEAT_COUNT }) return
        check("The waiting player lists every wait", shownWaits(tableId, botId) == WAIT_COUNT, "${shownWaits(tableId, botId)} waits")
        // 振聽的那一家不能榮和，所以筒子都不危險。
        val dangerous = store.gameSnapshot(tableId)?.players.orEmpty().flatMap { player ->
            player.hand.standingTiles.filter { tile ->
                val face = tile.face?.tile as? Tile.Numeric
                face?.suit == Tile.Suit.Character && (player.id != botId || face.value in OPPONENT_WAITS)
            }
        }.mapTo(mutableSetOf()) { it.id }
        val marked = store.spectatorHandAnalysis(tableId)?.dealInTileIds
        check("Exactly the tiles that can be won on are marked", dangerous.isNotEmpty() && marked == dangerous, "expected $dangerous, marked $marked")
        check("Every dangerous tile is drawn as marked", markedTiles(tableId) == dangerous.size, "${markedTiles(tableId)} of ${dangerous.size}")
        try {
            configStore.save(config.copy(mouseMode = config.mouseMode.copy(waitsEnabled = false, dealInTilesEnabled = false)))
            check("Turning the settings off hides the waits and the marks", shownWaits(tableId, botId) == 0 && markedTiles(tableId) == 0)
            waitTicks(MOUSE_MODE_PAUSE_TICKS)
            screenshot("waits-off")
        } finally {
            configStore.save(config)
        }
    }

    /** 一家的資訊中列出幾種聽的牌。 */
    private fun shownWaits(tableId: Uuid, playerId: Uuid): Int = GlobalContext.get().get<MouseModeInfoRenderer>().waitsOf(tableId, playerId)?.analysis?.waitingTiles.orEmpty().size

    /**
     * 透明牌沒有投影在桌面上的各家。
     *
     * @param tableId 機器人的牌桌。
     * @return 沒有投影的玩家。有一家沒有透明牌或只投影了一部分時為 null。
     */
    private fun unprojectedHands(tableId: Uuid): Set<Uuid>? {
        val projected = GlobalContext.get().get<ClientHandTileLayoutController>().projectedFaces.mapTo(mutableSetOf()) { it.tileId }
        val hands = transparentHandTiles(tableId)
        val none = hands.filterValues { tiles -> tiles.none { it in projected } }.keys
        return none.takeIf { hands.size == SEAT_COUNT && hands.all { (id, tiles) -> tiles.isNotEmpty() && (id in none || projected.containsAll(tiles)) } }
    }

    /** 是否只有正在看的那一家的手牌沒有投影。 */
    private fun projectsAllButWatched(tableId: Uuid): Boolean {
        val watched = GlobalContext.get().get<ClientHandTileLayoutController>().watchedHand()?.second ?: return false
        return unprojectedHands(tableId) == setOf(watched)
    }

    /** 這張牌桌有幾張手牌染成紅色。 */
    private fun AutotestContext.markedTiles(tableId: Uuid): Int {
        val markers = GlobalContext.get().get<MouseModeDealInTiles>()
        return client.level?.entitiesForRendering()?.count { it is MahjongTileEntity && it.managedTableId == tableId && markers.marks(it) } ?: 0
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
            waitsEnabled = true,
            dealInTilesEnabled = true,
            discardStyle = MouseModeDiscardStyle.SINGLE_CLICK,
        )
        try {
            configStore.save(config.copy(mouseMode = onlyLaidHandsOff))
            AutotestMouse.click(client, opener.first, opener.second)
            check("The settings list opens while watching", waitUntil(MOUSE_MODE_TICKS) { shown(Component.translatable(MinecraftMouseModeKeys.MORE_SETTINGS)) })
            check("The settings list shows the options for watching", shown(Component.translatable(MinecraftClientConfigScreenKeys.DISABLED)))
            check("The settings list leaves out the options for playing", !shown(Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE_SINGLE)))
            screenshot("settings")
            checkNotNull(client.screen).pressKey(InputConstants.KEY_ESCAPE, 0, 0)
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
            checkNotNull(client.screen).pressKey(InputConstants.KEY_RIGHT, 0, 0)
            checkNotNull(client.screen).releaseKey(InputConstants.KEY_RIGHT, 0, 0)
            check("The camera turns to another seat", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.target != before && mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
            check("Only the watched hand stands", waitUntil(MOUSE_MODE_CAMERA_TICKS) { flatHands(tableId) == SEAT_COUNT - 1 }, "${flatHands(tableId)} hands")
            drag(right = TURN_PIXELS, down = 0.0)
            check("Every hand lies flat while the camera is turned", waitUntil(MOUSE_MODE_CAMERA_TICKS) { flatHands(tableId) == SEAT_COUNT && mouseModeCameraSettled() }, "${flatHands(tableId)} hands")
            screenshot("laid-hands-turned")
            checkNotNull(client.screen).pressKey(InputConstants.KEY_RIGHT, 0, 0)
            checkNotNull(client.screen).releaseKey(InputConstants.KEY_RIGHT, 0, 0)
        } finally {
            configStore.save(config)
        }
        check("Turning the setting off stands every hand up", waitUntil(MOUSE_MODE_CAMERA_TICKS) { flatHands(tableId) == 0 }, "${flatHands(tableId)} hands")
    }

    /**
     * 按住右鍵拖曳轉動鏡頭，手牌回到桌上。按方向鍵後回到正對著一家。
     *
     * @param tableId 機器人的牌桌。
     */
    private suspend fun AutotestContext.checkTurning(tableId: Uuid) {
        check("A hand is at the camera before turning", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget != null && mouseModeCameraSettled() })
        drag(right = TURN_PIXELS, down = -LOW_PIXELS)
        check("Turning the camera puts the hand back on the table", waitUntil(MOUSE_MODE_CAMERA_TICKS) { mouseModeCamera.handTarget == null && mouseModeCamera.handProgress <= 0.0 && mouseModeCameraSettled() })
        check("The camera looks almost level", mouseModeCamera.target?.pose?.pitch == TableCameraOrbit.PITCH_RANGE.start, "${mouseModeCamera.target?.pose}")
        check("Every hand is projected while the camera is turned", waitUntil(MOUSE_MODE_CAMERA_TICKS) { unprojectedHands(tableId)?.isEmpty() == true }, "${unprojectedHands(tableId)}")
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
        waitTicks(MOUSE_MODE_PAUSE_TICKS)
        screenshot("turned-middle")
        checkNotNull(client.screen).pressKey(InputConstants.KEY_LEFT, 0, 0)
        checkNotNull(client.screen).releaseKey(InputConstants.KEY_LEFT, 0, 0)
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
        screen.pressMouseButton(x, y, InputConstants.MOUSE_BUTTON_RIGHT)
        screen.mouseMoved(x + right, y + down)
        screen.releaseMouseButton(x + right, y + down, InputConstants.MOUSE_BUTTON_RIGHT)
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

    /** 機器人聽九種牌、其他三家已經立直的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/before_suucha_riichi"

    /** 機器人聽幾種牌。 */
    private const val WAIT_COUNT = 9

    /** 其他家能榮和的萬子數字。 */
    private val OPPONENT_WAITS = setOf(2, 5, 8)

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
