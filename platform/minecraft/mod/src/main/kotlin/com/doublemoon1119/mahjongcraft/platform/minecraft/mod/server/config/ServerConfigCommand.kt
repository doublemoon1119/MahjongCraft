package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_FAILURE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.suggestMatching
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.MahjongTileCollisionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldOpenCheck
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.forCurrentConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.acceptedValuesText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.bracketedInteractiveLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.commandOptions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configReloadFailureMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configSaveFailureMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.nameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.prefixedConfigMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.readableBy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.serverConfigShowMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.valueText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.suggestCommandOnClick
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.network.chat.Component
import java.util.concurrent.CompletableFuture

/**
 * 管理員與單人世界擁有者使用的 server config reload、show 與 set 指令在一個存檔中的處理。
 *
 * 指令樹由 [register] 在程序層登記，執行時才以指令來源找出所屬存檔的這個物件。
 *
 * @property configManager 伺服器設定載入與 reload 管理器。
 * @property mahjongTileCollisionService 將有效碰撞設定套用至麻將牌的服務。
 * @property changes 修改設定的共用流程。
 * @property ruleNames 規則的名稱。
 * @property scope 執行設定 reload 與修改 的應用協程作用域。
 * @property dispatchers 提供伺服器主執行緒 dispatcher。
 * @property worldOpen 延後回覆前確認所屬存檔仍就緒。
 */
