package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server.ServerConfigDraft
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server.ServerConfigScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.hasKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.withSmallInterface
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.chatScreenWith
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.commandFeedbackCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.scrollScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook.MahjongHandbookScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.atOperatorLevel
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.blaze3d.platform.InputConstants
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import org.koin.core.context.GlobalContext
import java.nio.file.Files

/**
 * 伺服器設定的指令與畫面：以指令說明、補全與修改設定，從麻將手冊開啟畫面並逐一檢視分類，套用、復原與確認後果。
 *
 * 修改都寫入測試世界的設定檔，結束時把檔案與設定恢復原狀。
 */
internal object AutotestServerConfigStep : AutotestStep {
    override val id: String = "server-config"

    override suspend fun run(context: AutotestContext) {
        context.client.setScreen(null)
        val path = manager().path
        val original = Files.readString(path)
        // 測試世界平常關閉指令回饋，這裡要檢查印在聊天中的回覆。
        if (!context.runCheckedCommand(commandFeedbackCommand(shown = true))) return
        try {
            context.checkPermission()
            context.changeByCommand()
            context.showChatMessages()
            if (context.openFromHandbook()) context.changeOnScreen()
        } finally {
            withContext(NonCancellable) {
                Files.writeString(path, original)
                manager().reload()
                context.runCommand(commandFeedbackCommand(shown = false))
                context.client.setScreen(null)
            }
        }
    }

    /** 世界擁有者可以使用指令，沒有權限等級的其他來源不行。 */
    private suspend fun AutotestContext.checkPermission() {
        val (owner, other) = onServer { server ->
            val node = server.commands.dispatcher.root.getChild("mahjongcraft").getChild("config")
            node.canUse(server.playerList.players.first().createCommandSourceStack().atOperatorLevel(0)) to node.canUse(server.createCommandSourceStack().atOperatorLevel(0))
        }
        check("The world owner can change the server settings without cheats", owner)
        check("Others need the permission level", !other)
    }

    /** 補全、說明、修改、拒絕與確認。 */
    private suspend fun AutotestContext.changeByCommand() {
        val settings = commandSuggestions("$COMMAND mahjong")
        check("The server settings are suggested", "$COMMAND mahjong-tile.physical-collision-enabled" in settings, settings.toString())
        val rules = commandSuggestions("$COMMAND rules.selectable mahjongcraft:riichi ")
        check("Another rule is suggested after the first", rules.any { it.startsWith("$COMMAND rules.selectable mahjongcraft:riichi mahjongcraft:") }, rules.toString())

        AutotestRuntime.clearChat()
        val described = runCommand("$COMMAND inactive-players.rounds")
        val description = Component.translatable(ServerConfigSetting.INACTIVE_ROUND_LIMIT.descriptionKey).string
        check("A server setting without a value is described", described.successes.any { description in it }, described.successes.toString())
        runCommand("$COMMAND inactive-players.rounds 5")
        check("The chat shows the change", waitForMessage(MinecraftClientConfigScreenKeys.CONFIG_VALUE_CHANGE))
        check("The setting is in effect", manager().current.inactiveRoundLimit == 5, manager().current.toString())
        check("The file keeps its comments", Files.readString(manager().path).let { "rounds = 5" in it && "# " in it })
        val outOfRange = runCommand("$COMMAND inactive-players.rounds 11")
        check("A value out of range is explained", outOfRange.failures.any { "11" in it } && manager().current.inactiveRoundLimit == 5, outOfRange.failures.toString())
        val unknownRule = runCommand("$COMMAND rules.selectable no:such_rule")
        check("An unknown rule changes nothing", unknownRule.failures.isNotEmpty() && manager().current.selectableRuleModuleIds.isEmpty())
        val unknownSetting = runCommand("$COMMAND no-such-setting on")
        check(
            name = "An unknown server setting is explained",
            passed = Component.translatable(MinecraftServerConfigScreenKeys.SETTING_UNKNOWN, "no-such-setting").string in unknownSetting.failures,
            detail = unknownSetting.failures.toString(),
        )

        runCommand("$COMMAND history.retention-days 30")
        check("Losing history needs a confirmation", waitForMessage(MinecraftServerConfigScreenKeys.COMMAND_CONFIRM))
        check("Nothing changes before the confirmation", retentionDays() == "0", retentionDays())
        runCommand("$COMMAND history.retention-days 30 confirm")
        check("The confirmed change is in effect", waitUntil { retentionDays() == "30" }, retentionDays())
    }

