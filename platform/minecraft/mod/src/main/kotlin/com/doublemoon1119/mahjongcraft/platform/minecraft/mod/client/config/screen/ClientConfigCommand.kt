package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.ClientCommandFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.clientSettingUnchangedMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting.ClientConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting.ClientConfigSettingInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting.ClientConfigSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting.clientConfigShowMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.TileLabelCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configReloadFailureMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configSaveFailureMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.prefixedConfigMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import com.mojang.brigadier.builder.RequiredArgumentBuilder.argument
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import java.util.concurrent.CompletableFuture

/**
 * 純 client-only 指令 `/mahjongcraft_client config reload|show|screen|set`：跟 server 端
 * `/mahjongcraft config reload|show`（見 [ServerConfigCommand]）效果
 * 完全一致——`reload` 重新讀取玩家手動編輯過的 `client.toml`，`show` 以 Client Config Screen 共用的
 * 本地化欄位和值顯示目前有效設定。跟 server 版本的差別只有一點：這裡是玩家自己的本機設定檔，沒有
 * 權限限制，任何人都能執行。
 *
 * `set <設定> [值]` 修改一項設定，不帶值時說明目前的值與可以輸入的值。輸入的是與語言無關的文字，補全的 tooltip 顯示
 * 本地化的名稱。HUD 位置只能在畫面上拖動，不能用指令修改。
 *
 * 根節點用共用的 [CLIENT_COMMAND_ROOT]，理由見該常數 KDoc。`config` 子節點在這裡跟 [TileLabelCommand] 的 `label`
 * 子節點是各自獨立註冊、共用同一個根節點，跟 server 端 `RoomCommand`／`ServerConfigCommand`
 * 共用 `mahjongcraft` 根節點的既有慣例一致。
 *
 * @property configStore 本機設定的讀取與保存來源。
 * @property preferenceService 保存設定，並把自動整理手牌同步給伺服器。
 * @property screenController 開啟設定畫面的入口。
 */
