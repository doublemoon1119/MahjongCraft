package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.debug.HistoryDebugKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.text.historyGenerationProgressMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.prefixedConfigMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationStartResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtures
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.scenario.HeadlessHistoryScenarios
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.HistoryOutboxWriter
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.ResourceLocationArgument
import net.minecraft.network.chat.Component
import kotlin.uuid.Uuid

/**
 * 建立 `/mahjongcraft debug history` 的歷史生成、狀態及取消指令。
 *
 * @property controller 管理單一 session 的生成批次。
 * @property writer 驗證非同步回覆仍屬於原存檔 session。
 * @property scope 執行 suspend controller 工作的應用作用域。
 * @property dispatchers 將結果回覆切回伺服器主執行緒。
 */
class DebugHistoryCommand(
    private val controller: HistoryGenerationController,
    private val writer: HistoryOutboxWriter,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
) {
    /**
     * 開始一批有界歷史生成工作。
     *
     * @param context Brigadier 指令內容。
     * @return 指令已接受的結果碼。實際工作於協程中執行。
     */
    private fun generate(context: CommandContext<CommandSourceStack>): Int {
        val scenario = ResourceLocationArgument.getId(context, SCENARIO_ARGUMENT).toString()
        val count = IntegerArgumentType.getInteger(context, COUNT_ARGUMENT)
        return startAndReply(context.source) { session -> controller.start(scenario, count, session) }
    }

    /**
     * 產生一份固定內容的測試牌譜。
     *
     * @param context Brigadier 指令內容。
     * @return 指令已接受的結果碼。實際工作於協程中執行。
     */
    private fun fixture(context: CommandContext<CommandSourceStack>): Int {
        val fixture = ResourceLocationArgument.getId(context, FIXTURE_ARGUMENT).toString()
        return startAndReply(context.source) { session -> controller.startFixture(fixture, session) }
    }

    /**
     * 在目前的寫入 session 開始一批工作。
     *
     * - 沒有寫入 session 時立即回覆儲存不可用並回傳失敗碼。
     * - 有 session 時回傳已接受，在協程中嘗試開始；只在同一個 session 仍有效時，於伺服器主執行緒回覆開始或拒絕的原因。
     *
     * @param source 指令來源。
     * @param start 以 session 開始工作。
     * @return 沒有寫入 session 時為失敗碼，否則為指令已接受的結果碼。
     */
    private fun startAndReply(source: CommandSourceStack, start: suspend (Uuid) -> HistoryGenerationStartResult): Int {
        val session = writer.currentSessionId
        if (session == null) {
            source.sendFailure(message(HistoryDebugKeys.STORAGE_UNAVAILABLE, "History storage is unavailable", ChatFormatting.RED))
            return FAILURE
        }
        scope.launch(dispatchers.main) {
            val result = start(session)
            withContext(dispatchers.main) {
                if (!writer.isCurrentSession(session)) return@withContext
                when (result) {
                    is HistoryGenerationStartResult.Started -> source.sendSuccess({ message(HistoryDebugKeys.STARTED, "History generation started", ChatFormatting.GREEN) }, false)
                    HistoryGenerationStartResult.Busy -> source.sendFailure(message(HistoryDebugKeys.BUSY, "A history generation batch is already running", ChatFormatting.RED))
                    HistoryGenerationStartResult.InvalidScenario -> source.sendFailure(message(HistoryDebugKeys.INVALID_SCENARIO, "Invalid history generation scenario", ChatFormatting.RED))
                    HistoryGenerationStartResult.SessionUnavailable -> source.sendFailure(message(HistoryDebugKeys.STORAGE_UNAVAILABLE, "History storage is unavailable", ChatFormatting.RED))
                    HistoryGenerationStartResult.PolicyRejected -> source.sendFailure(message(HistoryDebugKeys.POLICY_REJECTED, "History generation was rejected by policy", ChatFormatting.RED))
                    HistoryGenerationStartResult.StorageUnavailable -> source.sendFailure(message(HistoryDebugKeys.STORAGE_UNAVAILABLE, "History storage is unavailable", ChatFormatting.RED))
                }
            }
        }
        return SUCCESS
    }

    /**
     * 回報目前批次的完整安全統計。
     *
     * @param context Brigadier 指令內容。
     * @return 指令結果碼。
     */
    private fun status(context: CommandContext<CommandSourceStack>): Int {
        val progress = controller.snapshot()
        if (progress == null) {
            context.source.sendFailure(message(HistoryDebugKeys.NO_BATCH, "There is no active history generation batch", ChatFormatting.RED))
        } else {
            context.source.sendSuccess({ historyGenerationProgressMessage(progress) }, false)
        }
        return if (progress == null) FAILURE else SUCCESS
    }

    /**
     * 要求目前場次完成後停止批次。
     *
     * @param context Brigadier 指令內容。
     * @return 指令結果碼。
     */
    private fun cancel(context: CommandContext<CommandSourceStack>): Int {
        if (!controller.cancel()) {
            context.source.sendFailure(message(HistoryDebugKeys.NO_BATCH, "There is no active history generation batch", ChatFormatting.RED))
            return FAILURE
        }
        context.source.sendSuccess({ message(HistoryDebugKeys.CANCEL_REQUESTED, "History generation cancellation requested", ChatFormatting.YELLOW) }, false)
        return SUCCESS
    }

    /**
     * 建立帶有固定前綴與英文 fallback 的安全回覆。
     *
     * @param key 翻譯鍵。
     * @param fallback 英文 fallback。
     * @param color 回覆顏色。
     * @return 可送出的訊息。
     */
    private fun message(key: String, fallback: String, color: ChatFormatting) = prefixedConfigMessage(Component.translatableWithFallback(key, fallback), color)

    /** 程序常駐的指令子樹與節點名稱。 */
    internal companion object {
        /**
         * 建立可掛入既有 debug root 的歷史指令節點。情境與測試牌譜的補全只用固定目錄，沒有存檔時也可用。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return 歷史指令節點。
         */
        fun build(commands: DebugWorldCommands): LiteralArgumentBuilder<CommandSourceStack> = literal(HISTORY_SUBCOMMAND)
            .then(
                literal(GENERATE_SUBCOMMAND)
                    .then(
                        argument(SCENARIO_ARGUMENT, ResourceLocationArgument.id())
                            .suggests { _, builder -> SharedSuggestionProvider.suggest(HeadlessHistoryScenarios.all.map { it.identifier }, builder) }
                            .then(
                                argument(COUNT_ARGUMENT, IntegerArgumentType.integer(MIN_COUNT, MAX_COUNT))
                                    .executes { context -> commands.execute(context.source) { it.history.generate(context) } },
                            ),
                    ),
            )
            .then(
                literal(FIXTURE_SUBCOMMAND).then(
                    argument(FIXTURE_ARGUMENT, ResourceLocationArgument.id())
                        .suggests { _, builder -> SharedSuggestionProvider.suggest(HistoryFixtures.ALL.map { it.id }, builder) }
                        .executes { context -> commands.execute(context.source) { it.history.fixture(context) } },
                ),
            )
            .then(literal(STATUS_SUBCOMMAND).executes { context -> commands.execute(context.source) { it.history.status(context) } })
            .then(literal(CANCEL_SUBCOMMAND).executes { context -> commands.execute(context.source) { it.history.cancel(context) } })

        /** 歷史生成指令群組名稱。 */
        const val HISTORY_SUBCOMMAND = "history"

        /** 批次生成子指令名稱。 */
        const val GENERATE_SUBCOMMAND = "generate"

        /** 測試牌譜子指令名稱。 */
        const val FIXTURE_SUBCOMMAND = "fixture"

        /** 測試牌譜引數名稱。 */
        const val FIXTURE_ARGUMENT = "fixture"

        /** 進度查詢子指令名稱。 */
        const val STATUS_SUBCOMMAND = "status"

        /** 取消子指令名稱。 */
        const val CANCEL_SUBCOMMAND = "cancel"

        /** 情境引數名稱。 */
        const val SCENARIO_ARGUMENT = "scenario"

        /** 場數引數名稱。 */
        const val COUNT_ARGUMENT = "count"

        /** 最少生成場數。 */
        const val MIN_COUNT = 1

        /** 最多生成場數。 */
        const val MAX_COUNT = 100

        /** Brigadier 成功回傳值。 */
        const val SUCCESS = 1

        /** Brigadier 失敗回傳值。 */
        const val FAILURE = 0
    }
}
