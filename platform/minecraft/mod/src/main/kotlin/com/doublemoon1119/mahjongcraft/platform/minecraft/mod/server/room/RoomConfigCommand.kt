package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomConfigScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.suggestAsync
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.gameConfigPresentationText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.roomSettingValuesText
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigChange
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigChanger
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigInputProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomSettingDetails
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.launch
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.CompletableFuture
import kotlin.uuid.toKotlinUuid

/**
 * `/mahjongcraft room config`：查看與修改玩家目前所在房間的設定。
 *
 * - 不帶參數時印出目前設定。訊息裡的可互動文字點擊後，觸發用戶端指令 `/mahjongcraft_client room_config screen`
 *   （[RoomConfigScreenCommand]），開啟設定編輯畫面。
 * - `rule`、`variant`、`set`、`reset` 修改設定，能做到的修改與設定畫面相同，只有房主能用。
 * - `set <設定>` 不帶值時，說明這個設定與可以輸入的值。
 *
 * 規則、玩法、設定與選項都來自規則登記的設定呈現，第三方規則不需要另外支援。輸入的是與語言無關的簡短 ID，補全的
 * tooltip 顯示依玩家語言翻譯的名稱。
 *
 * @property changer 列出可以輸入的規則、玩法與設定。
 * @property selectableRules 伺服器開放的規則，補全只列出這些規則。
 * @property ruleNames 規則名稱，供補全的 tooltip 使用。
 * @property memberCandidateResolver 查詢玩家目前所在房間的設定。
 * @property roomService 顯示與修改房間設定的服務。
 * @property feedbackPublisher 說明單一設定時的回覆。
 * @property scope 查詢房間設定的協程作用域。
 */
