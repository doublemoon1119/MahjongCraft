@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ForceEndRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ForcedRoundEndResult
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionParse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.debugOptionErrorMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.debugOptionSuggestions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPlayerTableScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.suggestAsync
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.CancellationException
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import java.util.concurrent.CompletableFuture
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 建立 `/mahjongcraft debug round end [key=value,...]`：強制結束呼叫者目前這一局，讓換局、積棒與局末流程可以反覆驗收。
 *
 * - 本局不結算點數、不判定聽牌、不公開新的手牌，桌上供託留到下一局；之後照正式流程播放結算、開局末規則選擇，再換局或終局。
 * - 選項由這張牌桌的規則宣告，決定下一局的莊家與本場數，例如日麻的 `[dealer=repeat,combo=5]`；沒寫的選項由規則照常決定。
 *   補全依呼叫者的牌桌列出選項，沒有入座時不補。
 * - 只在穩定的摸打階段接受，其他時候回覆原因，對局不變。
 *
 * @property gameRepository 讀取呼叫者牌桌目前的對局。
 * @property moduleRegistry 解析這一局的規則。
 * @property forceEndRound 強制結束本局。
 * @property advanceManager 結束後請求推進，讓局末流程接著進行。
 * @property membershipRepository 供補全解析呼叫者目前入座的牌桌。
 * @property scope 執行補全所需的非同步查詢。
 * @property playerTableScope 解析呼叫者目前入座的牌桌，世界暫停時不結束本局。
 */
class DebugRoundCommand(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val forceEndRound: ForceEndRoundUseCase,
    private val advanceManager: AutomatedAdvanceManager,
    private val membershipRepository: PlayerMembershipRepository,
    private val scope: AppCoroutineScope,
    private val playerTableScope: DebugPlayerTableScope,
) {
    /**
     * 強制結束呼叫者這一局。結束後請求推進；規則失敗時記錄失敗。
     *
     * @param source 指令發起來源。
     * @param optionsText 選項文字；沒寫選項時為 null。
     * @return 指令執行狀態碼。
     */
    private fun endRound(source: CommandSourceStack, optionsText: String?): Int = playerTableScope.runGameplay(source) { tableId, _ ->
        val reply = endRoundAt(tableId = tableId, optionsText = optionsText, gameRepository = gameRepository, moduleRegistry = moduleRegistry, forceEnd = forceEndRound::invoke)
        if (reply.ended) advanceManager.request(tableId)
        reply.ruleFailure?.let { failure ->
            logger.warn(
                "Forced round end at table {} in match {} failed in rule {}: {}",
                tableId,
                failure.matchId,
                failure.ruleModuleId,
                failure.diagnostic,
                failure.failure,
            )
        }
        reply.message
    }

    /**
     * 依呼叫者牌桌的規則補全選項。沒有玩家、沒有入座、沒有對局或規則宣告的參數有誤時不補。
     *
     * @param source 指令發起來源。
     * @param builder 選項引數的補全建構器。
     * @return 非同步補全結果。
     */
    private fun suggestOptions(source: CommandSourceStack, builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        val playerId = source.player?.uuid?.toKotlinUuid() ?: return builder.buildFuture()
        return scope.suggestAsync(builder) {
            val tableId = membershipRepository.getVenueId(playerId)
            val game = tableId?.let { gameRepository.getGame(it) }
            val options = game?.let { optionsOf(moduleRegistry, it).options.getOrNull() }
            if (options == null) builder.build() else debugOptionSuggestions(builder, options.syntax)
        }
    }

    /** 程序常駐的指令子樹與節點名稱。 */
    internal companion object {
        private val logger = mahjongCraftLogger(DebugRoundCommand::class)

        /**
         * 建立強制結束本局的開發指令樹。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return 包含強制結束本局的指令節點。
         */
        fun buildRoundCommand(commands: DebugWorldCommands): LiteralArgumentBuilder<CommandSourceStack> = literal(ROUND_SUBCOMMAND)
            .then(
                literal(END_SUBCOMMAND)
                    .executes { context -> commands.execute(context.source) { it.round.endRound(context.source, optionsText = null) } }
                    .then(
                        argument(OPTIONS_ARGUMENT, StringArgumentType.greedyString())
                            .suggests { context, builder -> commands.suggest(context.source, builder) { it.round.suggestOptions(context.source, builder) } }
                            .executes { context ->
                                commands.execute(context.source) { it.round.endRound(context.source, StringArgumentType.getString(context, OPTIONS_ARGUMENT)) }
                            },
                    ),
            )

        /** 換局測試指令的根 literal。 */
        const val ROUND_SUBCOMMAND: String = "round"

        /** 強制結束本局的 literal。 */
        const val END_SUBCOMMAND: String = "end"

        /** 選項的參數名稱。 */
        const val OPTIONS_ARGUMENT: String = "options"

        /** 本局已強制結束時的回覆。 */
        const val ROUND_ENDED_MESSAGE: String = "The round ends by command; the settlement and the next round follow"
    }
}

