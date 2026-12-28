package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlResultKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.ClientCommandFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.OFF_LITERAL
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.ON_LITERAL
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.TOGGLE_LITERAL
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_FAILURE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.suggestMatching
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configSaveFailureMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import com.mojang.brigadier.builder.RequiredArgumentBuilder.argument
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.commands.arguments.ResourceLocationArgument
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.resources.ResourceLocation
import java.util.concurrent.CompletableFuture
import kotlin.uuid.Uuid

/**
 * 註冊客戶端自動操作指令，並在配對的伺服器回覆抵達後提供聊天回饋。
 *
 * @property commandService 處理控制項變更與查詢完成結果的服務。
 * @property displayResolver 取得控制項本地化名稱的解析器。
 */
class AutomaticControlCommand(
    private val commandService: ClientAutomaticControlCommandService,
    private val displayResolver: AutomaticControlDisplayResolver,
) : ClientCommand {
    /** 指令已送出且尚待回覆的聊天回饋資料。 */
    private var pendingFeedback: PendingFeedback? = null

    /**
     * 註冊 command tree 與 ACK 輪詢。只能在 client entrypoint 呼叫一次。
     *
     * @param events 登記用戶端指令的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
        events.onClientTickEnd(::pollCompletion)
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
        literal<S>(AUTOMATIC_CONTROL_SUBCOMMAND).then(
            argument<S, ResourceLocation>(CONTROL_ID_ARGUMENT, ResourceLocationArgument.id())
                .suggests(::suggestControlIds)
                .then(modeLiteral(ON_LITERAL, AutomaticControlCommandMode.ON))
                .then(modeLiteral(OFF_LITERAL, AutomaticControlCommandMode.OFF))
                .then(modeLiteral(TOGGLE_LITERAL, AutomaticControlCommandMode.TOGGLE)),
        ),
    )

    /**
     * 建立指定模式的指令節點。
     *
     * @param name 節點的固定文字。
     * @param mode 節點執行時使用的開關模式。
     * @return 綁定執行回呼的指令節點建構器。
     */
    private fun <S : Any> modeLiteral(name: String, mode: AutomaticControlCommandMode): LiteralArgumentBuilder<S> = literal<S>(name).executes { context ->
        execute(context, mode)
    }

    /**
     * 反轉一個控制項，例如在聊天畫面點擊自動操作狀態 HUD 的一列。
     *
     * - 送出請求與成功時不發聊天訊息，那一列的狀態變化就是回饋。
     * - 失敗時與輸入 `toggle` 指令一樣在聊天欄說明原因。
     *
     * @param controlId 要反轉的控制項識別碼。
     */
    fun toggle(controlId: String) {
        execute(controlId, AutomaticControlCommandMode.TOGGLE, quiet = true)
    }

    /**
     * 執行指令指定的模式。
     *
     * @param context 含控制項識別碼的指令情境。
     * @param mode 要套用的開關模式。
     * @return Brigadier 成功或失敗值。
     */
    private fun execute(
        context: CommandContext<*>,
        mode: AutomaticControlCommandMode,
    ): Int = execute(context.getArgument(CONTROL_ID_ARGUMENT, ResourceLocation::class.java).toString(), mode, quiet = false)

    /**
     * 執行指定模式，並立即回饋本機結果或保存待回覆資料。
     *
     * @param controlId 要更新的控制項識別碼。
     * @param mode 要套用的開關模式。
     * @param quiet 為 true 時送出請求與成功都不發聊天訊息，只回報失敗。
     * @return Brigadier 成功或失敗值。
     */
    private fun execute(controlId: String, mode: AutomaticControlCommandMode, quiet: Boolean): Int = when (val result = commandService.execute(controlId, mode)) {
        is ClientAutomaticControlCommandResult.Updated -> {
            if (!quiet) ClientCommandFeedback.send(updatedMessage(result.controlId, result.previousEnabled, result.enabled))
            COMMAND_SUCCESS
        }
        is ClientAutomaticControlCommandResult.Unchanged -> {
            if (!quiet) ClientCommandFeedback.send(unchangedMessage(result.controlId, result.enabled))
            COMMAND_SUCCESS
        }
        is ClientAutomaticControlCommandResult.Submitted -> {
            pendingFeedback = PendingFeedback(
                requestId = result.requestId,
                controlId = result.controlId,
                previousEnabled = result.previousEnabled,
                requestedEnabled = result.enabled,
                resyncReported = false,
                quiet = quiet,
            )
            if (!quiet) {
                ClientCommandFeedback.send(
                    message = Component.translatable(
                        MinecraftMessageKeys.AUTOMATIC_CONTROL_WAITING,
                        displayResolver.resolve(commandService.ruleModuleId(), result.controlId).label,
                        stateText(result.previousEnabled),
                        stateText(result.enabled),
                    ),
                )
            }
            COMMAND_SUCCESS
        }
        ClientAutomaticControlCommandResult.Pending -> failure(
            message = Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_PENDING),
        )
        ClientAutomaticControlCommandResult.Unavailable -> failure(
            message = Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_UNAVAILABLE),
        )
        is ClientAutomaticControlCommandResult.Unsupported -> failure(
            message = Component.translatable(
                MinecraftMessageKeys.AUTOMATIC_CONTROL_UNSUPPORTED,
                displayResolver.resolve(commandService.ruleModuleId(), result.controlId).label,
            ),
        )
        is ClientAutomaticControlCommandResult.Forced -> failure(
            message = Component.translatable(
                MinecraftMessageKeys.AUTOMATIC_CONTROL_FORCED,
                displayResolver.resolve(commandService.ruleModuleId(), result.controlId).label,
            ),
        )
        is ClientAutomaticControlCommandResult.SaveFailed -> failure(
            message = configSaveFailureMessage(
                settingName = Component.translatable(MinecraftClientConfigScreenKeys.AUTO_SORT_HAND),
                details = result.failure.message,
            ),
        )
        is ClientAutomaticControlCommandResult.PreferenceSyncFailed -> failure(
            message = Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_PREFERENCE_SYNC_FAILED),
        )
        ClientAutomaticControlCommandResult.RoundControlSendFailed -> failure(
            message = Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_SEND_FAILED),
        )
    }

    /**
     * 依顯示登錄順序補全目前可調整的控制項識別碼。
     *
     * @param context Brigadier 傳入的指令情境。此補全不依其內容判斷。
     * @param builder 累積補全建議的建構器。
     * @return 已加入控制項名稱提示的補全結果。
     */
    private fun suggestControlIds(
        context: CommandContext<*>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        displayResolver.resolveAll(commandService.ruleModuleId(), commandService.availableControlIds()).forEach { display ->
            builder.suggestMatching(display.controlId, display.label)
        }
        return builder.buildFuture()
    }

    /**
     * 每個客戶端 tick 檢查此指令送出的請求是否完成。
     *
     * @param client 本次 tick 的客戶端，供回覆目前玩家使用。
     */
    private fun pollCompletion(client: Minecraft) {
        val pending = pendingFeedback ?: return
        val completion = commandService.takeCompletion(pending.requestId, pending.controlId)
        if (completion == null) {
            if (!commandService.isPending(pending.requestId)) {
                pendingFeedback = null
            } else if (!pending.resyncReported && commandService.isResyncing(pending.requestId)) {
                pendingFeedback = pending.copy(resyncReported = true)
                // 重新同步只是進度，安靜的請求不顯示，結果失敗時才在聊天欄顯示。
                if (!pending.quiet) client.player?.displayClientMessage(Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_RESYNCING), false)
            }
            return
        }
        pendingFeedback = null
        val message = when (completion.result) {
            ClientAutomaticControlResultKind.ACCEPTED -> if (pending.quiet) {
                null
            } else {
                updatedMessage(
                    controlId = pending.controlId,
                    previousEnabled = pending.previousEnabled,
                    enabled = completion.enabled ?: pending.requestedEnabled,
                )
            }
            ClientAutomaticControlResultKind.REJECTED -> Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_REJECTED)
            ClientAutomaticControlResultKind.STALE -> Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_STALE)
            ClientAutomaticControlResultKind.UNAVAILABLE -> Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_UNAVAILABLE)
            ClientAutomaticControlResultKind.NOT_APPLIED -> Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_NOT_APPLIED)
            ClientAutomaticControlResultKind.UNCONFIRMED -> Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_UNCONFIRMED)
        }
        message?.let { client.player?.displayClientMessage(it, false) }
    }

    /**
     * 傳送客戶端指令錯誤並回傳 Brigadier 失敗值。
     *
     * @param message 要顯示的錯誤文字。
     * @return Brigadier 失敗值。
     */
    private fun failure(message: Component): Int {
        ClientCommandFeedback.error(message)
        return COMMAND_FAILURE
    }

    /**
     * 建立已套用狀態訊息。
     *
     * @param controlId 更新的控制項識別碼。
     * @param previousEnabled 更新前已確認的狀態。
     * @param enabled 更新後已確認的狀態。
     * @return 帶成功顏色與前後狀態的訊息。
     */
    private fun updatedMessage(controlId: String, previousEnabled: Boolean, enabled: Boolean): MutableComponent = Component.translatable(
        MinecraftMessageKeys.AUTOMATIC_CONTROL_UPDATED,
        displayResolver.resolve(commandService.ruleModuleId(), controlId).label,
        stateText(previousEnabled),
        stateText(enabled),
    ).withStyle(ChatFormatting.GREEN)

    /**
     * 建立狀態未改變訊息。
     *
     * @param controlId 查詢的控制項識別碼。
     * @param enabled 目前已確認的狀態。
     * @return 帶提示顏色的未變更訊息。
     */
    private fun unchangedMessage(controlId: String, enabled: Boolean): MutableComponent = Component.translatable(
        MinecraftMessageKeys.AUTOMATIC_CONTROL_UNCHANGED,
        displayResolver.resolve(commandService.ruleModuleId(), controlId).label,
        stateText(enabled),
    ).withStyle(ChatFormatting.YELLOW)

    /**
     * 建立帶顏色的開啟／關閉文字。
     *
     * @param enabled 是否啟用。
     * @return 對應狀態的本地化文字。
     */
    private fun stateText(enabled: Boolean): MutableComponent = Component.translatable(
        if (enabled) MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_ON else MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_OFF,
    ).withStyle(if (enabled) ChatFormatting.GREEN else ChatFormatting.RED)

    /**
     * 指令送出後等待配對回覆的資料。
     *
     * @property requestId 請求識別碼。
     * @property controlId 正在更新的控制項識別碼。
     * @property previousEnabled 送出時已確認的狀態。
     * @property requestedEnabled 請求要求的狀態。
     * @property resyncReported 是否已提示正在重新同步。
     * @property quiet 成功時是否不發聊天訊息，例如點擊 HUD 送出的請求。
     */
    private data class PendingFeedback(
        val requestId: Uuid,
        val controlId: String,
        val previousEnabled: Boolean,
        val requestedEnabled: Boolean,
        val resyncReported: Boolean,
        val quiet: Boolean,
    )

    private companion object {
        /** `automatic_control` 子指令。 */
        const val AUTOMATIC_CONTROL_SUBCOMMAND = "automatic_control"

        /** 控制 ID argument 名稱。 */
        const val CONTROL_ID_ARGUMENT = "control_id"
    }
}