class ServerConfigCommand internal constructor(
    private val configManager: ServerConfigManager,
    private val mahjongTileCollisionService: MahjongTileCollisionService,
    private val changes: ServerConfigChangeService,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val worldOpen: WorldOpenCheck,
) {
    /** 記錄 config 指令執行者與結果。 */
    private val logger = mahjongCraftLogger(ServerConfigCommand::class)

    /**
     * 重新載入設定並向執行者回報結果。
     *
     * @param source 發起 reload 的管理員命令來源。
     * @return 表示已排程重新載入的成功結果碼，不代表設定已載入成功。
     */
    internal fun reload(source: CommandSourceStack): Int {
        scope.launch {
            val result = configManager.reload()
            withContext(dispatchers.main) {
                // 碰撞以目前的有效設定重套，較早完成的重載不會把較新的值蓋回去；文字回覆另外重驗，存檔已不就緒或玩家已離線時不送。
                when (result) {
                    is MinecraftServerConfigUpdateResult.Success -> {
                        mahjongTileCollisionService.applyToLoaded(source.server, configManager.current)
                        logger.info("Server config reloaded by {}", source.textName)
                    }
                    is MinecraftServerConfigUpdateResult.Failure ->
                        logger.warn("Server config reload requested by {} failed: {}", source.textName, result.message)
                }
                if (!worldOpen.isOpen()) return@withContext
                val recipient = source.forCurrentConnection() ?: return@withContext
                reportReload(recipient, result)
            }
        }
        return COMMAND_SUCCESS
    }

    /**
     * 回覆已完成的 reload。
     *
     * @param source 接收回覆的命令來源（玩家來源已換成同一帳號目前的連線）。
     * @param result 完整設定與記錄政策的更新結果。
     */
    private fun reportReload(source: CommandSourceStack, result: MinecraftServerConfigUpdateResult) {
        when (result) {
            is MinecraftServerConfigUpdateResult.Success -> source.sendSuccess(
                {
                    prefixedConfigMessage(
                        message = Component.translatable(
                            MinecraftConfigCommandKeys.RELOADED,
                            Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG),
                        ),
                        color = ChatFormatting.GREEN,
                    )
                },
                false,
            )
            is MinecraftServerConfigUpdateResult.Failure -> source.sendFailure(
                configReloadFailureMessage(Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG), result.message).readableBy(source),
            )
        }
    }

    /**
     * 顯示目前生效的設定，以單則條列訊息提供各 TOML 分類的獨立懸停詳情。
     *
     * @param source 發起 show 的管理員命令來源。
     * @return 訊息送出後的成功結果碼。
     */
    internal fun show(source: CommandSourceStack): Int {
        logger.trace(
            "Effective server config hover displayedTo={} path={} config={}",
            source.textName,
            configManager.displayPath,
            configManager.formattedCurrentToml(),
        )
        source.sendSuccess(
            {
                serverConfigShowMessage(configManager.displayPath, configManager.current).readableBy(source)
            },
            false,
        )
        return COMMAND_SUCCESS
    }

    /**
     * 說明一項設定目前的值與可以輸入的值。
     *
     * @param source 指令來源。
     * @param id 設定的指令文字。
     * @return Brigadier 結果碼。
     */
    internal fun describe(source: CommandSourceStack, id: String): Int {
        val setting = ServerConfigSetting.find(id) ?: return rejectUnknownSetting(source, id)
        source.sendSuccess(
            {
                Component.empty()
                    .append(setting.nameText.copy().withStyle(ChatFormatting.GOLD))
                    .append(": ")
                    .append(setting.valueText(setting.read(configManager.current)).copy().withStyle(ChatFormatting.GREEN))
                    .append("\n")
                    .append(Component.translatable(setting.descriptionKey).withStyle(ChatFormatting.GRAY))
                    .append("\n")
                    .append(Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_SETTING_VALUES, acceptedValues(setting)).withStyle(ChatFormatting.GRAY))
            },
            false,
        )
        return COMMAND_SUCCESS
    }

    /**
     * 修改一項設定。會刪除牌譜或停止記錄的修改，要在值的後面加上 [CONFIRM]。
     *
     * @param source 指令來源。
     * @param id 設定的指令文字。
     * @param input 輸入的值。
     * @return Brigadier 結果碼。成功代表已排程修改，結果另外回覆。
     */
    internal fun change(source: CommandSourceStack, id: String, input: String): Int {
        val setting = ServerConfigSetting.find(id) ?: return rejectUnknownSetting(source, id)
        val words = input.trim().split(" ")
        val confirmed = words.size > 1 && words.last().equals(CONFIRM, ignoreCase = true)
        val text = if (confirmed) words.dropLast(1).joinToString(" ") else input
        val value = changes.parse(setting, text)
        if (value == null) {
            source.sendFailure(Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_VALUE_NOT_ACCEPTED, setting.nameText, text, acceptedValues(setting)))
            return COMMAND_FAILURE
        }
        scope.launch {
            val result = changes.change(
                server = source.server,
                requestedBy = source.textName,
                baseline = emptyMap(),
                changes = mapOf(setting to value),
                confirmed = confirmed,
            )
            withContext(dispatchers.main) {
                if (!worldOpen.isOpen()) return@withContext
                val recipient = source.forCurrentConnection() ?: return@withContext
                reportChange(recipient, setting, value, result)
            }
        }
        return COMMAND_SUCCESS
    }

    /**
     * 回覆修改的結果。
     *
     * @param source 接收回覆的命令來源。
     * @param setting 要改的設定。
     * @param value 要改成的值。
     * @param result 修改的結果。
     */
    private fun reportChange(source: CommandSourceStack, setting: ServerConfigSetting, value: String, result: ServerConfigChangeResult) {
        when (result) {
            is ServerConfigChangeResult.Applied -> {
                val before = setting.valueText(setting.read(result.before))
                val message = if (result.before == result.after) {
                    Component.translatable(MinecraftMessageKeys.CLIENT_SETTING_UNCHANGED, setting.nameText, before).withStyle(ChatFormatting.YELLOW)
                } else {
                    Component.translatable(MinecraftClientConfigScreenKeys.CONFIG_VALUE_CHANGE, setting.nameText, before, setting.valueText(value)).withStyle(ChatFormatting.GREEN)
                }
                source.sendSuccess({ message }, false)
            }

            is ServerConfigChangeResult.ConfirmationRequired -> source.sendSuccess({ confirmationMessage(source, setting, value, result) }, false)
            ServerConfigChangeResult.Stale, ServerConfigChangeResult.FileChanged ->
                source.sendFailure(Component.translatable(MinecraftServerConfigScreenKeys.FILE_CHANGED))
            is ServerConfigChangeResult.Failed -> source.sendFailure(configSaveFailureMessage(setting.nameText, result.message).readableBy(source))
        }
    }

    /**
     * 說明修改的後果，並提供確認用的指令。
     *
     * @param source 接收訊息的命令來源。
     * @param setting 要改的設定。
     * @param value 要改成的值。
     * @param result 需要確認的後果。
     * @return 黃色的說明。玩家點擊標籤後把確認指令填入聊天欄，控制台直接看到指令。
     */
    private fun confirmationMessage(
        source: CommandSourceStack,
        setting: ServerConfigSetting,
        value: String,
        result: ServerConfigChangeResult.ConfirmationRequired,
    ): Component {
        val warnings = result.warningKeys.fold(Component.empty()) { text, key -> text.append(Component.translatable(key)) }
        val command = "/${MinecraftModMetadata.MOD_ID} config set ${setting.id} $value $CONFIRM"
        val label = bracketedInteractiveLabel(
            label = Component.translatable(MinecraftServerConfigScreenKeys.COMMAND_CONFIRM_LABEL),
            hoverText = Component.literal(command),
            clickEvent = suggestCommandOnClick(command),
        )
        return Component.translatable(MinecraftServerConfigScreenKeys.COMMAND_CONFIRM, setting.nameText, warnings, label)
            .withStyle(ChatFormatting.YELLOW)
            .readableBy(source)
    }

    /**
     * 說明沒有這項設定。
     *
     * @param source 指令來源。
     * @param id 輸入的文字。
     * @return Brigadier 失敗值。
     */
    private fun rejectUnknownSetting(source: CommandSourceStack, id: String): Int {
        source.sendFailure(Component.translatable(MinecraftServerConfigScreenKeys.SETTING_UNKNOWN, id))
        return COMMAND_FAILURE
    }

    /** 列出 [setting] 可以輸入的值。 */
    private fun acceptedValues(setting: ServerConfigSetting): Component = setting.acceptedValuesText(changes.availableRuleModuleIds, ruleNames)

    /**
     * 列出可以修改的設定，tooltip 顯示名稱與目前的值。
     *
     * @param builder 收集候選並建立建議結果。
     * @return 設定候選。
     */
    internal fun suggestSettings(builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        ServerConfigSetting.entries.forEach { setting ->
            builder.suggestMatching(setting.id, setting.nameText.copy().append(": ").append(setting.valueText(setting.read(configManager.current))))
        }
        return builder.buildFuture()
    }

    /**
     * 列出一項設定可以輸入的值，tooltip 顯示選項名稱。整數只列出目前的值，tooltip 顯示範圍。規則可以輸入好幾個，補全最後一個。
     *
     * @param id 設定的指令文字。
     * @param builder 收集候選並建立建議結果。
     * @return 值的候選。沒有這項設定時為空。
     */
    internal fun suggestValues(id: String, builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        val setting = ServerConfigSetting.find(id) ?: return builder.buildFuture()
        val options = setting.commandOptions(changes.availableRuleModuleIds, ruleNames)
            .ifEmpty { mapOf(setting.read(configManager.current) to acceptedValues(setting)) }
        val typed = builder.remaining.split(" ").dropLast(1)
        val target = if (setting.input == ServerConfigSettingInput.Rules) builder.createOffset(builder.start + builder.remaining.lastIndexOf(' ') + 1) else builder
        options.forEach { (value, name) -> if (value !in typed) target.suggestMatching(value, name) }
        return target.buildFuture()
    }

    /** 程序層的指令樹登記、指令權限與 Brigadier 回傳值。 */
    companion object {
        /** 加在值的後面，表示已了解後果。 */
        private const val CONFIRM: String = "confirm"

        /** 設定引數名稱。 */
        private const val SETTING_ARGUMENT: String = "setting"

        /** 設定值引數名稱。 */
        private const val VALUE_ARGUMENT: String = "value"

        /**
         * 將 `/mahjongcraft config reload|show|set` 加入每次建立的指令分派器。
         *
         * - 權限限制掛在 `config` 子節點而非 `mahjongcraft` 根節點，讓其他不需要管理員權限的 `/mahjongcraft` 子指令
         *   （例如房間階段的玩家指令）可以共用同一個根節點註冊，不受這裡的權限要求影響。
         * - 可以使用的人見 [canManageServerConfig]。
         * - 執行時以指令來源找出所屬存檔的 [ServerConfigCommand]。
         *
         * @param events 提供指令登記時機的伺服器事件來源。
         * @param commands 以指令來源找出所屬存檔的查找。
         */
        fun register(events: ServerEvents, commands: WorldCommands<ServerConfigCommand>) {
            events.onRegisterCommands { dispatcher ->
                dispatcher.register(
                    literal(MinecraftModMetadata.MOD_ID)
                        .then(
                            literal("config")
                                .requires { source -> source.canManageServerConfig() }
                                .then(
                                    literal("reload").executes { context ->
                                        commands.execute(context.source) { it.reload(context.source) }
                                    },
                                )
                                .then(
                                    literal("show").executes { context ->
                                        commands.execute(context.source) { it.show(context.source) }
                                    },
                                )
                                .then(
                                    literal("set").then(
                                        argument(SETTING_ARGUMENT, StringArgumentType.word())
                                            .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestSettings(builder) } }
                                            .executes { context ->
                                                commands.execute(context.source) { it.describe(context.source, StringArgumentType.getString(context, SETTING_ARGUMENT)) }
                                            }
                                            .then(
                                                argument(VALUE_ARGUMENT, StringArgumentType.greedyString())
                                                    .suggests { context, builder ->
                                                        commands.suggest(context.source, builder) {
                                                            it.suggestValues(StringArgumentType.getString(context, SETTING_ARGUMENT), builder)
                                                        }
                                                    }
                                                    .executes { context ->
                                                        commands.execute(context.source) {
                                                            it.change(
                                                                source = context.source,
                                                                id = StringArgumentType.getString(context, SETTING_ARGUMENT),
                                                                input = StringArgumentType.getString(context, VALUE_ARGUMENT),
                                                            )
                                                        }
                                                    },
                                            ),
                                    ),
                                ),
                        ),
                )
            }
        }
    }
}
