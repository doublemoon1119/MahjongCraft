package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPlayerTableScope
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import kotlin.uuid.Uuid

/**
 * 建立 `/mahjongcraft debug round`：直接操作呼叫者目前這一局的推進與本場數。
 *
 * - `next`：把對局推進到下一局。以正式的 [DeclareExhaustiveDrawUseCase] 讓本局以流局收尾（因此會寫入
 *   正式的回合結算摘要與分數），再登記 [PendingGameTransition.AdvanceRound]，由平台心跳跟正常遊玩一樣
 *   呼叫連莊／過莊用例——實際開新局的是正式流程，指令只負責把本局提前結束。與正常流局唯一的差別是不播
 *   流局結算演出，呼叫端要驗收的是換局本身，不需要先等演出播完。
 * - `combo <count>`：直接設定本場數，連帶決定莊家桌角的積棒支數。
 *
 * 兩者都是為了讓換局與積棒呈現可以被反覆驗收，不必真的打完一整局或連莊多次。
 *
 * @property gameRepository 讀取桌況、登記待進行的換局並寫入本場數。
 * @property declareExhaustiveDrawUseCase 正式的流局結算用例。
 * @property snapshotSynchronizer 本場數變更後同步快照給觀察中的玩家。
 * @property presentationPublisher 重新發布積棒、供託與局況顯示。
 * @property playerTableScope 解析呼叫者目前入座的桌子。
 */
class DebugRoundCommand(
    private val gameRepository: GameRepository,
    private val declareExhaustiveDrawUseCase: DeclareExhaustiveDrawUseCase,
    private val snapshotSynchronizer: GameSnapshotSynchronizer,
    private val presentationPublisher: GamePresentationPublisher,
    private val playerTableScope: DebugPlayerTableScope,
) {
    /**
     * 以流局結束本局，並登記換局讓正式流程接手開下一局。提交通知丟出的嚴重錯誤在換局登記完成後才丟出，
     * 見 [deferringCommitFailures]。
     *
     * @param source 指令發起來源。
     * @return 指令執行狀態碼。
     */
    private fun advanceToNextRound(source: CommandSourceStack): Int = playerTableScope.runSuspending(source) { tableId, _ ->
        endRoundForNextRound(
            tableId = tableId,
            gameRepository = gameRepository,
            declareExhaustiveDraw = { id -> declareExhaustiveDrawUseCase(id) },
        )
    }

    /**
     * 直接把本場數設成指定值，並重新發布受它影響的呈現。
     *
     * 本場數決定莊家桌角的積棒支數，局況顯示也帶本場數，因此桌上物件與局況顯示一起重新發布，與正式換局
     * 路徑（`AdvanceRoundUseCase`）發布的內容相同。
     *
     * @param source 指令發起來源。
     * @param comboCount 指令參數已驗證的本場數。
     * @return 指令執行狀態碼。
     */
    private fun setComboCount(source: CommandSourceStack, comboCount: Int): Int = playerTableScope.runSuspending(source) { tableId, _ ->
        val state = gameRepository.updateGame(tableId) { game ->
            val current = game?.tableState ?: return@updateGame null to null
            val updated = current.copy(comboCount = comboCount)
            game.copy(tableState = updated) to updated
        } ?: return@runSuspending "Game not found"
        snapshotSynchronizer.syncAll(tableId)
        publishStickPresentation(tableId, state)
        "Set the combo count to $comboCount"
    }

    /**
     * 重新發布桌上物件與局況顯示。
     *
     * @param tableId 牌桌識別碼。
     * @param state 本場數已更新的權威桌況。
     */
    private fun publishStickPresentation(tableId: Uuid, state: TableState) {
        presentationPublisher.publishTableSteps(tableId, listOf(TableStep(state, emptyList())))
    }

    /** 程序常駐的指令子樹、節點名稱與本場數範圍。 */
    internal companion object {
        /**
         * 建立操作換局與本場數的開發指令樹。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return 包含換局及本場數設定的指令節點。
         */
        fun buildRoundCommand(commands: DebugWorldCommands): LiteralArgumentBuilder<CommandSourceStack> = literal(ROUND_SUBCOMMAND)
            .then(literal(NEXT_SUBCOMMAND).executes { context -> commands.execute(context.source) { it.round.advanceToNextRound(context.source) } })
            .then(
                literal(COMBO_SUBCOMMAND).then(
                    argument(COUNT_ARGUMENT, IntegerArgumentType.integer(MIN_COMBO_COUNT, MAX_COMBO_COUNT))
                        .executes { context ->
                            commands.execute(context.source) { it.round.setComboCount(context.source, IntegerArgumentType.getInteger(context, COUNT_ARGUMENT)) }
                        },
                ),
            )

        /** 換局測試指令的根 literal。 */
        const val ROUND_SUBCOMMAND: String = "round"

        /** 推進到下一局的 literal。 */
        const val NEXT_SUBCOMMAND: String = "next"

        /** 設定本場數的 literal。 */
        const val COMBO_SUBCOMMAND: String = "combo"

        /** 本場數的參數名稱。 */
        const val COUNT_ARGUMENT: String = "count"

        /** 可設定的最小本場數。 */
        const val MIN_COMBO_COUNT: Int = 0

        /** 可設定的最大本場數。足以涵蓋積棒疊到多層的呈現驗收。 */
        const val MAX_COMBO_COUNT: Int = 99
    }
}

/**
 * 以流局結束 [tableId] 的本局，並登記換局讓正式流程接手開下一局。
 *
 * 流局與換局登記在同一個提交後錯誤延後範圍內：提交通知丟出嚴重錯誤時，先登記換局再往外丟，見 [deferringCommitFailures]。
 *
 * @param tableId 牌桌識別碼。
 * @param gameRepository 讀取對局並寫入換局登記。
 * @param declareExhaustiveDraw 以流局結算本局。
 * @return 回覆給指令發起者的訊息。
 */
internal suspend fun endRoundForNextRound(
    tableId: Uuid,
    gameRepository: GameRepository,
    declareExhaustiveDraw: suspend (Uuid) -> Outcome<*, *>,
): String = deferringCommitFailures {
    if (gameRepository.getTableState(tableId) == null) return@deferringCommitFailures "Game not found"
    if (declareExhaustiveDraw(tableId) !is Outcome.Success) {
        return@deferringCommitFailures "This rule does not support an exhaustive draw settlement"
    }
    gameRepository.updateGame(tableId) { game ->
        game?.copy(pendingTransition = PendingGameTransition.AdvanceRound) to Unit
    }
    "Ended the round as an exhaustive draw; the next round starts on the next tick"
}