    /** 以玩家輸入的方式執行指令，截下聊天中的補全與各種回覆。 */
    private suspend fun AutotestContext.showChatMessages() {
        client.setScreen(chatScreenWith("/$COMMAND "))
        waitClientTicks(SUGGESTION_TICKS)
        // 補全清單在按下 Tab 後才顯示，並填入第一項。
        client.screen?.pressKey(InputConstants.KEY_TAB, 0, 0)
        waitClientTicks(SCREEN_SETTLE_TICKS)
        client.gui.chat.clearMessages(false)
        screenshot("server-config-chat-suggestions", keepChat = true)
        client.setScreen(chatScreenWith(""))
        client.gui.chat.clearMessages(false)
        AutotestRuntime.clearChat()
        val replies = listOf(
            "inactive-players.rounds" to MinecraftMessageKeys.ROOM_CONFIG_SETTING_VALUES,
            "inactive-players.rounds 4" to MinecraftClientConfigScreenKeys.CONFIG_VALUE_CHANGE,
            "inactive-players.rounds 99" to MinecraftMessageKeys.ROOM_CONFIG_VALUE_NOT_ACCEPTED,
            "no-such-setting on" to MinecraftServerConfigScreenKeys.SETTING_UNKNOWN,
            "history.max-matches 100" to MinecraftServerConfigScreenKeys.COMMAND_CONFIRM,
            "history.max-matches 2000 confirm" to MinecraftClientConfigScreenKeys.CONFIG_VALUE_CHANGE,
        )
        replies.forEach { (arguments, key) ->
            AutotestRuntime.clearChat()
            runClientCommand("$COMMAND $arguments")
            check("The player sees the reply to $arguments", waitForMessage(key))
        }
        screenshot("server-config-chat-replies", keepChat = true)
        client.setScreen(null)
    }

    /** 從麻將手冊的入口開啟畫面。 */
    private suspend fun AutotestContext.openFromHandbook(): Boolean {
        GlobalContext.get().get<MahjongHandbookScreenController>().openFromCommand()
        if (!check("The handbook opens", waitForScreen("HandbookScreen"))) return false
        screenshot("server-config-handbook")
        withSmallInterface {
            scrollToEnd()
            screenshot("server-config-handbook-small")
        }
        scrollToEnd()
        if (!check("The handbook lists the server settings", pressButton(MinecraftServerConfigScreenKeys.OPEN))) return false
        return check("The server settings arrive", waitUntil { screen()?.draft != null })
    }

    /** 把目前畫面的清單捲到最下方。 */
    private suspend fun AutotestContext.scrollToEnd() {
        val screen = client.screen ?: return
        repeat(SCROLL_STEPS) { scrollScreen(screen, screen.width / 2.0, screen.height / 2.0, -1.0) }
        waitClientTicks(SCREEN_SETTLE_TICKS)
    }

