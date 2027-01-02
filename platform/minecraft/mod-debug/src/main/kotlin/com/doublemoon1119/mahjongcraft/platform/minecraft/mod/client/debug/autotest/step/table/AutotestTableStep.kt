package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButtonShowing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.screenButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.usesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.handScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.standNorthOfTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.selectFirstHotbarSlot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo.ClientObjectInfo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTableOccupancyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.registeredBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.character.DebugSeatedParticipantAdapter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.commandTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.aiPlayerDisplayName
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.mojang.blaze3d.platform.InputConstants
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.uuid.Uuid

/**
 * 像玩家一樣開一場牌局。
 *
 * - 放下麻將桌後不等待就右鍵，確認剛放下的桌子也能打開房間畫面。
 * - 再右鍵打開房間畫面，經網路送出建立房間、加入三個 AI 與開始的操作。開局後入座玩家的房間畫面自動關閉，再等發牌演出結束。
 * - 只有一個 AI 時把房間改成三麻再改回來，看只適用三麻的策略何時列出，以及它何時被換掉並通知，見 [tourRuleBoundStrategy]。
 * - 開局前讓本人坐上凳子，看房間卡片上的人物仍以站姿畫出、只有頭跟著游標上下看，展開下拉選單時也跟著游標。
 * - 開局後的牌桌由之後的步驟沿用。
 * - 本機玩家不開自動操作，牌局停在等玩家操作，讓之後的步驟在同一局中進行。
 */
