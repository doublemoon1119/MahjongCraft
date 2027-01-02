package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.replyingOnFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.IdentifierArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.serverWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioLoadResult
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.CompletableFuture
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * `/mahjongcraft debug scenario` 在一個存檔中的處理。指令子樹由 [build] 建立，由開發環境的指令入口掛載。
 *
 * @property loader 載入情境與重建演出內容的執行器。
 * @property recovery 對局已結束時先重開再載入，見 [DebugScenarioRecovery]。
 * @property roomService 恢復載入重開對局。
 * @property scope 執行情境載入工作的協程作用域。
 * @property dispatchers 將指令結果切回伺服器主執行緒的分派器。
 */
class DebugScenarioCommand(
    private val loader: DebugGameScenarioLoader,
    private val recovery: DebugScenarioRecovery,
    private val roomService: MahjongTableRoomService,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
) {
    /**
     * 非同步載入指定情境，完成後回到伺服器主執行緒輸出結果。
     *
     * @param context 指令來源與情境 ID 引數。
     * @return 成功排程時為成功值。來源不是玩家時為失敗值，不代表情境已載入成功。
     */
    private fun loadScenario(context: CommandContext<CommandSourceStack>): Int = runScenarioCommand(context) { playerId, scenarioId -> loader.load(playerId, scenarioId) }

    /**
     * 非同步載入指定情境；對局已結束時先以指定座位重開一場，見 [DebugScenarioRecovery]。完成後回到伺服器主執行緒輸出結果。
     *
     * @param context 指令來源、情境 ID 與重開時的座位。
     * @return 已受理時為成功值，不代表情境已載入成功。來源不是玩家或不受理時為失敗值。
     */
    @Suppress("TooGenericExceptionCaught")
    private fun recoverScenario(context: CommandContext<CommandSourceStack>): Int {
        val source = context.source
        val player = runCatching { source.playerOrException }.getOrElse {
            source.sendFailure(Component.literal("This debug scenario requires a player"))
            return FAILURE
        }
        val scenarioId = IdentifierArgument.getId(context, SCENARIO_ID_ARGUMENT).toString()
        val start = DebugScenarioRecovery.MatchStart { seatOrder, matchId, expectedRoom ->
            val outcome = CompletableDeferred<Outcome<Uuid, RoomError>?>()
            withContext(dispatchers.main) {
                roomService.start(player = player, seatOrder = seatOrder, matchId = matchId, expectedRoom = expectedRoom, outcome = outcome)
            }
            outcome.await()
        }
        val seat = IntegerArgumentType.getInteger(context, SEAT_ARGUMENT)
        val request = when (val accepted = recovery.accept(player.uuid.toKotlinUuid(), scenarioId, seat, start)) {
            is DebugScenarioRecovery.Accepted.Request -> accepted.request
            is DebugScenarioRecovery.Accepted.Rejected -> {
                source.sendFailure(Component.literal(accepted.reason))
                return FAILURE
            }
        }
        scope.launch {
            val result = try {
                recovery.load(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DebugScenarioRecoveryResult.Rejected("The scenario load failed, and the table may have changed: ${failure.message}")
            }
            withContext(dispatchers.main) {
                when (result) {
                    is DebugScenarioRecoveryResult.Loaded -> source.sendSuccess(
                        {
                            val suffix = result.restartedMatchId?.let { " after starting match $it" }.orEmpty()
                            Component.literal("Loaded debug scenario: ${result.scenarioId}$suffix")
                        },
                        false,
                    )

                    is DebugScenarioRecoveryResult.Rejected -> source.sendFailure(Component.literal(result.reason))
                }
            }
        }
        return SUCCESS
    }

    /**
     * 非同步重建指定情境的演出內容，檢查實體生成與開局時序。
     *
     * @param context 指令來源、情境 ID 與重建次數。
     * @return 成功排程時為成功值。來源不是玩家時為失敗值，不代表重建已完成。
     */
    private fun stressScenario(context: CommandContext<CommandSourceStack>): Int {
        val presentationCount = IntegerArgumentType.getInteger(context, PRESENTATION_COUNT_ARGUMENT)
        return runScenarioCommand(context) { playerId, scenarioId -> loader.stress(playerId, scenarioId, presentationCount) }
    }

    /**
     * 為自動測試替指定玩家載入情境，與玩家自己下載入指令相同，見 [DebugGameScenarioLoader.load]。
     *
     * @param player 發起的玩家，坐在要載入的牌桌。
     * @param scenarioId 情境識別碼。
     * @return 載入的結果。工作失敗或被取消時以例外完成。
     */
    internal fun load(player: ServerPlayer, scenarioId: String): Deferred<DebugGameScenarioLoadResult> = scope.async {
        loader.load(playerId = player.uuid.toKotlinUuid(), scenarioId = scenarioId)
    }

    /**
     * 為自動測試載入情境並保持局面，見 [DebugGameScenarioLoader.loadHeld]。
     *
     * - 換上之後，在伺服器執行緒確認玩家每張手牌的實體都在伺服器世界中；有缺的牌時拒絕並結束 [hold]，那些牌永遠不會到達用戶端。
     * - 工作沒有執行、失敗或被取消時也結束 [hold]，結果以例外完成。
     *
     * @param player 發起的玩家，坐在要載入的牌桌。
     * @param scenarioId 情境識別碼。
     * @param hold 這次載入使用的持有。
     * @param shape 要求的局面種類。
     * @param expectedMatchId 只換掉這一場，見 [DebugGameScenarioLoader.loadHeld]。
     * @return 載入的結果。
     */
    internal fun loadHeld(
        player: ServerPlayer,
        scenarioId: String,
        hold: DebugScenarioFixtureHold,
        shape: DebugHeldScenarioShape,
        expectedMatchId: Uuid? = null,
    ): Deferred<DebugHeldScenarioOutcome> {
        val result = CompletableDeferred<DebugHeldScenarioOutcome>()
        val job = scope.launch {
            val outcome = when (val loaded = loader.loadHeld(playerId = player.uuid.toKotlinUuid(), scenarioId = scenarioId, hold = hold, shape = shape, expectedMatchId = expectedMatchId)) {
                is DebugHeldScenarioOutcome.Rejected -> loaded
                is DebugHeldScenarioOutcome.Held -> withContext(dispatchers.main) {
                    val missing = loaded.handTileIds.filter { ManagedTileEntityIds.find(player.serverWorld, loaded.matchId, it) == null }
                    if (missing.isEmpty()) {
                        loaded
                    } else {
                        DebugHeldScenarioOutcome.Rejected("Hand tiles have no entity on the server: $missing", committed = true)
                    }
                }
            }
            if (outcome is DebugHeldScenarioOutcome.Rejected) hold.close()
            result.complete(outcome)
        }
        job.invokeOnCompletion { cause ->
            if (!result.isCompleted) {
                hold.close()
                result.completeExceptionally(cause ?: IllegalStateException("The held scenario load ended without a result"))
            }
        }
        return result
    }

    /**
     * 驗證玩家來源，排程情境工作，並在工作完成後輸出結果。工作失敗時回覆失敗，見 [replyingOnFailure]。
     *
     * @param context 指令來源與情境 ID 引數。
     * @param operation 接收玩家 UUID 與情境 ID 的載入或重建工作。
     * @return 成功排程時為成功值。來源不是玩家時為失敗值。
     */
    private fun runScenarioCommand(
        context: CommandContext<CommandSourceStack>,
        operation: suspend (Uuid, String) -> DebugGameScenarioLoadResult,
    ): Int {
        val source = context.source
        val player = runCatching { source.playerOrException }.getOrElse {
            source.sendFailure(Component.literal("This debug scenario requires a player"))
            return FAILURE
        }
        val scenarioId = IdentifierArgument.getId(context, SCENARIO_ID_ARGUMENT).toString()
        scope.launch {
            val result = replyingOnFailure(source, dispatchers) { operation(player.uuid.toKotlinUuid(), scenarioId) }
            withContext(dispatchers.main) {
                when (result) {
                    is DebugGameScenarioLoadResult.Success -> source.sendSuccess(
                        {
                            val suffix = if (result.presentationCount > 1) {
                                " (${result.presentationCount} presentations)"
                            } else {
                                ""
                            }
                            Component.literal("Loaded debug scenario: ${result.scenarioId}$suffix")
                        },
                        false,
                    )

                    is DebugGameScenarioLoadResult.Rejected -> source.sendFailure(Component.literal(result.reason))
                }
            }
        }
        return SUCCESS
    }

    /** 程序常駐的情境指令子樹與節點名稱。 */
    internal companion object {
        /**
         * 建立可掛入既有除錯指令根節點的情境指令節點。列舉與情境 ID 補全只用凍結的情境登錄，沒有存檔時也可用。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @param registry 可供列舉與補全的除錯情境。
         * @return 情境指令節點。
         */
        internal fun build(commands: WorldCommands<DebugScenarioCommand>, registry: DebugGameScenarioRegistry): LiteralArgumentBuilder<CommandSourceStack> = literal(SCENARIO_SUBCOMMAND)
            .then(literal(LIST_SUBCOMMAND).executes { context -> listScenarios(context, registry) })
            .then(
                literal(LOAD_SUBCOMMAND).then(
                    argument(SCENARIO_ID_ARGUMENT, IdentifierArgument.id())
                        .suggests { _, builder -> suggestScenarioIds(builder, registry) }
                        .executes { context -> commands.execute(context.source) { it.loadScenario(context) } }
                        .then(
                            literal(RECOVER_SUBCOMMAND).then(
                                argument(SEAT_ARGUMENT, IntegerArgumentType.integer(0, MAX_SEAT))
                                    .executes { context -> commands.execute(context.source) { it.recoverScenario(context) } },
                            ),
                        ),
                ),
            )
            .then(
                literal(STRESS_SUBCOMMAND).then(
                    argument(SCENARIO_ID_ARGUMENT, IdentifierArgument.id())
                        .suggests { _, builder -> suggestScenarioIds(builder, registry) }
                        .then(
                            argument(PRESENTATION_COUNT_ARGUMENT, IntegerArgumentType.integer(MIN_PRESENTATION_COUNT, MAX_PRESENTATION_COUNT))
                                .executes { context -> commands.execute(context.source) { it.stressScenario(context) } },
                        ),
                ),
            )

        /**
         * 將所有情境 ID 輸出至指令來源。
         *
         * @param context 指令來源與已解析的引數。
         * @param registry 可供列舉的除錯情境。
         * @return 指令成功回傳值。
         */
        private fun listScenarios(context: CommandContext<CommandSourceStack>, registry: DebugGameScenarioRegistry): Int {
            val message = buildString {
                appendLine("Debug scenarios:")
                registry.getAll().forEach { scenario -> appendLine("- ${scenario.id}") }
            }.trimEnd()
            context.source.sendSuccess({ Component.literal(message) }, false)
            return SUCCESS
        }

        /**
         * 依情境登錄內容提供 ID 補全。
         *
         * @param builder 接收符合目前輸入的建議項目。
         * @param registry 可供補全的除錯情境。
         * @return 補全建議的非同步結果。
         */
        private fun suggestScenarioIds(builder: SuggestionsBuilder, registry: DebugGameScenarioRegistry): CompletableFuture<Suggestions> = SharedSuggestionProvider.suggest(registry.getAll().map { it.id }, builder)

        /** 指令成功回傳值。 */
        const val SUCCESS: Int = 1

        /** 指令失敗回傳值。 */
        const val FAILURE: Int = 0

        /** Scenario 指令群組名稱。 */
        const val SCENARIO_SUBCOMMAND: String = "scenario"

        /** 列舉情境的子指令名稱。 */
        const val LIST_SUBCOMMAND: String = "list"

        /** 載入情境的子指令名稱。 */
        const val LOAD_SUBCOMMAND: String = "load"

        /** 對局已結束時先重開再載入的選項名稱。 */
        const val RECOVER_SUBCOMMAND: String = "recover"

        /** 重開時呼叫者座位的引數名稱。 */
        const val SEAT_ARGUMENT: String = "seat"

        /** 座位引數的上限；實際上限是房間人數減一，受理時檢查。 */
        const val MAX_SEAT: Int = 3

        /** 重複重建情境 presentation 的子指令名稱。 */
        const val STRESS_SUBCOMMAND: String = "stress"

        /** 情境 ID 引數名稱。 */
        const val SCENARIO_ID_ARGUMENT: String = "scenario_id"

        /** Presentation 重建次數的引數名稱。 */
        const val PRESENTATION_COUNT_ARGUMENT: String = "presentation_count"

        /** 壓力測試至少執行的 presentation 次數。 */
        const val MIN_PRESENTATION_COUNT: Int = 2

        /** 單次指令允許的 presentation 重建上限。 */
        const val MAX_PRESENTATION_COUNT: Int = 100
    }
}