class ClientConfigCommand(
    private val configStore: MahjongClientConfigStore,
    private val preferenceService: ClientAutoSortHandPreferenceService,
    private val screenController: MahjongClientConfigScreenController,
) : ClientCommand {
    /** 記錄 config 指令執行結果，對稱 server 端 `ServerConfigCommand` 的 logger。 */
    private val logger = mahjongCraftLogger(ClientConfigCommand::class)

    /**
     * 註冊指令。只能在 client entrypoint 呼叫。
     *
     * @param events 登記用戶端指令的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
        literal<S>(CONFIG_SUBCOMMAND)
            .then(
                literal<S>(RELOAD_SUBCOMMAND).executes { reload() },
            )
            .then(
                literal<S>(SHOW_SUBCOMMAND).executes { show() },
            ).then(
                literal<S>(SCREEN_SUBCOMMAND).executes {
                    screenController.openFromCommand()
                    COMMAND_SUCCESS
                },
            ).then(
                literal<S>(SET_SUBCOMMAND).then(
                    argument<S, String>(SETTING_ARGUMENT, StringArgumentType.word())
                        .suggests { _, builder -> suggestSettings(builder) }
                        .executes { context -> describe(StringArgumentType.getString(context, SETTING_ARGUMENT)) }
                        .then(
                            argument<S, String>(VALUE_ARGUMENT, StringArgumentType.word())
                                .suggests { context, builder -> suggestValues(StringArgumentType.getString(context, SETTING_ARGUMENT), builder) }
                                .executes { context ->
                                    change(id = StringArgumentType.getString(context, SETTING_ARGUMENT), token = StringArgumentType.getString(context, VALUE_ARGUMENT))
                                },
                        ),
                ),
            ),
    )

    /**
     * 重新載入設定並向執行者回報結果。
     *
     * @return 載入成功時為成功值，失敗時為失敗值。
     */
    private fun reload(): Int = when (val result = configStore.load()) {
        is MahjongClientConfigUpdateResult.Success -> {
            logger.info("Client config reloaded")
            ClientCommandFeedback.send(
                message = prefixedConfigMessage(
                    message = Component.translatable(
                        MinecraftConfigCommandKeys.RELOADED,
                        Component.translatable(MinecraftConfigCommandKeys.CLIENT_CONFIG),
                    ),
                    color = ChatFormatting.GREEN,
                ),
            )
            COMMAND_SUCCESS
        }

        is MahjongClientConfigUpdateResult.Failure -> {
            logger.warn("Client config reload failed: {}", result.message)
            ClientCommandFeedback.error(
                message = configReloadFailureMessage(Component.translatable(MinecraftConfigCommandKeys.CLIENT_CONFIG), result.message),
            )
            COMMAND_FAILURE
        }
    }

    /**
     * 顯示目前記憶體內實際生效的本地化設定欄位。完整內容收進單行可 hover 的詳情標籤。
     *
     * @return Brigadier 成功值。
     */
    private fun show(): Int {
        logger.trace(
            "Effective client config hover path={} config={}",
            configStore.displayPath,
            configStore.formattedCurrentToml(),
        )
        ClientCommandFeedback.send(
            message = clientConfigShowMessage(configStore),
        )
        return COMMAND_SUCCESS
    }

    /**
     * 說明一項設定目前的值與可以輸入的值。
     *
     * @param id 設定的指令文字。
     * @return Brigadier 結果碼。
     */
    private fun describe(id: String): Int {
        val (setting, input) = ClientConfigSettings.find(id) ?: return rejectUnknownSetting(id)
        ClientCommandFeedback.send(
            message = Component.empty()
                .append(setting.name.copy().withStyle(ChatFormatting.GOLD))
                .append(": ")
                .append(setting.text(configStore.current).copy().withStyle(ChatFormatting.GREEN))
                .append("\n")
                .append(Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_SETTING_VALUES, valuesText(setting, input)).withStyle(ChatFormatting.GRAY)),
        )
        return COMMAND_SUCCESS
    }

    /**
     * 修改一項設定並保存。
     *
     * - 自動整理手牌還要同步給伺服器，因此一律經由偏好服務保存，與設定畫面相同。
     * - 已經是這個值時只說明沒有改變。
     *
     * @param id 設定的指令文字。
     * @param token 輸入的值。
     * @return Brigadier 結果碼。
     */
    private fun change(id: String, token: String): Int {
        val (setting, input) = ClientConfigSettings.find(id) ?: return rejectUnknownSetting(id)
        val before = configStore.current
        val after = input.apply(before, token)
        if (after == null) {
            ClientCommandFeedback.error(Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_VALUE_NOT_ACCEPTED, setting.name, token, valuesText(setting, input)))
            return COMMAND_FAILURE
        }
        val result = preferenceService.saveDraft(after, connected = Minecraft.getInstance().connection != null)
        if (result is ClientAutoSortHandPreferenceUpdateResult.SaveFailed) {
            ClientCommandFeedback.error(configSaveFailureMessage(setting.name, result.failure.message))
            return COMMAND_FAILURE
        }
        ClientCommandFeedback.send(
            message = if (after == before) {
                clientSettingUnchangedMessage(setting.name, setting.text(after).copy().withStyle(ChatFormatting.GREEN))
            } else {
                Component.translatable(MinecraftClientConfigScreenKeys.CONFIG_VALUE_CHANGE, setting.name, setting.text(before), setting.text(after)).withStyle(ChatFormatting.GREEN)
            },
        )
        if (result is ClientAutoSortHandPreferenceUpdateResult.SyncFailed) {
            ClientCommandFeedback.error(Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_PREFERENCE_SYNC_FAILED))
            return COMMAND_FAILURE
        }
        return COMMAND_SUCCESS
    }

    /**
     * 說明沒有這項設定。
     *
     * @param id 輸入的文字。
     * @return Brigadier 失敗值。
     */
    private fun rejectUnknownSetting(id: String): Int {
        ClientCommandFeedback.error(Component.translatable(MinecraftMessageKeys.CLIENT_SETTING_UNKNOWN, id))
        return COMMAND_FAILURE
    }

    /**
     * 列出一項設定可以輸入的值。
     *
     * @param setting 設定。
     * @param input 設定的輸入方式。
     * @return 整數為範圍。選項為指令文字，括號內是名稱。
     */
    private fun valuesText(setting: ClientConfigSetting, input: ClientConfigSettingInput): Component = when (input) {
        is ClientConfigSettingInput.Number -> Component.literal("${input.range.first}–${input.range.last}")
        is ClientConfigSettingInput.Choice -> input.options.entries.foldIndexed(Component.empty()) { index, text, (token, select) ->
            if (index > 0) text.append(", ")
            text.append(token).append(" (").append(setting.text(select(configStore.current))).append(")")
        }
    }

    /**
     * 列出可以修改的設定，tooltip 顯示名稱與目前的值。
     *
     * @param builder 收集候選並建立建議結果。
     * @return 設定候選。
     */
    private fun suggestSettings(builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        ClientConfigSettings.ALL.forEach { setting ->
            val id = setting.input?.id ?: return@forEach
            if (id.startsWith(builder.remaining, ignoreCase = true)) builder.suggest(id, setting.name.copy().append(": ").append(setting.text(configStore.current)))
        }
        return builder.buildFuture()
    }

    /**
     * 列出一項設定可以輸入的值，tooltip 顯示選項名稱。整數只列出目前的值，tooltip 顯示範圍。
     *
     * @param id 設定的指令文字。
     * @param builder 收集候選並建立建議結果。
     * @return 值的候選。沒有這項設定時為空。
     */
    private fun suggestValues(id: String, builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        val (setting, input) = ClientConfigSettings.find(id) ?: return builder.buildFuture()
        val values = when (input) {
            is ClientConfigSettingInput.Number -> mapOf(input.read(configStore.current).toString() to valuesText(setting, input))
            is ClientConfigSettingInput.Choice -> input.options.mapValues { (_, select) -> setting.text(select(configStore.current)) }
        }
        values.filterKeys { it.startsWith(builder.remaining, ignoreCase = true) }.forEach { (token, tooltip) -> builder.suggest(token, tooltip) }
        return builder.buildFuture()
    }

    private companion object {
        /** `config` 子指令節點。 */
        const val CONFIG_SUBCOMMAND: String = "config"

        /** `reload` 子指令節點。 */
        const val RELOAD_SUBCOMMAND: String = "reload"

        /** `show` 子指令節點。 */
        const val SHOW_SUBCOMMAND: String = "show"

        /** `screen` 子指令節點。 */
        const val SCREEN_SUBCOMMAND: String = "screen"

        /** `set` 子指令節點。 */
        const val SET_SUBCOMMAND: String = "set"

        /** 設定引數名稱。 */
        const val SETTING_ARGUMENT: String = "setting"

        /** 設定值引數名稱。 */
        const val VALUE_ARGUMENT: String = "value"

        /** Brigadier 成功回傳值。 */
        const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        const val COMMAND_FAILURE: Int = 0
    }
}
