package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MinecraftMatchAbortReasonIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.ADMIN_PERMISSION_LEVEL
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_FAILURE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.suggestMatching
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.forCurrentConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.suggestAsync
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasOperatorLevel
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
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
 * `/mahjongcraft table list|abort`：管理員查看與中止進行中的對局，主控台也能使用。
 *
 * - 牌桌位置取自最後已知的位置，其他維度與沒有載入的區塊也查得到。
 * - 中止沿用對局無法繼續時的流程：不結算，玩家回到房間，聊天與牌譜都註明由管理員中止。
 *
 * @property runningTables 查詢進行中的對局。
 * @property descriptions 說明牌桌的文字。
 * @property abortGame 中止對局。
 * @property dataStatus 麻將資料無法讀取時說明原因，不把它當成沒有對局。
 * @property scope 查詢與中止工作的作用域。
 * @property dispatchers 查詢名稱與回覆使用的伺服器主執行緒排程。
 */
class TableAdminCommand(
    private val runningTables: RunningTables,
    private val descriptions: TableDescriptions,
    private val abortGame: AbortGameUseCase,
    private val dataStatus: MahjongDataStatus,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
) {
    /**
     * 列出所有進行中的對局。
     *
     * @param source 已通過權限檢查的指令來源。
     * @return Brigadier 結果碼。麻將資料無法讀取時為 0。
     */
    internal fun list(source: CommandSourceStack): Int = whenAvailable(source) {
        val tables = runningTables.list()
        val message = if (tables.isEmpty()) Component.translatable(MinecraftMessageKeys.TABLE_LIST_EMPTY) else listMessage(tables)
        source.forCurrentConnection()?.sendSuccess({ message }, false)
    }

    /**
     * 中止指令指定的牌桌上的對局。
     *
     * 送出後對局已經結束或換成另一場時不中止。
     *
     * @param context 含有指令來源與牌桌的 Brigadier 情境。
     * @return Brigadier 結果碼。麻將資料無法讀取時為 0。
     */
    internal fun abort(context: CommandContext<CommandSourceStack>): Int {
        val source = context.source
        val token = StringArgumentType.getString(context, TABLE_ARGUMENT)
        return whenAvailable(source) {
            val table = runningTables.list().firstOrNull { it.token == token }
            val aborted = table != null &&
                abortGame.abortWhile(
                    gameId = table.game.id,
                    reasonId = MinecraftMatchAbortReasonIds.ABORTED_BY_ADMINISTRATOR,
                    diagnostic = { "Aborted with a command by ${source.textName}" },
                    eligible = { it.matchId == table.game.matchId },
                )
            val receiver = source.forCurrentConnection() ?: return@whenAvailable
            if (table != null && aborted) {
                receiver.sendSuccess({ Component.translatable(MinecraftMessageKeys.TABLE_ABORTED, descriptions.location(table)) }, true)
            } else {
                receiver.sendFailure(Component.translatable(MinecraftMessageKeys.TABLE_ABORT_NOT_FOUND, token))
            }
        }
    }

    /**
     * 列出進行中的牌桌，作為 `abort <table>` 的補全，tooltip 顯示規則、局數與玩家。
     *
     * @param builder 收集候選並建立建議結果。
     * @return 非同步建立的候選建議。
     */
    internal fun suggestTables(builder: SuggestionsBuilder): CompletableFuture<Suggestions> = scope.suggestAsync(builder) {
        withContext(dispatchers.main) {
            runningTables.list().forEach { table ->
                builder.suggestMatching(table.token, Component.empty().append(descriptions.ruleAndRound(table.game)).append(" · ").append(descriptions.players(table.game)))
            }
            builder.build()
        }
    }

    /**
     * 麻將資料可用時在伺服器主執行緒執行 [action]，否則說明目前無法使用。
     *
     * @param source 指令來源。
     * @param action 要執行的工作。
     * @return 已排入工作時為成功，否則為失敗。
     */
    private fun whenAvailable(source: CommandSourceStack, action: suspend () -> Unit): Int {
        if (!dataStatus.isMahjongAvailable) {
            source.sendFailure(Component.translatable(MinecraftMessageKeys.DATA_UNAVAILABLE))
            return COMMAND_FAILURE
        }
        scope.launch(dispatchers.main) { action() }
        return COMMAND_SUCCESS
    }

    /**
     * 組成進行中對局的清單，每場依序為位置、規則與局數、玩家。
     *
     * @param tables 進行中的牌桌，不是空的。
     * @return 清單訊息。
     */
    private fun listMessage(tables: List<RunningTable>): Component = tables.fold(Component.translatable(MinecraftMessageKeys.TABLE_LIST_TITLE, tables.size)) { message, table ->
        message.append("\n").append(descriptions.location(table).copy().withStyle(ChatFormatting.AQUA))
            .append("\n  ").append(descriptions.ruleAndRound(table.game))
            .append("\n  ").append(descriptions.players(table.game))
    }

    /** 程序層的指令樹登記與指令常數。 */
    companion object {
        /** 牌桌引數名稱。 */
        private const val TABLE_ARGUMENT: String = "table"

        /**
         * 將 `/mahjongcraft table list|abort` 加入每次建立的指令分派器。
         *
         * @param events 提供指令登記時機的伺服器事件來源。
         * @param commands 以指令來源找出所屬存檔的查找。
         */
        fun register(events: ServerEvents, commands: WorldCommands<TableAdminCommand>) {
            events.onRegisterCommands { dispatcher ->
                dispatcher.register(
                    literal(MinecraftModMetadata.MOD_ID)
                        .then(
                            literal("table")
                                .requires { source -> source.hasOperatorLevel(ADMIN_PERMISSION_LEVEL) }
                                .then(literal("list").executes { context -> commands.execute(context.source) { it.list(context.source) } })
                                .then(
                                    literal("abort")
                                        .then(
                                            argument(TABLE_ARGUMENT, StringArgumentType.greedyString())
                                                .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestTables(builder) } }
                                                .executes { context -> commands.execute(context.source) { it.abort(context) } },
                                        ),
                                ),
                        ),
                )
            }
        }
    }
}
