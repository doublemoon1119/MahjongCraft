package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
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
 * - `next`：登記 [PendingGameTransition.SettleExhaustiveDraw]，由自動推進以一般流局結算提前結束本局、播放流局結算演出、
 *   開啟局末規則選擇，再換局。
 * - `combo <count>`：直接設定本場數，連帶決定莊家桌角的積棒支數。
 *
 * 兩者都是為了讓換局與積棒呈現可以被反覆驗收，不必真的打完一整局或連莊多次。
 *
 * @property gameRepository 讀取桌況、登記待進行的流局結算並寫入本場數。
 * @property moduleRegistry 解析這一局的規則，判斷現在能否以一般流局結束本局。
 * @property presentationPublisher 重新發布積棒、供託與局況顯示。
 * @property playerTableScope 解析呼叫者目前入座的桌子。
 */
class DebugRoundCommand(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    private val playerTableScope: DebugPlayerTableScope,
) {
    /**
     * 登記待進行的流局結算，讓正式流程接手結束本局並開下一局。
     *
     * @param source 指令發起來源。
     * @return 指令執行狀態碼。
     */
    private fun advanceToNextRound(source: CommandSourceStack): Int = playerTableScope.runSuspending(source) { tableId, _ ->
        endRoundForNextRound(
            tableId = tableId,
            gameRepository = gameRepository,
            canEndAsExhaustiveDraw = moduleRegistry::canEndAsExhaustiveDraw,
        )
    }

    /**
     * 直接把本場數設成指定值，並重新發布受它影響的呈現。
     *
     * 本場數決定莊家桌角的積棒支數，局況顯示也帶本場數，因此桌上物件與局況顯示一起重新發布，與正式換局
     * 路徑（`AdvanceRoundUseCase`）發布的內容相同。呈現在同一次寫入、仍持有場地時排入；本場數沒有改變時也重新發布。
     *
     * @param source 指令發起來源。
     * @param comboCount 指令參數已驗證的本場數。
     * @return 指令執行狀態碼。
     */
    private fun setComboCount(source: CommandSourceStack, comboCount: Int): Int = playerTableScope.runSuspending(source) { tableId, _ ->
        setComboCount(tableId = tableId, comboCount = comboCount, gameRepository = gameRepository) { written ->
            publishStickPresentation(tableId, written.matchId, written.openingGeneration, written.tableState)
        }
    }

    /**
     * 重新發布桌上物件與局況顯示。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 更新本場數的那一場。
     * @param openingGeneration 更新本場數的那次開局世代。
     * @param state 本場數已更新的權威桌況。
     */
    private fun publishStickPresentation(tableId: Uuid, matchId: Uuid, openingGeneration: Long, state: TableState) {
        presentationPublisher.publishTableSteps(tableId, matchId, openingGeneration, listOf(TableStep(state, emptyList())))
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
 * 登記 [tableId] 待進行的一般流局結算，由正式流程接手結算本局並開下一局。
 *
 * - 對局已結束、本局已結束或已結算、已有待轉移或規則選擇開著時不登記，避免重複結算本局、在同一局重新登記已處理過的轉移，
 *   或讓開著的選擇與登記並存。
 * - 規則現在無法以一般流局結束本局時不登記，例如規則要求牌山先摸完。
 * - 檢查與登記在同一次權威寫入內完成。
 *
 * @param tableId 牌桌識別碼。
 * @param gameRepository 讀取對局並寫入登記。
 * @param canEndAsExhaustiveDraw 規則現在能否以一般流局結束這個桌況。
 * @return 回覆給指令發起者的訊息。
 */
internal suspend fun endRoundForNextRound(
    tableId: Uuid,
    gameRepository: GameRepository,
    canEndAsExhaustiveDraw: (TableState) -> Boolean,
): String = gameRepository.updateGame(tableId) { game ->
    when {
        game == null -> null to "Game not found"
        game.isMatchOver -> game to "The match has already ended"
        game.pendingTransition != null -> game to "A transition is already pending"
        game.pendingRuleDecision != null -> game to "A rule decision is open"
        game.roundCompletion != null -> game to "This round has already been settled"
        game.tableState.turnPhase is TurnPhase.RoundOver -> game to "This round has already ended"
        !canEndAsExhaustiveDraw(game.tableState) -> game to "This rule cannot end the round as an exhaustive draw now"
        else -> game.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw) to
            "The round ends as an exhaustive draw; the next round follows the settlement"
    }
}

/**
 * 把 [tableId] 的本場數設成 [comboCount]，並在同一次寫入、仍持有場地時排入受它影響的呈現。本場數沒有改變時也排入。
 *
 * @param tableId 牌桌識別碼。
 * @param comboCount 新的本場數。
 * @param gameRepository 讀取並寫入對局。
 * @param publish 以寫入後的對局排入呈現，在寫入的釋放回呼中同步執行。
 * @return 回覆給指令發起者的訊息。
 */
internal suspend fun setComboCount(
    tableId: Uuid,
    comboCount: Int,
    gameRepository: GameRepository,
    publish: (Game) -> Unit,
): String {
    val present = { game: Game?, _: Game? -> game?.let { written -> { publish(written) } } }
    val written = gameRepository.updateGameConcluding(gameId = tableId, afterReleased = present, afterUnchanged = present) { game ->
        val current = game ?: return@updateGameConcluding null to null
        val next = current.copy(tableState = current.tableState.copy(comboCount = comboCount))
        next to next
    }.result
    return if (written == null) "Game not found" else "Set the combo count to $comboCount"
}

/**
 * 判斷這個桌況的規則現在能否以一般流局結束本局。
 *
 * @receiver 解析桌況規則的模組登錄表。
 * @param state 目前的桌況。
 * @return 規則現在能算出一般流局結算時為 true。
 */
internal fun MahjongModuleRegistry.canEndAsExhaustiveDraw(state: TableState): Boolean = getModule(state.config).declareExhaustiveDraw(state) != null
