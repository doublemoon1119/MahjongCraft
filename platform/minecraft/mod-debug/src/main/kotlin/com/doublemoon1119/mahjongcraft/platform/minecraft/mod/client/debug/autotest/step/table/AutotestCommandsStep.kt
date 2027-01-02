package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.arguments
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.hasKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchReturn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.inMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.leaveMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.chatScreenWith
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.commandFeedbackCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 房主與管理員以指令操作牌桌，玩家以指令開啟畫面與切換本機開關。
 *
 * - 房間排除兩位沒有上線過的玩家後，`room allow` 先解除指定的一位，再以 `all` 解除剩下的，結果都印在聊天中。
 * - 房主以 `room config` 換玩法、修改設定並重設；不接受的值與目前不能修改的設定不會套用，聊天寫出原因。
 * - 對局進行中，`table list` 列出這張牌桌的座標，補全也列得出來；`table abort` 中止這一場，玩家回到房間，聊天註明由管理員中止。
 * - 主題與 HUD 位置編輯器的指令直接開啟對應的畫面；標籤開關的 `on` 與 `off` 設成指定狀態，重複設定時說明沒有改變。
 * - `config show` 列出每個分類；`config set` 修改、說明一項用戶端設定，不接受的值不會套用。
 * - 沒有對局時 `mouse_mode on` 在聊天說明原因；對局中從聊天畫面執行時進入滑鼠模式，`off` 離開。
 */