/**
 * 強制結束本局的回覆。
 *
 * @property message 回覆給指令發起者的訊息。
 * @property ended 本局已強制結束。
 * @property ruleFailure 規則失敗時要記錄的內容；沒有時為 null。
 */
internal data class RoundEndReply(val message: String, val ended: Boolean = false, val ruleFailure: RoundEndRuleFailure? = null)

/**
 * 強制結束本局時規則的失敗。
 *
 * @property matchId 失敗時的那一場。
 * @property ruleModuleId 失敗的規則；查不到規則時為 null。
 * @property diagnostic 說明。
 * @property failure 規則丟出的失敗；規則換算出不合法的結果時為 null。
 */
internal data class RoundEndRuleFailure(val matchId: Uuid, val ruleModuleId: String?, val diagnostic: String, val failure: Throwable?)

/**
 * 一局的規則與它的強制結束選項。
 *
 * @property ruleModuleId 規則識別碼；查不到規則時為 null。
 * @property options 規則宣告的選項，或查詢與宣告丟出的失敗。
 */
private data class RuleOptions(val ruleModuleId: String?, val options: Result<ForcedRoundEndOptions>)

/**
 * 強制結束 [tableId] 目前這一局。
 *
 * - 先記下載入代數再讀取對局，讀取之後載入代數改變時不結束，請發起者再下一次指令。
 * - 選項依這一局的規則解析；有誤時回覆第一個錯誤與它在選項文字中的位置，不結束本局。
 * - 規則宣告的參數有誤、規則丟出失敗或換算出不合法的結果時，回覆原因並帶上要記錄的失敗。
 *
 * @param tableId 牌桌識別碼。
 * @param optionsText 選項文字；沒寫選項時為 null。
 * @param gameRepository 讀取對局與載入代數。
 * @param moduleRegistry 解析這一局的規則。
 * @param forceEnd 以讀到的對局、載入代數與寫出的參數強制結束本局。
 * @return 回覆。
 */
internal suspend fun endRoundAt(
    tableId: Uuid,
    optionsText: String?,
    gameRepository: GameRepository,
    moduleRegistry: MahjongModuleRegistry,
    forceEnd: suspend (round: Game, loadGeneration: Long, values: Map<String, ForcedRoundEndValue>) -> ForcedRoundEndResult,
): RoundEndReply {
    val loadGeneration = gameRepository.loadGeneration()
    val round = gameRepository.getGame(tableId) ?: return RoundEndReply("Game not found")
    if (gameRepository.loadGeneration() != loadGeneration) return RoundEndReply("The game was reloaded while reading it; run the command again")
    val (ruleModuleId, declared) = optionsOf(moduleRegistry, round)
    val options = declared.getOrElse { failure ->
        val diagnostic = "The rule's forced round end parameters could not be read: ${failure.message}"
        return RoundEndReply(diagnostic, ruleFailure = RoundEndRuleFailure(round.matchId, ruleModuleId, diagnostic, failure))
    }
    val values = when (val parsed = options.syntax.parse(optionsText ?: EMPTY_OPTIONS)) {
        is DebugOptionParse.Parsed -> options.values(parsed.options)
        is DebugOptionParse.Failed -> return RoundEndReply("${debugOptionErrorMessage(parsed.error, options.syntax).string} (at position ${parsed.error.cursor + 1} of the options)")
    }
    return when (val result = forceEnd(round, loadGeneration, values)) {
        ForcedRoundEndResult.Ended -> RoundEndReply(DebugRoundCommand.ROUND_ENDED_MESSAGE, ended = true)
        is ForcedRoundEndResult.Rejected -> RoundEndReply(result.diagnostic)
        is ForcedRoundEndResult.RuleFailed -> RoundEndReply(result.diagnostic, ruleFailure = RoundEndRuleFailure(round.matchId, ruleModuleId, result.diagnostic, result.failure))
    }
}

/**
 * 依 [game] 的規則建立強制結束本局的選項。查詢規則或規則的宣告丟出一般例外時記為失敗；取消與錯誤原樣往外傳。
 *
 * @param moduleRegistry 解析規則。
 * @param game 對局。
 * @return 規則與選項。
 */
private fun optionsOf(moduleRegistry: MahjongModuleRegistry, game: Game): RuleOptions {
    var ruleModuleId: String? = null
    return try {
        val module = moduleRegistry.getModule(game.tableState.config)
        ruleModuleId = module.id
        RuleOptions(ruleModuleId, Result.success(ForcedRoundEndOptions.of(module.forcedRoundEndDeclaration())))
    } catch (failure: CancellationException) {
        throw failure
    } catch (failure: Exception) {
        RuleOptions(ruleModuleId, Result.failure(failure))
    }
}

/** 沒寫選項時解析的選項文字。 */
private const val EMPTY_OPTIONS = "[]"