class RoomConfigCommand(
    private val changer: RoomConfigChanger,
    private val selectableRules: ServerSelectableRules,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val memberCandidateResolver: RoomMemberCandidateResolver,
    private val roomService: MahjongTableRoomService,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val scope: AppCoroutineScope,
) {
    /**
     * 顯示玩家目前所在房間的完整遊戲設定，訊息本身可點擊開啟編輯畫面。
     *
     * @param source Brigadier 指令來源。
     * @return 沒有玩家來源時為 0；其他情況為 1，結果以訊息回覆。
     */
    internal fun show(source: CommandSourceStack): Int = withPlayer(source, roomService::showConfig)

    /**
     * 修改玩家目前所在房間的設定。
     *
     * @param source Brigadier 指令來源。
     * @param change 要求的修改。
     * @return 沒有玩家來源時為 0；其他情況為 1，結果以訊息回覆。
     */
    internal fun change(source: CommandSourceStack, change: RoomConfigChange): Int = withPlayer(source) { player ->
        roomService.changeConfig(player, change)
    }

    /**
     * 說明目前規則的一個設定。房間裡的每位玩家都能查看。
     *
     * @param context 含有設定文字的指令情境。
     * @return 沒有玩家來源時為 0；其他情況為 1，結果以訊息回覆。
     */
    internal fun describeSetting(context: CommandContext<CommandSourceStack>): Int = withPlayer(context.source) { player ->
        val playerId = player.uuid.toKotlinUuid()
        val token = StringArgumentType.getString(context, SETTING_ARGUMENT)
        scope.launch {
            val config = memberCandidateResolver.roomConfig(playerId)
            val feedback = if (config == null) {
                MinecraftPlayerFeedback.PlayerNotInAnyGame
            } else {
                changer.setting(config, token)?.let(MinecraftPlayerFeedback::ShowRoomSetting)
                    ?: MinecraftPlayerFeedback.RoomConfigInputRejected(RoomConfigInputProblem.UnknownSetting(token))
            }
            feedbackPublisher.publish(playerId, feedback)
        }
    }

    /**
     * 列出伺服器開放的規則，tooltip 顯示規則名稱。
     *
     * @param builder 收集補全候選的 builder。
     * @return 規則候選的 future。
     */
    internal fun suggestRules(builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        val openRules = selectableRules.current()
        changer.ruleTokens().filterValues(openRules::isOpen).forEach { (token, ruleModuleId) ->
            builder.suggestToken(StringArgumentType.escapeIfRequired(token), ruleNames.find(ruleModuleId)?.let(Component::translatable) ?: Component.literal(ruleModuleId))
        }
        return builder.buildFuture()
    }

    /**
     * 列出目前規則的玩法，tooltip 顯示玩法名稱。
     *
     * @param context 含有玩家來源的指令情境。
     * @param builder 收集補全候選的 builder。
     * @return 玩法候選的 future。
     */
    internal fun suggestVariants(context: CommandContext<CommandSourceStack>, builder: SuggestionsBuilder): CompletableFuture<Suggestions> = suggestForRoom(context, builder) { config ->
        changer.variantTokens(config).forEach { (token, variantId) ->
            val name = changer.variantNameTranslationKey(config, variantId)
            builder.suggestToken(StringArgumentType.escapeIfRequired(token), name?.let(Component::translatable) ?: Component.literal(variantId))
        }
        builder.build()
    }

    /**
     * 列出目前可以修改的設定，tooltip 顯示名稱與目前的值。
     *
     * @param context 含有玩家來源的指令情境。
     * @param builder 收集補全候選的 builder。
     * @return 設定候選的 future。
     */
    internal fun suggestSettings(context: CommandContext<CommandSourceStack>, builder: SuggestionsBuilder): CompletableFuture<Suggestions> = suggestForRoom(context, builder) { config ->
        changer.settings(config).filterValues { it.unavailableReasonTranslationKey == null }.forEach { (token, setting) ->
            val tooltip = Component.translatable(setting.nameTranslationKey).append(": ").append(gameConfigPresentationText(setting.value, setting.editor))
            builder.suggestToken(StringArgumentType.escapeIfRequired(token), tooltip)
        }
        builder.build()
    }

    /**
     * 列出設定可以輸入的值，tooltip 顯示選項名稱。整數設定只列出目前的值，tooltip 顯示範圍。多選的設定可以接著列出還沒選的選項。
     * 目前不能修改的設定沒有候選。
     *
     * @param context 含有玩家來源與設定文字的指令情境。
     * @param builder 收集補全候選的 builder。
     * @return 值候選的 future。
     */
    internal fun suggestValues(context: CommandContext<CommandSourceStack>, builder: SuggestionsBuilder): CompletableFuture<Suggestions> = suggestForRoom(context, builder) { config ->
        val current = builder.createOffset(builder.start + builder.remaining.lastIndexOf(' ') + 1)
        val completed = builder.remaining.split(' ').dropLast(1).filter(String::isNotBlank)
        val setting = changer.setting(config, StringArgumentType.getString(context, SETTING_ARGUMENT))
        if (setting != null && setting.unavailableReasonTranslationKey == null) {
            valueSuggestions(setting, completed).forEach { (token, tooltip) -> current.suggestToken(token, tooltip) }
        }
        current.build()
    }

    /**
     * 取得接下來可以輸入的值。
     *
     * @param setting 要修改的設定。
     * @param completed 已經輸入完的值。
     * @return 指令文字與說明。已經輸入完可以有的數量時為空。
     */
    private fun valueSuggestions(setting: RoomSettingDetails, completed: List<String>): Map<String, Component> {
        val editor = setting.editor
        val maximumCount = (editor as? GameConfigEditorSpec.MultiChoice)?.maximumCount ?: 1
        if (completed.size >= maximumCount || (setting.acceptsNone && RoomSettingDetails.NONE_TOKEN in completed)) return emptyMap()
        val none = if (setting.acceptsNone && completed.isEmpty()) mapOf(RoomSettingDetails.NONE_TOKEN to Component.translatable(MinecraftRoomScreenKeys.NONE)) else emptyMap()
        val values = when (editor) {
            GameConfigEditorSpec.BooleanToggle -> mapOf(
                RoomSettingDetails.ON_TOKEN to gameConfigPresentationText(GameConfigPresentationValue.BooleanValue(true)),
                RoomSettingDetails.OFF_TOKEN to gameConfigPresentationText(GameConfigPresentationValue.BooleanValue(false)),
            )
            is GameConfigEditorSpec.IntegerInput -> {
                val number = (setting.value as? GameConfigPresentationValue.IntegerValue)?.number
                if (number == null) emptyMap() else mapOf(number.toString() to roomSettingValuesText(setting))
            }
            is GameConfigEditorSpec.ChoiceEditor ->
                setting.optionIdsByToken
                    .filterKeys { it !in completed }
                    .mapValues { (_, optionId) -> editor.translationKeyFor(optionId)?.let(Component::translatable) ?: Component.literal(optionId) }
        }
        return none + values
    }

    /**
     * 依玩家目前所在房間的設定建立補全。不在房間裡時沒有候選。
     *
     * @param context 含有玩家來源的指令情境。
     * @param builder 收集補全候選的 builder。
     * @param suggest 依房間設定建立補全。
     * @return 候選的 future。
     */
    private fun suggestForRoom(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
        suggest: (GameConfig) -> Suggestions,
    ): CompletableFuture<Suggestions> {
        val player = context.source.player ?: return builder.buildFuture()
        return scope.suggestAsync(builder) { memberCandidateResolver.roomConfig(player.uuid.toKotlinUuid())?.let(suggest) ?: builder.build() }
    }

    /**
     * 加入一個符合目前輸入開頭的候選。
     *
     * @param token 指令文字。
     * @param tooltip 候選的說明。
     */
    private fun SuggestionsBuilder.suggestToken(token: String, tooltip: Component) {
        if (token.startsWith(remaining, ignoreCase = true)) suggest(token, tooltip)
    }

    /**
     * 解析執行指令的玩家，非玩家（例如主控台）執行時直接以指令失敗回應。
     *
     * @param source Brigadier 指令來源。
     * @param action 解析到玩家時要執行的操作。
     * @return 沒有玩家來源時為 0；其他情況為 1。
     */
    private fun withPlayer(source: CommandSourceStack, action: (ServerPlayer) -> Unit): Int {
        val player = source.player ?: return COMMAND_FAILURE
        action(player)
        return COMMAND_SUCCESS
    }

    /** 程序層的指令樹登記與指令常數。 */
    companion object {
        /** 規則引數名稱。 */
        private const val RULE_ARGUMENT: String = "rule"

        /** 玩法引數名稱。 */
        private const val VARIANT_ARGUMENT: String = "variant"

        /** 設定引數名稱。 */
        private const val SETTING_ARGUMENT: String = "setting"

        /** 設定值引數名稱，佔用指令剩下的全部文字。 */
        private const val VALUE_ARGUMENT: String = "value"

        /** Brigadier 成功回傳值。 */
        private const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        private const val COMMAND_FAILURE: Int = 0

        /** 分隔多個設定值的空白。 */
        private val VALUE_SEPARATOR = Regex("\\s+")

        /**
         * 將 `/mahjongcraft room config` 加入每次建立的指令分派器。
         *
         * @param events 提供指令登記時機的伺服器事件來源。
         * @param commands 以指令來源找出所屬存檔的查找。
         */
        fun register(events: ServerEvents, commands: WorldCommands<RoomConfigCommand>) {
            events.onRegisterCommands { dispatcher ->
                dispatcher.register(
                    literal(MinecraftModMetadata.MOD_ID).then(
                        literal("room").then(
                            literal("config")
                                .executes { context -> commands.execute(context.source) { it.show(context.source) } }
                                .then(ruleNode(commands))
                                .then(variantNode(commands))
                                .then(settingNode(commands))
                                .then(literal("reset").executes { context -> commands.execute(context.source) { it.change(context.source, RoomConfigChange.Reset) } }),
                        ),
                    ),
                )
            }
        }

        /**
         * 建立 `rule <規則>`。
         *
         * @param commands 以指令來源找出所屬存檔的查找。
         * @return 指令節點。
         */
        private fun ruleNode(commands: WorldCommands<RoomConfigCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal("rule").then(
            argument(RULE_ARGUMENT, StringArgumentType.string())
                .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestRules(builder) } }
                .executes { context ->
                    commands.execute(context.source) { it.change(context.source, RoomConfigChange.Rule(StringArgumentType.getString(context, RULE_ARGUMENT))) }
                },
        )

        /**
         * 建立 `variant <玩法>`。
         *
         * @param commands 以指令來源找出所屬存檔的查找。
         * @return 指令節點。
         */
        private fun variantNode(commands: WorldCommands<RoomConfigCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal("variant").then(
            argument(VARIANT_ARGUMENT, StringArgumentType.string())
                .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestVariants(context, builder) } }
                .executes { context ->
                    commands.execute(context.source) { it.change(context.source, RoomConfigChange.Variant(StringArgumentType.getString(context, VARIANT_ARGUMENT))) }
                },
        )

        /**
         * 建立 `set <設定> [值]`。
         *
         * @param commands 以指令來源找出所屬存檔的查找。
         * @return 指令節點。
         */
        private fun settingNode(commands: WorldCommands<RoomConfigCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal("set").then(
            argument(SETTING_ARGUMENT, StringArgumentType.string())
                .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestSettings(context, builder) } }
                .executes { context -> commands.execute(context.source) { it.describeSetting(context) } }
                .then(
                    argument(VALUE_ARGUMENT, StringArgumentType.greedyString())
                        .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestValues(context, builder) } }
                        .executes { context ->
                            val change = RoomConfigChange.Setting(
                                token = StringArgumentType.getString(context, SETTING_ARGUMENT),
                                values = StringArgumentType.getString(context, VALUE_ARGUMENT).trim().split(VALUE_SEPARATOR),
                            )
                            commands.execute(context.source) { it.change(context.source, change) }
                        },
                ),
        )
    }
}
