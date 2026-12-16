package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPhase
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugWorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPlayerTableScope
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiMatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.literal

/**
 * 建立 `/mahjongcraft debug match_progression`：正式終局推進 policy 的唯讀決策預覽。
 *
 * 每個情境以呼叫者目前牌桌的玩家身分建立一份只存在於記憶體的 [MatchProgressionContext]——替換分數、
 * 對局長度與局位後交給正式的 [RiichiMatchProgressionPolicy]，把它的決策直接回報給呼叫者。牌桌本身的
 * 權威狀態不會被此指令修改。本類別只使用 [GameRepository] 的查詢方法建立預覽。
 *
 * @property gameRepository 讀取呼叫者目前牌桌的狀態作為情境基礎。
 * @property playerTableScope 解析呼叫者目前入座的桌子。
 */
class DebugProgressionCommand(
    private val gameRepository: GameRepository,
    private val playerTableScope: DebugPlayerTableScope,
) {
    /**
     * 使用執行者目前牌桌的玩家身分建立唯讀情境，回報正式日麻推進策略的決策。
     *
     * @param source 指令發起來源。
     * @param preview 要建立的預覽情境。
     * @return 指令執行狀態碼。
     */
    private fun previewMatchProgression(source: CommandSourceStack, preview: MatchProgressionPreview): Int = playerTableScope.runSuspending(source) { tableId, _ ->
        val current = gameRepository.getTableState(tableId)
            ?: return@runSuspending "Game not found"
        if (current.players.size != RIICHI_PLAYER_COUNT) {
            return@runSuspending "Match progression previews require four players"
        }
        val config = RiichiRuleConfig(gameLength = preview.gameLength)
        val scores = preview.scores(current.dealerIndex)
        val position = preview.position
        val state = current.copy(
            players = current.players.mapIndexed { index, player -> player.copy(score = scores[index]) },
            config = config,
            prevalentWind = position.prevalentWind,
            roundNumber = position.roundNumber,
            roundPosition = position,
        )
        val completion = RoundCompletionSummary(
            outcomeId = "${MinecraftModMetadata.MOD_ID}:debug_match_progression",
            classification = preview.classification,
            beneficiaryPlayerIds = if (preview.dealerIsBeneficiary) setOf(state.dealerPlayerId) else emptySet(),
            transitionDirective = preview.directive,
            settledScoresByPlayerId = state.players.associate { it.id to it.score },
            nextComboCountOverride = null,
        )
        val rankedPlayerIds = state.players
            .sortedWith(compareByDescending<MahjongPlayer> { it.score }.thenBy { it.initialSeatIndex })
            .map { it.id }
        val decision = RiichiMatchProgressionPolicy(config).decide(
            context = MatchProgressionContext(state, completion, rankedPlayerIds),
        )
        "${preview.commandName}: $decision"
    }

    /**
     * 開發用日麻終局推進預覽情境。
     *
     * @property commandName 指令節點名稱。
     * @property gameLength 情境使用的對局長度。
     * @property position 情境的局位。
     * @property directive 本局莊家推進決策。
     * @property classification 本局結果分類。
     * @property dealerIsBeneficiary 是否將莊家列為本局得利者。
     */
    private enum class MatchProgressionPreview(
        val commandName: String,
        val gameLength: RiichiGameLength,
        val position: MatchRoundPosition,
        val directive: RoundTransitionDirective,
        val classification: RoundCompletionClassification = RoundCompletionClassification.WIN,
        val dealerIsBeneficiary: Boolean = false,
    ) {
        /** 東四未達返點，預期南入。 */
        EAST_OVERTIME(
            commandName = "east_overtime",
            gameLength = RiichiGameLength.East,
            position = MatchRoundPosition(3, Wind.EAST, 4),
            directive = RoundTransitionDirective.PassToNextSeat,
        ),

        /** 東四已達返點，預期終局。 */
        EAST_END(
            commandName = "east_end",
            gameLength = RiichiGameLength.East,
            position = MatchRoundPosition(3, Wind.EAST, 4),
            directive = RoundTransitionDirective.PassToNextSeat,
        ),

        /** 南四未達返點，預期西入。 */
        WEST_OVERTIME(
            commandName = "west_overtime",
            gameLength = RiichiGameLength.TwoWinds,
            position = MatchRoundPosition(7, Wind.SOUTH, 4),
            directive = RoundTransitionDirective.PassToNextSeat,
        ),

        /** 延長局達返點，預期驟死終局。 */
        EXTRA_SUDDEN_DEATH(
            commandName = "extra_sudden_death",
            gameLength = RiichiGameLength.East,
            position = MatchRoundPosition(4, Wind.SOUTH, 1, MatchRoundPhase.EXTRA),
            directive = RoundTransitionDirective.PassToNextSeat,
        ),

        /** 延長最後局未達返點，預期強制終局。 */
        EXTRA_LIMIT(
            commandName = "extra_limit",
            gameLength = RiichiGameLength.East,
            position = MatchRoundPosition(7, Wind.SOUTH, 4, MatchRoundPhase.EXTRA),
            directive = RoundTransitionDirective.PassToNextSeat,
        ),

        /** 最後莊家胡牌且達成第一名返點，預期和了止め。 */
        DEALER_AGARI_YAME(
            commandName = "dealer_agari_yame",
            gameLength = RiichiGameLength.East,
            position = MatchRoundPosition(3, Wind.EAST, 4),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIsBeneficiary = true,
        ),

        /** 最後莊家流局聽牌且達成第一名返點，預期聽牌止め。 */
        DEALER_TENPAI_YAME(
            commandName = "dealer_tenpai_yame",
            gameLength = RiichiGameLength.East,
            position = MatchRoundPosition(3, Wind.EAST, 4),
            directive = RoundTransitionDirective.RepeatDealer,
            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
            dealerIsBeneficiary = true,
        ),

        /** 任一玩家低於擊飛門檻，預期立即終局。 */
        BUST(
            commandName = "bust",
            gameLength = RiichiGameLength.East,
            position = MatchRoundPosition(1, Wind.EAST, 2),
            directive = RoundTransitionDirective.PassToNextSeat,
        ),
        ;

        /**
         * 依情境與目前莊家索引建立四位玩家的測試分數。
         *
         * @param dealerIndex 目前莊家在玩家清單中的索引。
         * @return 依座位順序排列的四位玩家分數。
         */
        fun scores(dealerIndex: Int): List<Int> = when (this) {
            EAST_OVERTIME, WEST_OVERTIME, EXTRA_LIMIT -> listOf(29_900, 25_100, 25_000, 20_000)
            EAST_END, EXTRA_SUDDEN_DEATH -> listOf(30_000, 25_000, 25_000, 20_000)
            DEALER_AGARI_YAME, DEALER_TENPAI_YAME -> List(RIICHI_PLAYER_COUNT) { index ->
                if (index == dealerIndex) 30_000 else 23_333
            }
            BUST -> listOf(50_000, 30_100, 20_000, -100)
        }
    }

    /** 程序常駐的指令子樹、指令名稱與玩家數限制。 */
    internal companion object {
        /**
         * 建立不修改權威對局、只預覽終局推進決策的指令樹。日麻的情境放在 `riichi` 底下。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return 包含各預覽情境的指令節點。
         */
        fun buildMatchProgressionCommand(commands: DebugWorldCommands<DebugProgressionCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal(MATCH_PROGRESSION_SUBCOMMAND).then(
            MatchProgressionPreview.entries.fold(literal(RIICHI_ARGUMENT)) { node, preview ->
                node.then(
                    literal(preview.commandName).executes { context ->
                        commands.execute(context.source) { it.previewMatchProgression(context.source, preview) }
                    },
                )
            },
        )

        /** `match_progression` 子指令 literal。 */
        const val MATCH_PROGRESSION_SUBCOMMAND: String = "match_progression"

        /** 日本麻將預覽情境分類 literal。 */
        const val RIICHI_ARGUMENT: String = "riichi"

        /** 內建日麻 progression debug 情境固定使用的玩家數。 */
        const val RIICHI_PLAYER_COUNT: Int = 4
    }
}