internal object AutotestTableStep : AutotestStep {
    override val id: String = AutotestStepIds.TABLE

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val position = stepTable.position
        val player = checkNotNull(client.player)
        if (!context.standNorthOfTable(distance = 2.5, pitch = 30f)) return
        player.selectFirstHotbarSlot()
        if (!context.clearInventory()) return
        if (!context.runCheckedCommand("give @s $TABLE_ITEM")) return
        val holding = context.waitUntil { BuiltInRegistries.ITEM.getKey(player.mainHandItem.item).toString() == TABLE_ITEM }
        if (!context.check("Holding a wooden table", holding)) return
        val below = position.below()
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(below).add(0.0, 0.5, 0.0), Direction.UP, below, false))
        // 放下後不等待就右鍵，伺服器通常在同一個 tick 處理兩者：桌子還沒等到延後的位置登記，也要能開啟房間畫面。
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false))
        val placed = context.waitUntil { BuiltInRegistries.BLOCK.getKey(client.level!!.getBlockState(position).block).toString() == TABLE_ITEM }
        if (!context.check("Placed a wooden table like a player", placed)) return
        val openedAtOnce = context.waitUntil { client.screen is RoomScreen }
        if (!context.check("Right-clicking the table right after placing it opens the room screen", openedAtOnce)) return
        client.setScreen(null)
        if (!context.clearInventory()) return
        if (!context.standNorthOfTable(distance = 4.5, pitch = 35f)) return
        context.screenshot("placed")

        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false))
        val opened = context.waitUntil { client.screen is RoomScreen }
        if (!context.check("Right-clicking the table opens the room screen", opened)) return
        // 兩張房間截圖都綁定這個畫面物件：它被關掉或換掉時截圖失敗，不會拍到別的畫面。
        val roomScreen = client.screen as? RoomScreen ?: error("The room screen closed before its table ID was read")
        val tableId = roomScreen.tableId
        stepTable.tableId = tableId
        context.screenshot("room-vacant", expectedScreen = roomScreen)

        val koin = GlobalContext.get()
        val json = koin.get<NetworkJson>()
        val states = koin.get<ClientMahjongStateStore>()
        val venueId = tableId.toString()
        MahjongChannels.roomAction.sendToServer(json, RoomActionDto.Create(venueId))
        if (!context.check("Created a room", context.waitUntil { states.roomSnapshot(tableId)?.isInRoom == true })) return
        if (!context.tourRuleBoundParticipant(tableId)) return
        for (index in 1..AI_COUNT) {
            MahjongChannels.roomAction.sendToServer(json, RoomActionDto.AddAi(venueId))
            val added = context.waitUntil { states.roomSnapshot(tableId)?.playerIds?.size == index + 1 }
            if (!context.check("Added AI player $index", added)) return
            if (index == 1 && !context.tourRuleBoundStrategy(tableId, roomScreen)) return
        }
        context.screenshot("room-full", expectedScreen = roomScreen)
        val roomInfo = checkNotNull(client.level).let { koin.get<ClientObjectInfo>().table(level = it, pos = position, state = it.getBlockState(position)) }
        val waiting = roomInfo.map { (it.contents as? TranslatableContents)?.key } == listOf(MinecraftRoomScreenKeys.LOBBY_SUMMARY, MinecraftRoomScreenKeys.LOBBY_WAITING)
        if (!context.check("The table tells its rule and that it is waiting", waiting, roomInfo.joinToString { it.string })) return
        if (!context.tourSeatedFigures(tableId, roomScreen)) return
        if (!context.tourRoomSettings()) return

        if (!context.check("The room screen is still open before starting", (client.screen as? RoomScreen)?.tableId == tableId)) return
        MahjongChannels.roomAction.sendToServer(json, RoomActionDto.Start(venueId))
        val started = context.waitUntil { states.tableOccupancy(tableId)?.kind == ClientTableOccupancyKind.GAME }
        if (!context.check("Started a game", started)) return
        if (!context.check("Starting the game closes the seated player's room screen", context.waitUntil { client.screen !is RoomScreen })) return
        if (!context.check("The deal finishes", context.ensureGameRunning())) return
        context.tableScreenshots("dealt")
        context.handScreenshot("dealt-hand")
    }

    /**
     * 入座參與者的加入資格與已排除玩家清單，在房間只有房主時進行。
     *
     * - 測試世界只有房主一位真人，踢出 AI 不會記進排除清單，所以在第二個座位放一張凳子，用 debug 指令讓一座盔甲座
     *   以入座參與者的身分坐上去加入房間，它要求只適用三麻的策略，先確認規則對資格的影響，見 [admitRuleBoundParticipant]。再以房主身分踢出它，它就和真人一樣記進排除清單。
     * - 從房間畫面按清單按鈕打開清單截圖，再關回房間畫面。
     * - 結束時（包括失敗）移除盔甲座與凳子，並以房主身分解除整份排除清單，之後的步驟看到的房間只有房主，與開始時相同。
     *
     * @param tableId 牌桌。
     * @return 清單正常開啟與關閉，而且房間回到只有房主、沒有排除記錄時為 true。
     */
    private suspend fun AutotestContext.tourRuleBoundParticipant(tableId: Uuid): Boolean {
        val koin = GlobalContext.get()
        val json = koin.get<NetworkJson>()
        val states = koin.get<ClientMahjongStateStore>()
        val venueId = tableId.toString()
        var stool: BlockPos? = null
        try {
            stool = onServer { server ->
                val seat = AutotestWorldServices.services(server).seatingSessionFactory.prepareTable(tableId)?.requests?.getOrNull(PARTICIPANT_SEAT)?.seat
                seat?.let { BlockPos(floor(it.x).toInt(), floor(it.y).toInt(), floor(it.z).toInt()) }
                    ?.also { position -> server.overworld().setBlockAndUpdate(position, registeredBlock(resourceId(MinecraftModMetadata.MOD_ID, STOOL_BLOCK)).defaultBlockState()) }
            }
            if (!check("A stool is placed at the participant's seat", stool != null)) return false
            val feedback = runCommand("mahjongcraft debug seated_participant rule_bound")
            val answered = waitUntil { feedback.answered }
            if (!check("A seated participant is created", answered && feedback.succeeded, feedback.failures.joinToString())) return false
            if (!admitRuleBoundParticipant(tableId)) return false
            val room = checkNotNull(states.roomSnapshot(tableId))
            val participant = room.playerIds.first { it != room.hostId }
            MahjongChannels.roomAction.sendToServer(json, RoomActionDto.Kick(venueId, participant.toString()))
            val excluded = waitUntil { states.roomSnapshot(tableId)?.excludedPlayerIds?.contains(participant) == true }
            if (!check("The kicked participant is excluded", excluded)) return false
            val pressed = waitUntil { pressButton(MinecraftRoomScreenKeys.EXCLUDED_PARTICIPANTS) || pressButton(MinecraftRoomScreenKeys.EXCLUDED_COUNT) }
            if (!check("The excluded players button is pressed", pressed)) return false
            if (!check("The excluded players list opens", waitForScreen("RoomExcludedParticipantsScreen"))) return false
            waitTicks(SCREEN_SETTLE_TICKS)
            screenshot("room-excluded")
            checkNotNull(client.screen).onClose()
            if (!check("The excluded players list returns to the room screen", waitUntil { client.screen is RoomScreen })) return false
        } finally {
            withContext(NonCancellable) {
                onServer { server ->
                    server.overworld().allEntities
                        .filter { it is ArmorStand && DebugSeatedParticipantAdapter.TAG in it.commandTags }
                        .forEach { it.discard() }
                    stool?.let { position -> server.overworld().setBlockAndUpdate(position, Blocks.AIR.defaultBlockState()) }
                }
                MahjongChannels.roomAction.sendToServer(json, RoomActionDto.AllowAllParticipants(venueId))
            }
        }
        val restored = waitUntil {
            val room = states.roomSnapshot(tableId)
            room?.playerIds?.size == 1 && room.excludedPlayerIds.isEmpty()
        }
        return check("The room is back to the host alone with no exclusions", restored)
    }

    /**
     * 要求只適用三麻的策略的參與者，只在房間是三麻時能加入，加入後房間換規則仍留在房間裡。
     *
     * - 參與者已入座、房間是原本的規則時，等伺服器掃描過幾次，它仍沒有加入。
     * - 房間改成三麻後它加入，並使用自己要求的策略。
     * - 房間改回原本的設定後，它改用規則的預設策略。再等伺服器掃描過幾次，它仍在房間裡。
     *
     * @param tableId 牌桌。
     * @return 每一步都成立時為 true。
     */
    private suspend fun AutotestContext.admitRuleBoundParticipant(tableId: Uuid): Boolean {
        val koin = GlobalContext.get()
        val states = koin.get<ClientMahjongStateStore>()
        val room = checkNotNull(states.roomSnapshot(tableId))
        if (!waitForParticipantScans()) return false
        if (!check("A participant whose strategy is for another rule stays out", states.roomSnapshot(tableId)?.playerIds?.size == 1)) return false

        if (!submitRoomSettings(room.gameConfig.copy(ruleConfig = ThreePlayerRiichiRuleConfig()))) return false
        if (!check("The participant joins once the rule fits", waitUntil { states.roomSnapshot(tableId)?.playerIds?.size == 2 })) return false
        val participant = checkNotNull(states.roomSnapshot(tableId)).playerIds.first { it != room.hostId }
        val requested = states.roomSnapshot(tableId)?.aiPlayerStrategyKeys?.get(participant)
        if (!check("The participant uses the strategy it asked for", requested == DebugScriptedAiStrategy.PULL_NORTH_FIRST_KEY, "strategy $requested")) return false

        if (!submitRoomSettings(room.gameConfig)) return false
        if (!check("The room returns to its settings with the participant", waitUntil { states.roomSnapshot(tableId)?.gameConfig == room.gameConfig })) return false
        val expected = koin.get<MahjongAiStrategyRegistry>().defaultKey
        val replaced = states.roomSnapshot(tableId)?.aiPlayerStrategyKeys?.get(participant)
        if (!check("The participant uses the default strategy", replaced == expected, "strategy $replaced")) return false
        if (!waitForParticipantScans()) return false
        return check("The participant stays after the rule change", states.roomSnapshot(tableId)?.playerIds?.contains(participant) == true)
    }

    /**
     * 等伺服器的入座掃描至少完整跑過兩次。
     *
     * @return 伺服器走過足夠的 tick 時為 true。
     */
    private suspend fun AutotestContext.waitForParticipantScans(): Boolean {
        val server = checkNotNull(client.singleplayerServer) { "No singleplayer server is running" }
        val until = server.tickCount + PARTICIPANT_SCAN_TICKS
        return check("The server scans the seats", waitUntil { server.tickCount >= until })
    }

    /**
     * 只適用三麻的策略只在三麻的房間能選，房間改成別的規則時換成預設策略，並在聊天欄通知。
     *
     * - 在房間只有一個 AI 時進行：指令補全與房間畫面的策略選單在原本的規則不列出這個策略，改成三麻後才列出，改回來後又不列出。
     * - 讓 AI 改用這個策略，再把房間改回原本的設定。規則以房主身分從正式的設定入口更換。
     *
     * @param tableId 牌桌。
     * @param roomScreen 開著的房間畫面。
     * @return AI 換回預設策略、聊天欄出現一則通知，而且房間回到原本的設定時為 true。
     */
    private suspend fun AutotestContext.tourRuleBoundStrategy(tableId: Uuid, roomScreen: RoomScreen): Boolean {
        val koin = GlobalContext.get()
        val states = koin.get<ClientMahjongStateStore>()
        val room = checkNotNull(states.roomSnapshot(tableId))
        val aiId = room.aiPlayerIds.single()
        val strategyKey = DebugScriptedAiStrategy.PULL_NORTH_FIRST_KEY
        val defaultKey = checkNotNull(room.aiPlayerStrategyKeys[aiId])
        val target = commandSuggestions(STRATEGY_COMMAND).firstOrNull()
        if (!check("The strategy command lists the AI", target != null)) return false
        if (!check("A strategy for another rule is not listed", commandSuggestions("$target ").let { it.isNotEmpty() && it.none { command -> strategyKey in command } })) return false
        if (!strategyMenuLists(roomScreen, current = defaultKey, strategyKey = strategyKey, expected = false)) return false

        if (!submitRoomSettings(room.gameConfig.copy(ruleConfig = ThreePlayerRiichiRuleConfig()))) return false
        if (!check("The room switches to three-player riichi", waitUntil { states.roomSnapshot(tableId)?.gameConfig?.ruleConfig is ThreePlayerRiichiRuleConfig })) return false
        if (!check("A strategy for the room's rule is listed", commandSuggestions("$target ").any { strategyKey in it })) return false
        if (!strategyMenuLists(roomScreen, current = defaultKey, strategyKey = strategyKey, expected = true)) return false
        MahjongChannels.roomAction.sendToServer(koin.get<NetworkJson>(), RoomActionDto.ChangeAiStrategy(tableId.toString(), aiId.toString(), strategyKey))
        if (!check("The AI uses the three-player strategy", waitUntil { states.roomSnapshot(tableId)?.aiPlayerStrategyKeys?.get(aiId) == strategyKey })) return false

        AutotestRuntime.clearChat()
        if (!submitRoomSettings(room.gameConfig)) return false
        if (!check("The room returns to its settings", waitUntil { states.roomSnapshot(tableId)?.gameConfig == room.gameConfig })) return false
        val replaced = states.roomSnapshot(tableId)?.aiPlayerStrategyKeys?.get(aiId)
        if (!check("The AI uses the default strategy again", replaced == defaultKey, "strategy $replaced")) return false
        val notified = waitUntil { replacementNotices().isNotEmpty() }
        if (!check("The chat tells once about the replaced strategy", notified && replacementNotices().size == 1, replacementNotices().joinToString { it.string })) return false
        val told = (replacementNotices().single().contents as TranslatableContents).args.map { (it as? Component)?.string ?: it.toString() }
        val ruleModuleId = koin.get<MahjongModuleRegistry>().getModule(room.gameConfig.ruleConfig).id
        val ruleName = koin.get<RuleModuleDisplayNameRegistry>().find(ruleModuleId)?.let(Component::translatable)?.string ?: ruleModuleId
        val aiName = aiPlayerDisplayName(aiId, room.aiPlayerIds, emptyMap())
        val expected = listOf(aiName, strategyName(strategyKey), ruleName, strategyName(defaultKey))
        if (!check("The notice names the AI, both strategies and the rule", told == expected, "told $told, expected $expected")) return false
        return strategyMenuLists(roomScreen, current = defaultKey, strategyKey = strategyKey, expected = false)
    }

    /**
     * 展開房間畫面上唯一一個 AI 的策略選單，看它有沒有列出 [strategyKey]，再收合。
     *
     * 房間剛更新時畫面可能還沒重建，重建會收合選單，所以收合時重新展開再看。
     *
     * @param roomScreen 開著的房間畫面。
     * @param current AI 目前的策略，它的名稱就是選單按鈕上的文字。
     * @param strategyKey 要找的策略。
     * @param expected 應該列出時為 true。
     * @return 選單的內容符合預期並已收合時為 true。
     */
    private suspend fun AutotestContext.strategyMenuLists(
        roomScreen: RoomScreen,
        current: String,
        strategyKey: String,
        expected: Boolean,
    ): Boolean {
        val name = strategyName(strategyKey)
        val selector = strategyName(current)
        val listed = waitUntil {
            if (!roomScreen.isDropdownOpen) pressButtonShowing(selector)
            val labels = roomScreen.dropdownLabels.map { it.string }
            selector in labels && (name in labels) == expected
        }
        val menu = roomScreen.dropdownLabels.joinToString { it.string }
        if (roomScreen.isDropdownOpen) pressButtonShowing(selector)
        return check("The strategy menu ${if (expected) "lists" else "does not list"} the strategy", listed, "menu: $menu")
    }

    /**
     * 策略顯示給玩家的名稱。
     *
     * @param strategyKey 策略識別碼。
     * @return 登記的名稱。沒有登記時為識別碼本身。
     */
    private fun strategyName(strategyKey: String): String = GlobalContext.get().get<AiStrategyDisplayNameRegistry>().find(strategyKey)?.let(Component::translatable)?.string ?: strategyKey

    /**
     * 以房主身分送出房間設定，走和房間畫面相同的檢查與通知。
     *
     * @param config 新的設定。
     * @return 送出的工作結束時為 true。
     */
    private suspend fun AutotestContext.submitRoomSettings(config: GameConfig): Boolean {
        val playerId = checkNotNull(client.player).uuid
        val job = onServer { server -> AutotestWorldServices.services(server).roomService.updateConfig(checkNotNull(server.playerList.getPlayer(playerId)), config) }
        return awaitJob("The room settings request finishes", job)
    }

    /** @return 聊天欄收到的「策略已更換」通知。 */
    private fun replacementNotices(): List<Component> = AutotestRuntime.peekChat().filter { (it.contents as? TranslatableContents)?.key == MinecraftMessageKeys.AI_STRATEGY_REPLACED }

    /**
     * 本人坐在凳子上時查看房間卡片上的人物。
     *
     * - 在本人的座位放一張凳子讓本人坐上去，確認本人在世界中是坐著的。
     * - 游標分別放在畫面上方與下方截圖：人物應以站姿畫出、腳底在基線上，只有頭抬起或低下。
     * - 展開 AI 的策略選單後把游標放在畫面右下截圖：人物應看向游標，不是看向畫面左上角。
     * - 結束時（包括失敗）收起選單、放開游標、讓本人起身並移除凳子。
     *
     * @param tableId 牌桌。
     * @param roomScreen 開著的房間畫面。
     * @return 每一步都成立，而且本人回到沒有坐著的狀態時為 true。
     */
    private suspend fun AutotestContext.tourSeatedFigures(tableId: Uuid, roomScreen: RoomScreen): Boolean {
        val player = checkNotNull(client.player)
        var stool: BlockPos? = null
        try {
            stool = onServer { server ->
                val services = AutotestWorldServices.services(server)
                val seat = services.seatingSessionFactory.prepareTable(tableId)?.requests?.getOrNull(HOST_SEAT)?.seat ?: return@onServer null
                val position = BlockPos(floor(seat.x).toInt(), floor(seat.y).toInt(), floor(seat.z).toInt())
                val level = server.overworld()
                level.setBlockAndUpdate(position, registeredBlock(resourceId(MinecraftModMetadata.MOD_ID, STOOL_BLOCK)).defaultBlockState())
                val serverPlayer = checkNotNull(server.playerList.getPlayer(player.uuid))
                position.takeIf { services.stoolSeatService.sit(level, it, serverPlayer) }
            }
            if (!check("The local player sits on a stool at the host's seat", stool != null)) return false
            if (!check("The client sees the local player seated", waitUntil { player.isPassenger })) return false
            if (!check("The room screen stays open while seated", client.screen === roomScreen)) return false
            AutotestCursor.placeAt(client, guiX = roomScreen.width / 2, guiY = CURSOR_MARGIN)
            screenshot("room-seated-look-up", expectedScreen = roomScreen)
            AutotestCursor.placeAt(client, guiX = roomScreen.width / 2, guiY = roomScreen.height - CURSOR_MARGIN)
            screenshot("room-seated-look-down", expectedScreen = roomScreen)
            val room = GlobalContext.get().get<ClientMahjongStateStore>().roomSnapshot(tableId)
            val strategyName = room?.aiPlayerIds?.firstOrNull()?.let(room.aiPlayerStrategyKeys::get)?.let(GlobalContext.get().get<AiStrategyDisplayNameRegistry>()::find)
            if (!check("The first AI has a strategy with a display name", strategyName != null) || strategyName == null) return false
            if (!check("The AI strategy selector is pressed", pressButton(strategyName))) return false
            if (!check("The AI strategy list opens", roomScreen.isDropdownOpen)) return false
            AutotestCursor.placeAt(client, guiX = roomScreen.width - CURSOR_MARGIN, guiY = roomScreen.height - CURSOR_MARGIN)
            screenshot("room-dropdown-look", expectedScreen = roomScreen)
            pressButton(strategyName)
            return check("The AI strategy list closes", !roomScreen.isDropdownOpen)
        } finally {
            AutotestCursor.release()
            withContext(NonCancellable) {
                onServer { server ->
                    server.playerList.getPlayer(player.uuid)?.stopRiding()
                    stool?.let { position -> server.overworld().setBlockAndUpdate(position, Blocks.AIR.defaultBlockState()) }
                }
                check("The local player stands up after the seated figures", waitUntil { !player.isPassenger })
            }
        }
    }

    /**
     * 逐一查看房間的設定頁。
     *
     * - 從房間畫面打開設定頁，按規則名稱旁的「?」打開規則目錄再返回。
     * - 接著依序切換每個分類分頁截圖，最後回到成員頁。
     * - 只切換分頁與開啟子畫面，不改動任何設定。
     *
     * @return 全部畫面都正常切換時為 true。
     */
    private suspend fun AutotestContext.tourRoomSettings(): Boolean {
        if (!check("The room settings button is pressed", pressButton(MinecraftRoomScreenKeys.PAGE_SETTINGS))) return false
        if (!check("The room settings page shows its categories", waitUntil { tabs().isNotEmpty() })) return false
        if (!check("The rule catalogue button is pressed", pressButtonShowing(RULE_CATALOGUE_LABEL))) return false
        if (!check("The rule catalogue opens from the room settings", waitForScreen("RuleCatalogueScreen"))) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("room-rule-catalogue")
        checkNotNull(client.screen).onClose()
        if (!check("The rule catalogue returns to the room settings", waitUntil { client.screen is RoomScreen && tabs().isNotEmpty() })) return false
        for (index in tabs().indices) {
            // 設定頁打開時已經選在第一個分類；之後每切換一次分頁都會重建畫面上的元件，舊的分頁按鈕消失代表新的分頁已經畫好。
            if (index > 0) {
                val tab = tabs()[index]
                tab.pressNow()
                if (!check("Room settings category ${index + 1} opens", waitUntil { tab !in screenButtons() })) return false
            }
            waitTicks(SCREEN_SETTLE_TICKS)
            screenshot("room-settings-${index + 1}")
        }
        if (!tourMultiChoice()) return false
        checkNotNull(client.screen).onClose()
        return check("The room settings return to the member page", waitUntil { client.screen is RoomScreen && tabs().isEmpty() })
    }

    /**
     * 查看多選設定畫面。
     *
     * - 在設定頁把規則改選成有多選設定的規則，打開多選畫面截圖後取消，再以「復原」放棄改選，回到原本的規則。
     * - 改選規則只改變設定頁的草稿，沒有按套用就不會送到伺服器，房間的規則全程不變。
     * - 沒有任何規則提供多選設定時（例如沒有載入範例擴充），記錄略過並視為通過。
     *
     * @return 全部畫面都正常切換，或沒有規則可以測試時為 true。
     */
    private suspend fun AutotestContext.tourMultiChoice(): Boolean {
        val koin = GlobalContext.get()
        val presentations = koin.get<GameConfigPresentationRegistry>()
        val ruleNames = koin.get<RuleModuleDisplayNameRegistry>()
        // 與設定頁的規則選單相同的選項順序。
        val candidates = presentations.ruleModuleIds.mapNotNull(presentations::find)
        val nameKeys = candidates.mapNotNull { ruleNames.find(it.ruleModuleId) }.toSet()
        val selector = screenButtons().firstOrNull { button -> nameKeys.any { button.message.usesKey(it) } }
        if (!check("The room settings show the rule selector", selector != null)) return false
        val currentKey = nameKeys.first { checkNotNull(selector).message.usesKey(it) }
        val targetIndex = candidates.indexOfFirst { candidate ->
            candidate.selectable &&
                ruleNames.find(candidate.ruleModuleId) != currentKey &&
                candidate.fields.any { it.editor is GameConfigEditorSpec.MultiChoice }
        }
        if (targetIndex < 0) return check("No rule offers a multi-choice setting, so the multi-choice screen is skipped", true)
        val targetKey = checkNotNull(ruleNames.find(candidates[targetIndex].ruleModuleId))

        // 與玩家用鍵盤操作相同：打開規則選單，從目前的規則移到目標規則再按 Enter。
        checkNotNull(selector).pressNow()
        val currentIndex = candidates.indexOfFirst { ruleNames.find(it.ruleModuleId) == currentKey }
        val screen = checkNotNull(client.screen)
        val key = if (targetIndex > currentIndex) InputConstants.KEY_DOWN else InputConstants.KEY_UP
        repeat(abs(targetIndex - currentIndex)) { screen.pressKey(key, 0, 0) }
        screen.pressKey(InputConstants.KEY_RETURN, 0, 0)
        val switched = waitUntil { screenButtons().any { it.message.usesKey(targetKey) } }
        if (!check("The settings page switches to a rule with a multi-choice setting", switched)) return false

        // 改選規則後顯示第一個分類；多選欄位不在這個分類時依序切換分頁直到出現。
        for (tab in tabs()) {
            if (screenButtons().any { it.message.usesKey(MinecraftRoomScreenKeys.SELECTED_COUNT) }) break
            tab.pressNow()
            waitUntil { tab !in screenButtons() }
        }
        if (!check("The multi-choice setting button is pressed", pressButton(MinecraftRoomScreenKeys.SELECTED_COUNT))) return false
        if (!check("The multi-choice screen opens", waitForScreen("MultiChoiceScreen"))) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("room-multi-choice")
        checkNotNull(client.screen).onClose()
        if (!check("Cancelling the multi-choice screen returns to the room settings", waitUntil { client.screen is RoomScreen && tabs().isNotEmpty() })) return false

        if (!check("The undo button is pressed", pressButton(MinecraftRoomScreenKeys.UNDO))) return false
        val restored = waitUntil { screenButtons().any { it.message.usesKey(currentKey) } }
        return check("Undo returns the settings page to the room's rule", restored)
    }

    /**
     * 目前畫面中的分類分頁。
     *
     * @return 依畫面順序排列的分頁按鈕。
     */
    private fun AutotestContext.tabs(): List<AbstractButton> = screenButtons().filter { it.javaClass.simpleName == "TabWidget" }

    /** 房間設定頁規則名稱旁開啟規則目錄的按鈕文字。 */
    private const val RULE_CATALOGUE_LABEL = "?"

    /** 更換 AI 策略的指令，到目標 AI 之前為止。 */
    private const val STRATEGY_COMMAND: String = "mahjongcraft room ai strategy "

    /** 加入的 AI 數量。 */
    private const val AI_COUNT = 3

    /** 本人坐下查看房間卡片人物時坐的座位。 */
    private const val HOST_SEAT = 0

    /** 指定游標位置時與畫面邊緣的距離。 */
    private const val CURSOR_MARGIN = 8

    /** 已排除玩家清單截圖時，入座參與者坐的座位。 */
    private const val PARTICIPANT_SEAT = 1

    /** 確認入座參與者的資格時等待的伺服器 tick 數。伺服器每 20 tick 掃描一次，這段時間內至少完整掃描兩次。 */
    private const val PARTICIPANT_SCAN_TICKS = 60

    /** 入座參與者坐的凳子。 */
    private const val STOOL_BLOCK = "wooden_mahjong_stool"

    /** 放下的麻將桌物品。 */
    private const val TABLE_ITEM = "${MinecraftModMetadata.MOD_ID}:wooden_mahjong_table"
}