internal object AutotestCommandsStep : AutotestStep {
    override val id: String = "commands"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = stepTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        val freed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the room commands")
        if (!context.check("The table is a room before the step", freed)) return
        try {
            context.allowExcludedPlayers(tableId)
        } finally {
            withContext(NonCancellable) { exclude(tableId, emptySet()) }
        }
        val original = checkNotNull(AutotestWorldServices.services().roomRepository.getRoom(tableId))
        try {
            context.changeRoomConfig(tableId)
        } finally {
            withContext(NonCancellable) {
                AutotestWorldServices.services().roomRepository.update(tableId) { room -> room?.let { original } to Unit }
            }
        }
        context.openScreens()
        context.switchTileLabels()
        context.changeClientConfig()
        context.refuseMouseMode()
        if (!context.check("A game is ready for the administration commands", context.ensureGameRunning())) return
        // 測試世界平常關閉指令回饋，這裡要檢查管理指令印在聊天中的回覆。
        if (!context.runCheckedCommand(commandFeedbackCommand(shown = true))) return
        try {
            context.holdLocalTurn()?.use {
                context.switchMouseMode()
                context.listAndAbort(tableId)
            }
        } finally {
            withContext(NonCancellable) { context.runCommand(commandFeedbackCommand(shown = false)) }
        }
    }

    /**
     * 先解除一位、再解除全部排除。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.allowExcludedPlayers(tableId: Uuid) {
        exclude(tableId, setOf(FIRST_PLAYER, SECOND_PLAYER))
        AutotestRuntime.clearChat()
        val suggested = commandSuggestions("mahjongcraft room allow ")
        check("The excluded players are suggested", listOf(FIRST_PLAYER, SECOND_PLAYER).all { "mahjongcraft room allow $it" in suggested }, suggested.toString())

        runCommand("mahjongcraft room allow $FIRST_PLAYER")
        check("One player is allowed back", waitUntil { excluded(tableId) == setOf(SECOND_PLAYER) }, excluded(tableId).toString())
        check("The chat names the allowed player", waitForMessage(MinecraftMessageKeys.REJOIN_ALLOWED))

        runCommand("mahjongcraft room allow all")
        check("Everyone is allowed back", waitUntil { excluded(tableId).isEmpty() }, excluded(tableId).toString())
        check("The chat confirms that everyone is allowed", waitForMessage(MinecraftMessageKeys.REJOIN_ALLOWED_FOR_ALL))
    }

    /**
     * 以日麻的設定檢查補全、修改、拒絕、連續送出的指令與重設。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.changeRoomConfig(tableId: Uuid) {
        writeConfig(tableId, GameConfig(RiichiRuleConfig()))
        val rules = commandSuggestions("mahjongcraft room config rule ")
        check("The rules are suggested", "mahjongcraft room config rule sichuan" in rules, rules.toString())
        val lengths = commandSuggestions("mahjongcraft room config set game_length ")
        check("The options of a setting are suggested", "mahjongcraft room config set game_length east" in lengths, lengths.toString())

        AutotestRuntime.clearChat()
        runCommand("mahjongcraft room config set red_dora_count 7")
        check("An unknown option is explained", waitForMessage(MinecraftMessageKeys.ROOM_CONFIG_VALUE_NOT_ACCEPTED))
        check("An unknown option changes nothing", riichi(tableId) == RiichiRuleConfig(), riichi(tableId).toString())
        runCommand("mahjongcraft room config set game_length")
        check("A setting without a value is described", waitForMessage(MinecraftMessageKeys.ROOM_CONFIG_SETTING_VALUES))

        // 在同一次伺服器工作中連續送出，後一條要以前一條的結果為基礎，並依送出的順序套用。
        val playerId = checkNotNull(client.player).uuid
        onServer { server ->
            val source = checkNotNull(server.playerList.getPlayer(playerId)).createCommandSourceStack()
            listOf("allow_open_tanyao off", "initial_score 40000", "initial_score 30000").forEach { setting ->
                server.commands.performPrefixedCommand(source, "mahjongcraft room config set $setting")
            }
        }
        val both = RiichiRuleConfig(allowOpenTanyao = false, scoreConfig = RiichiScoreConfig(initialScore = 30_000))
        check("Commands in a row all take effect in order", waitUntil { riichi(tableId) == both }, riichi(tableId).toString())

        runCommand("mahjongcraft room config variant washizu")
        check("The variant is changed", waitUntil { riichi(tableId)?.transparentTiles == true }, riichi(tableId).toString())
        runCommand("mahjongcraft room config set red_dora_count 3")
        check("A locked setting is explained", waitForMessage(MinecraftMessageKeys.ROOM_CONFIG_SETTING_UNAVAILABLE))
        check("A locked setting keeps its value", riichi(tableId)?.redDoraCount == 0, riichi(tableId).toString())
        val locked = commandSuggestions("mahjongcraft room config set red_dora_count ")
        check("A locked setting suggests no values", locked.isEmpty(), locked.toString())
        val washizu = RiichiRuleConfig(transparentTiles = true, buildsWall = false, redDoraCount = 0)
        runCommand("mahjongcraft room config reset")
        check("The reset keeps the variant", waitUntil { riichi(tableId) == washizu }, riichi(tableId).toString())
        runCommand("mahjongcraft room config rule sichuan")
        check("The rule is changed", waitUntil { roomConfig(tableId)?.ruleConfig is SichuanRuleConfig }, roomConfig(tableId).toString())
    }

    /**
     * 房間目前的設定。
     *
     * @param tableId 牌桌。
     * @return 設定。沒有房間時為 null。
     */
    private suspend fun roomConfig(tableId: Uuid): GameConfig? = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig

    /**
     * 房間目前的日麻規則設定。
     *
     * @param tableId 牌桌。
     * @return 規則設定。不是日麻時為 null。
     */
    private suspend fun riichi(tableId: Uuid): RiichiRuleConfig? = roomConfig(tableId)?.ruleConfig as? RiichiRuleConfig

    /**
     * 直接寫入房間設定。
     *
     * @param tableId 牌桌。
     * @param config 要寫入的設定。
     */
    private suspend fun writeConfig(tableId: Uuid, config: GameConfig) {
        AutotestWorldServices.services().roomRepository.update(tableId) { room -> room?.copy(gameConfig = config) to Unit }
    }

    /** 以指令開啟主題畫面與 HUD 位置編輯器。 */
    private suspend fun AutotestContext.openScreens() {
        openScreen("theme", "ThemeScreen")
        openScreen("hud_layout", "MahjongHudLayoutEditorScreen")
    }

    /**
     * 以指令開啟一個畫面，之後關閉。
     *
     * @param subcommand 子指令。
     * @param screenName 預期畫面的類別名稱。
     */
    private suspend fun AutotestContext.openScreen(subcommand: String, screenName: String) {
        runClientCommand("mahjongcraft_client $subcommand screen")
        check("/mahjongcraft_client $subcommand screen opens its screen", waitUntil { client.screen?.javaClass?.simpleName == screenName }, client.screen?.javaClass?.name)
        client.setScreen(null)
    }

    /** 標籤開關設成指定狀態，重複設定時說明沒有改變。之後還原設定。 */
    private suspend fun AutotestContext.switchTileLabels() {
        val store = GlobalContext.get().get<MahjongClientConfigStore>()
        val original = store.current
        try {
            runClientCommand("mahjongcraft_client label on")
            check("The labels are on", store.current.tileLabelsEnabled)
            AutotestRuntime.clearChat()
            runClientCommand("mahjongcraft_client label on")
            check("Turning the labels on twice says nothing changed", waitForMessage(MinecraftMessageKeys.CLIENT_SETTING_UNCHANGED))
            runClientCommand("mahjongcraft_client label off")
            check("The labels are off", !store.current.tileLabelsEnabled)
        } finally {
            store.save(original)
        }
    }

    /** 列出、修改與說明用戶端設定。之後還原設定。 */
    private suspend fun AutotestContext.changeClientConfig() {
        val store = GlobalContext.get().get<MahjongClientConfigStore>()
        val original = store.current
        try {
            AutotestRuntime.clearChat()
            runClientCommand("mahjongcraft_client config show")
            check("The client settings are listed with the mouse mode", waitForMessage(MinecraftClientConfigScreenKeys.CATEGORY_MOUSE_MODE))

            store.save(original.copy(mouseMode = original.mouseMode.copy(zoomPercent = 100)))
            runClientCommand("mahjongcraft_client config set mouse_mode_zoom 90")
            check("A client setting is changed", store.current.mouseMode.zoomPercent == 90, store.current.mouseMode.toString())
            check("The chat shows the change", waitForMessage(MinecraftClientConfigScreenKeys.CONFIG_VALUE_CHANGE))
            runClientCommand("mahjongcraft_client config set mouse_mode_zoom 500")
            check("A value out of range is explained", waitForMessage(MinecraftMessageKeys.ROOM_CONFIG_VALUE_NOT_ACCEPTED))
            check("A value out of range changes nothing", store.current.mouseMode.zoomPercent == 90, store.current.mouseMode.toString())
            runClientCommand("mahjongcraft_client config set mouse_mode_zoom")
            check("A client setting without a value is described", waitForMessage(MinecraftMessageKeys.ROOM_CONFIG_SETTING_VALUES))
            runClientCommand("mahjongcraft_client config set no_such_setting on")
            check("An unknown client setting is explained", waitForMessage(MinecraftMessageKeys.CLIENT_SETTING_UNKNOWN))
        } finally {
            store.save(original)
        }
    }

    /** 沒有對局時不能進入滑鼠模式，原因寫在聊天中。 */
    private suspend fun AutotestContext.refuseMouseMode() {
        AutotestRuntime.clearChat()
        runClientCommand("mahjongcraft_client mouse_mode on")
        check("The chat says why mouse mode is not available", waitForMessage(MinecraftMouseModeKeys.NO_MATCH))
        check("Mouse mode stays off without a match", !mouseMode.isActive)
    }

    /** 從聊天畫面執行指令進入滑鼠模式，再以指令離開。 */
    private suspend fun AutotestContext.switchMouseMode() {
        val store = GlobalContext.get().get<MahjongClientConfigStore>()
        val original = store.current
        try {
            store.save(original.copy(mouseMode = original.mouseMode.copy(zoomPercent = 100)))
            runFromChatScreen("mahjongcraft_client mouse_mode on")
            check("The command enters mouse mode", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() }, client.screen?.javaClass?.name)
            AutotestRuntime.clearChat()
            runFromChatScreen("mahjongcraft_client mouse_mode on")
            check("Entering twice says nothing changed", waitForMessage(MinecraftMessageKeys.CLIENT_SETTING_UNCHANGED))
            // 畫面在聊天關閉後的下一個 tick 才回來，滾輪只在這個畫面中有作用。
            check("Mouse mode is shown before zooming", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() }, client.screen?.javaClass?.name)
            mouseMode.zoomBy(-1.0)
            check("The scrolled zoom is saved once the wheel stops", waitUntil(MOUSE_MODE_TICKS) { store.current.mouseMode.zoomPercent < 100 }, store.current.mouseMode.toString())
            // 還沒保存就開啟聊天時先保存，之後設定的遠近不會被滾輪的值蓋掉。
            val settled = store.current.mouseMode.zoomPercent
            mouseMode.zoomBy(-1.0)
            client.setScreen(chatScreenWith(""))
            check("Opening the chat keeps the scrolled zoom", store.current.mouseMode.zoomPercent < settled, store.current.mouseMode.toString())
            runFromChatScreen("mahjongcraft_client config set mouse_mode_zoom 100")
            check("Mouse mode returns after the chat", waitUntil(MOUSE_MODE_TICKS) { inMouseMode() }, client.screen?.javaClass?.name)
            runFromChatScreen("mahjongcraft_client mouse_mode off")
            check("The command leaves mouse mode", waitUntil(MOUSE_MODE_TICKS) { !mouseMode.isActive && client.screen == null }, client.screen?.javaClass?.name)
            check("The zoom set by the command is kept", store.current.mouseMode.zoomPercent == 100, store.current.mouseMode.toString())
        } finally {
            withContext(NonCancellable) { leaveMouseMode() }
            store.save(original)
        }
    }

    /**
     * 開著聊天畫面執行指令，之後與原版送出聊天時一樣關閉目前的畫面。
     *
     * @param command 不含開頭斜線的指令。
     */
    private fun AutotestContext.runFromChatScreen(command: String) {
        client.setScreen(chatScreenWith(""))
        runClientCommand(command)
        client.setScreen(null)
    }

    /**
     * 列出並中止進行中的對局。對局停在本人的回合，不會在檢查途中自己結束。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.listAndAbort(tableId: Uuid) {
        val matchId = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId)).matchId
        val position = stepTable.position
        AutotestRuntime.clearChat()

        runCommand("mahjongcraft table list")
        val listed = waitForMessage(MinecraftMessageKeys.TABLE_LIST_LOCATION)
        val locations = AutotestRuntime.peekChat().flatMap { it.arguments(MinecraftMessageKeys.TABLE_LIST_LOCATION) }
        check("The list shows the table's position", listed && locations.any { it.first() == "${position.x}, ${position.y}, ${position.z}" }, locations.toString())

        val command = "mahjongcraft table abort ${position.x}_${position.y}_${position.z}"
        val suggested = commandSuggestions("mahjongcraft table abort ")
        if (!check("The table is suggested", command in suggested, suggested.toString())) return
        runCommand(command)
        check("The aborted match returns to the room", awaitMatchReturn(tableId, matchId))
        check("The chat says an administrator aborted the match", waitForMessage(MinecraftMessageKeys.GAME_ABORT_REASON_ADMINISTRATOR))
        check("The administrator is told that the match was aborted", waitForMessage(MinecraftMessageKeys.TABLE_ABORTED))
    }

    /**
     * 等聊天出現使用 [key] 翻譯的訊息。
     *
     * @param key 翻譯鍵。
     * @return 出現時為 true。
     */
    private suspend fun AutotestContext.waitForMessage(key: String): Boolean = waitUntil { AutotestRuntime.peekChat().any { it.hasKey(key) } }

    /**
     * 直接寫入房間的排除名單。排除真人需要第二位連線的玩家，所以不經過剔除流程。
     *
     * @param tableId 牌桌。
     * @param playerIds 要排除的玩家，取代原本的名單。
     */
    private suspend fun exclude(tableId: Uuid, playerIds: Set<Uuid>) {
        AutotestWorldServices.services().roomRepository.update(tableId) { room ->
            room?.copy(admission = room.admission.copy(excludedParticipants = playerIds.associateBy(RoomParticipantIdentity::player))) to Unit
        }
    }

    /**
     * 房間目前排除的玩家。
     *
     * @param tableId 牌桌。
     * @return 被排除的成員編號。
     */
    private suspend fun excluded(tableId: Uuid): Set<Uuid> = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.admission?.excludedParticipants?.values.orEmpty().toSet()

    /** 這一步開始前中止對局使用的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_commands"

    /** 第一位被排除的玩家，沒有上線過，所以指令以識別碼指定。 */
    private val FIRST_PLAYER = Uuid.parse("00000000-0000-4000-8000-00000000c001")

    /** 第二位被排除的玩家。 */
    private val SECOND_PLAYER = Uuid.parse("00000000-0000-4000-8000-00000000c002")
}