    /** 檢視每個分類，修改後套用，再檢查確認畫面與別處的修改。 */
    private suspend fun AutotestContext.changeOnScreen() {
        ServerConfigSettingCategory.entries.forEach { category ->
            show(category)
            screenshot("server-config-${category.name.lowercase()}")
            withSmallInterface {
                scrollToEnd()
                screenshot("server-config-${category.name.lowercase()}-small")
            }
        }

        selectRules()

        show(ServerConfigSettingCategory.TABLE)
        check("The collision can be switched", pressButton(MinecraftClientConfigScreenKeys.ENABLED))
        check("The switch is only a draft", draft()?.changes?.keys == setOf(ServerConfigSetting.TILE_COLLISION) && manager().current.mahjongTilePhysicalCollisionEnabled)
        waitClientTicks(SCREEN_SETTLE_TICKS)
        check("The change can be applied", pressButton(MinecraftClientConfigScreenKeys.APPLY))
        check("The applied change is in effect", waitUntil { !manager().current.mahjongTilePhysicalCollisionEnabled && draft()?.hasChanges == false }, "${screen()?.error}")

        draft()?.set(ServerConfigSetting.HISTORY_MAX_MATCHES, "1")
        show(ServerConfigSettingCategory.HISTORY)
        check("The lower limit can be applied", pressButton(MinecraftClientConfigScreenKeys.APPLY))
        if (!check("Losing history opens a confirmation", waitForScreen("ServerConfigConfirmationScreen"))) return
        screenshot("server-config-confirmation")
        pressButton(MinecraftClientConfigScreenKeys.CONTINUE_EDITING)
        check("Going back keeps the draft", waitForScreen("ServerConfigScreen") && draft()?.changes?.size == 1)

        runCommand("$COMMAND inactive-players.rounds 7")
        check("The other change is in effect", waitUntil { manager().current.inactiveRoundLimit == 7 })
        pressButton(MinecraftClientConfigScreenKeys.APPLY)
        check("The confirmation opens again", waitForScreen("ServerConfigConfirmationScreen"))
        pressButton(MinecraftServerConfigScreenKeys.CONFIRM_APPLY)
        val stale = waitUntil { (screen()?.error?.contents as? TranslatableContents)?.key == MinecraftClientConfigScreenKeys.DRAFT_STALE }
        check("An outdated draft is refused", stale && manager().current.history.maxMatches != 1, "${screen()?.error}")
        waitClientTicks(SCREEN_SETTLE_TICKS)
        screenshot("server-config-stale")
        pressButton(MinecraftClientConfigScreenKeys.UNDO)
        check("Undo loads the current settings", waitUntil { draft()?.textOf(ServerConfigSetting.INACTIVE_ROUND_LIMIT) == "7" && draft()?.hasChanges == false })
        waitClientTicks(SCREEN_SETTLE_TICKS)
        pressButton(MinecraftClientConfigScreenKeys.DONE)
        check("Done returns to the handbook", waitForScreen("HandbookScreen"))

        client.setScreen(null)
        runClientCommand("mahjongcraft_client server_config screen")
        check("The client command opens the screen", waitForScreen("ServerConfigScreen"))
    }

    /** 以多選畫面只開放一條規則，再從草稿改回全部開放。 */
    private suspend fun AutotestContext.selectRules() {
        show(ServerConfigSettingCategory.ROOM)
        check("The open rules can be chosen", pressButton(MinecraftConfigCommandKeys.RULES_SELECTABLE_ALL))
        if (!check("The rules open the multi-choice screen", waitForScreen("MultiChoiceScreen"))) return
        waitClientTicks(SCREEN_SETTLE_TICKS)
        screenshot("server-config-rules")
        pressButton(MinecraftRoomScreenKeys.CLEAR_SELECTION)
        check("At least one rule is required", !pressButton(MinecraftRoomScreenKeys.DONE))
        check("A rule can be selected", pressButton("mahjongcraft.riichi.rule_name"))
        check("The selection can be kept", pressButton(MinecraftRoomScreenKeys.DONE))
        check("The selection returns to the settings", waitForScreen("ServerConfigScreen"))
        check("The selection is in the draft", draft()?.changes == mapOf(ServerConfigSetting.RULES_SELECTABLE to "mahjongcraft:riichi"), draft()?.changes.toString())
        waitClientTicks(SCREEN_SETTLE_TICKS)
        screenshot("server-config-rules-selected")
        pressButton(MinecraftClientConfigScreenKeys.UNDO)
        check("Undo opens every rule again", waitUntil { draft()?.hasChanges == false })
    }

    /** 切換到 [category] 並等控制項更新。 */
    private suspend fun AutotestContext.show(category: ServerConfigSettingCategory) {
        screen()?.show(category)
        waitClientTicks(SCREEN_SETTLE_TICKS)
    }

    /** 等聊天中出現使用 [key] 的訊息。 */
    private suspend fun AutotestContext.waitForMessage(key: String): Boolean = waitUntil { AutotestRuntime.peekChat().any { it.hasKey(key) } }

    /** 目前顯示的伺服器設定畫面。 */
    private fun AutotestContext.screen(): ServerConfigScreen? = client.screen as? ServerConfigScreen

    /** 畫面中的草稿。 */
    private fun AutotestContext.draft(): ServerConfigDraft? = screen()?.draft

    /** 目前生效的牌譜保留天數。 */
    private fun retentionDays(): String = ServerConfigSetting.HISTORY_RETENTION_DAYS.read(manager().current)

    /** 測試世界的設定管理器。 */
    private fun manager() = AutotestWorldServices.services().configManager

    /** 修改設定的指令。 */
    private const val COMMAND = "mahjongcraft config set"

    /** 等聊天畫面顯示補全清單的刻數，只影響截圖。 */
    private const val SUGGESTION_TICKS = 20

    /** 足以捲到任何清單最下方的滾輪次數。 */
    private const val SCROLL_STEPS = 20
}
