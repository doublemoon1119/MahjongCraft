package com.doublemoon1119.mahjongcraft.rules.riichi.logic

import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPhase
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundTransition
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiScoreConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** [RiichiMatchProgressionPolicy] 的南入、西入、驟死、和了止め與擊飛測試。 */
class RiichiMatchProgressionPolicyTest {
    /** 東四過莊且第一名未達返點時，應進入 EXTRA 南一。 */
    @Test
    fun `east four below target advances to extra south one`() {
        val context = context(RiichiGameLength.East, 4, Wind.EAST, MatchRoundPhase.REGULAR, listOf(29_900, 25_100, 25_000, 20_000))

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(
                transition = MatchRoundTransition.AdvanceTo(MatchRoundPosition(4, Wind.SOUTH, 1, MatchRoundPhase.EXTRA)),
            ),
            actual = policy(context).decide(context),
        )
    }

    /** 東四過莊且第一名已達返點時，應直接終局。 */
    @Test
    fun `east four at target ends match`() {
        val context = context(RiichiGameLength.East, 4, Wind.EAST, MatchRoundPhase.REGULAR, listOf(30_000, 25_000, 25_000, 20_000))

        assertEquals(
            expected = MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.TARGET_SCORE_REACHED),
            actual = policy(context).decide(context),
        )
    }

    /** 南四過莊且第一名未達返點時，半莊應西入。 */
    @Test
    fun `south four below target advances to extra west one`() {
        val context = context(RiichiGameLength.TwoWinds, 8, Wind.SOUTH, MatchRoundPhase.REGULAR, listOf(29_900, 25_100, 25_000, 20_000))

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(
                transition = MatchRoundTransition.AdvanceTo(MatchRoundPosition(8, Wind.WEST, 1, MatchRoundPhase.EXTRA)),
            ),
            actual = policy(context).decide(context),
        )
    }

    /** 延長局任一結算後第一名達返點，即使尚未到上限也應驟死終局。 */
    @Test
    fun `extra round target uses sudden death`() {
        val context = context(RiichiGameLength.East, 5, Wind.SOUTH, MatchRoundPhase.EXTRA, listOf(30_100, 25_000, 24_900, 20_000))

        assertEquals(
            expected = MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.TARGET_SCORE_REACHED),
            actual = policy(context).decide(context),
        )
    }

    /** 東風戰延長至南四仍無人達返點時，不得二次延長。 */
    @Test
    fun `extra round limit forces match end`() {
        val context = context(RiichiGameLength.East, 8, Wind.SOUTH, MatchRoundPhase.EXTRA, listOf(29_900, 25_100, 25_000, 20_000))

        assertEquals(
            expected = MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.EXTRA_ROUND_LIMIT_REACHED),
            actual = policy(context).decide(context),
        )
    }

    /** 原定最後局莊家居首、達返點且應連莊時，固定套用和了止め／聽牌止め。 */
    @Test
    fun `dealer top finish ends instead of repeating final regular round`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 4,
            prevalentWind = Wind.EAST,
            phase = MatchRoundPhase.REGULAR,
            scores = listOf(25_000, 24_000, 21_000, 30_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 3,
            rankedIndices = listOf(3, 0, 1, 2),
        )

        assertEquals(
            expected = MatchProgressionDecision.EndMatch(RiichiMatchEndReasonIds.DEALER_TOP_FINISH),
            actual = policy(context).decide(context),
        )
    }

    /** 原定最後局莊家和牌連莊並居首，但未達返點時，不終局而是繼續連莊。 */
    @Test
    fun `dealer top below the target repeats the final regular round`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 4,
            prevalentWind = Wind.EAST,
            phase = MatchRoundPhase.REGULAR,
            scores = listOf(24_000, 23_000, 24_000, 29_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 3,
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound),
            actual = policy(context).decide(context),
        )
    }

    /** 延長局包含莊家的雙響，只有子家達返點並居首時，莊家連莊優先。 */
    @Test
    fun `extra round double ron with the dealer repeats when only a non-dealer reaches the target`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 6,
            prevalentWind = Wind.SOUTH,
            phase = MatchRoundPhase.EXTRA,
            scores = listOf(24_000, 26_000, 32_000, 18_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 1,
            beneficiaryIndices = listOf(1, 2),
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound),
            actual = policy(context).decide(context),
        )
    }

    /** 延長局荒牌流局莊家聽牌連莊時，子家靠不聽罰符達返點也不終局。 */
    @Test
    fun `extra round dealer tenpai repeats when a non-dealer reaches the target through noten payments`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 6,
            prevalentWind = Wind.SOUTH,
            phase = MatchRoundPhase.EXTRA,
            scores = listOf(23_500, 26_500, 30_500, 19_500),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 1,
            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
            beneficiaryIndices = listOf(1, 2),
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound),
            actual = policy(context).decide(context),
        )
    }

    /** 延長最後局莊家連莊且未居首時重打同一局，不以延長局數用完終局。 */
    @Test
    fun `extra last round repeats while the dealer keeps the seat`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 8,
            prevalentWind = Wind.SOUTH,
            phase = MatchRoundPhase.EXTRA,
            scores = listOf(29_000, 25_000, 24_000, 22_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 3,
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound),
            actual = policy(context).decide(context),
        )
    }

    /** 延長局莊家本人連莊並以達返點居首時，套用和了止め終局。 */
    @Test
    fun `extra round dealer top finish ends the match`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 6,
            prevalentWind = Wind.SOUTH,
            phase = MatchRoundPhase.EXTRA,
            scores = listOf(22_000, 31_000, 27_000, 20_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 1,
        )

        assertEquals(
            expected = MatchProgressionDecision.EndMatch(RiichiMatchEndReasonIds.DEALER_TOP_FINISH),
            actual = policy(context).decide(context),
        )
    }

    /** 原定最後局包含莊家的雙響，只有子家達返點並居首時，莊家連莊優先。 */
    @Test
    fun `final regular round double ron with the dealer repeats when only a non-dealer reaches the target`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 4,
            prevalentWind = Wind.EAST,
            phase = MatchRoundPhase.REGULAR,
            scores = listOf(31_000, 24_000, 20_000, 25_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 3,
            beneficiaryIndices = listOf(3, 0),
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound),
            actual = policy(context).decide(context),
        )
    }

    /** 原定最後局的途中流局即使連莊，也不得誤套用和了止め。 */
    @Test
    fun `abortive draw does not trigger dealer top finish`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 4,
            prevalentWind = Wind.EAST,
            phase = MatchRoundPhase.REGULAR,
            scores = listOf(25_000, 24_000, 21_000, 30_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 3,
            rankedIndices = listOf(3, 0, 1, 2),
            classification = RoundCompletionClassification.ABORTIVE_DRAW,
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound),
            actual = policy(context).decide(context),
        )
    }

    /** 原定最後局強制結束本局即使連莊，也不得誤套用和了止め。 */
    @Test
    fun `forced round end does not trigger dealer top finish`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 4,
            prevalentWind = Wind.EAST,
            phase = MatchRoundPhase.REGULAR,
            scores = listOf(25_000, 24_000, 21_000, 30_000),
            directive = RoundTransitionDirective.RepeatDealer,
            dealerIndex = 3,
            rankedIndices = listOf(3, 0, 1, 2),
            classification = RoundCompletionClassification.FORCED_END,
            beneficiaryIndices = emptyList(),
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound),
            actual = policy(context).decide(context),
        )
    }

    /** 自訂返點必須直接控制是否進入延長賽，不得使用另一份隱藏常數。 */
    @Test
    fun `custom minimum points controls overtime`() {
        val context = context(RiichiGameLength.East, 4, Wind.EAST, MatchRoundPhase.REGULAR, listOf(34_000, 25_000, 21_000, 20_000))
        val customPolicy = RiichiMatchProgressionPolicy(
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East, scoreConfig = RiichiScoreConfig(minPointsToWin = 35_000)),
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(
                transition = MatchRoundTransition.AdvanceTo(MatchRoundPosition(4, Wind.SOUTH, 1, MatchRoundPhase.EXTRA)),
            ),
            actual = customPolicy.decide(context),
        )
    }

    /** 荒牌流局、途中流局與強制結束本局即使過莊，本場數仍繼續累加。 */
    @Test
    fun `draws and forced round ends that advance the dealer continue the combo`() {
        listOf(
            RoundCompletionClassification.EXHAUSTIVE_DRAW,
            RoundCompletionClassification.ABORTIVE_DRAW,
            RoundCompletionClassification.FORCED_END,
        ).forEach { classification ->
            val context = context(
                gameLength = RiichiGameLength.East,
                roundNumber = 2,
                prevalentWind = Wind.EAST,
                phase = MatchRoundPhase.REGULAR,
                scores = listOf(25_000, 25_000, 25_000, 25_000),
                classification = classification,
            )

            assertEquals(
                expected = MatchProgressionDecision.ContinueMatch(
                    transition = MatchRoundTransition.AdvanceTo(
                        nextPosition = MatchRoundPosition(2, Wind.EAST, 3),
                        continuesCombo = true,
                    ),
                ),
                actual = policy(context).decide(context),
            )
        }
    }

    /** 子家和牌過莊時本場數歸零。 */
    @Test
    fun `non-dealer win resets the combo`() {
        val context = context(RiichiGameLength.East, 2, Wind.EAST, MatchRoundPhase.REGULAR, listOf(25_000, 25_000, 25_000, 25_000))

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(
                transition = MatchRoundTransition.AdvanceTo(
                    nextPosition = MatchRoundPosition(2, Wind.EAST, 3),
                    continuesCombo = false,
                ),
            ),
            actual = policy(context).decide(context),
        )
    }

    /** 原定最後局流局過莊進入延長局時，本場數仍繼續累加。 */
    @Test
    fun `final regular round draw into extra round continues the combo`() {
        val context = context(
            gameLength = RiichiGameLength.East,
            roundNumber = 4,
            prevalentWind = Wind.EAST,
            phase = MatchRoundPhase.REGULAR,
            scores = listOf(29_900, 25_100, 25_000, 20_000),
            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
        )

        assertEquals(
            expected = MatchProgressionDecision.ContinueMatch(
                transition = MatchRoundTransition.AdvanceTo(
                    nextPosition = MatchRoundPosition(4, Wind.SOUTH, 1, MatchRoundPhase.EXTRA),
                    continuesCombo = true,
                ),
            ),
            actual = policy(context).decide(context),
        )
    }

    /** 擊飛優先於返點、連莊與延長判定。 */
    @Test
    fun `bust ends match before overtime decisions`() {
        val context = context(RiichiGameLength.East, 2, Wind.EAST, MatchRoundPhase.REGULAR, listOf(50_000, 30_100, 20_000, -100))

        assertEquals(
            expected = MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.PLAYER_BUSTED),
            actual = policy(context).decide(context),
        )
    }

    /**
     * 依測試情境的規則設定建立對局進程政策。
     *
     * @param context 測試用進程上下文。
     * @return 使用該上下文規則配置的政策。
     */
    private fun policy(context: MatchProgressionContext): RiichiMatchProgressionPolicy = RiichiMatchProgressionPolicy(context.tableState.config as RiichiRuleConfig)

    /**
     * 建立指定局位、分數、莊家決策與權威排行的對局進程情境。
     *
     * @param gameLength 對局長度。
     * @param roundNumber 從 1 開始的局數。
     * @param prevalentWind 場風。
     * @param phase 一般局或延長局階段。
     * @param scores 依玩家順序排列的分數。
     * @param directive 莊家的續局決策。
     * @param dealerIndex 莊家在玩家清單中的索引。
     * @param rankedIndices 依排名排列的玩家索引。
     * @param classification 本局結束分類。
     * @param beneficiaryIndices 本局受益玩家索引。
     * @return 對應設定的進程判斷輸入。
     */
    private fun context(
        gameLength: RiichiGameLength,
        roundNumber: Int,
        prevalentWind: Wind,
        phase: MatchRoundPhase,
        scores: List<Int>,
        directive: RoundTransitionDirective = RoundTransitionDirective.PassToNextSeat,
        dealerIndex: Int = 0,
        rankedIndices: List<Int> = scores.indices.sortedWith(compareByDescending<Int> { scores[it] }.thenBy { it }),
        classification: RoundCompletionClassification = RoundCompletionClassification.WIN,
        beneficiaryIndices: List<Int> = if (directive == RoundTransitionDirective.RepeatDealer) listOf(dealerIndex) else emptyList(),
    ): MatchProgressionContext {
        val players = scores.mapIndexed { index, score ->
            FakeMahjongPlayerFactory.create(initialSeat = Wind.entries[index]).copy(score = score)
        }
        val baseState = FakeRiichiTableStateFactory.create(
            players = players,
            dealerPlayerId = players[dealerIndex].id,
            config = RiichiRuleConfig(gameLength = gameLength),
            prevalentWind = prevalentWind,
            roundNumber = roundNumber,
        )
        val state = baseState.copy(
            roundPosition = MatchRoundPosition(roundNumber - 1, prevalentWind, (roundNumber - 1) % 4 + 1, phase),
        )
        return progressionContext(state, directive, rankedIndices, classification, beneficiaryIndices)
    }

    /**
     * 由桌況建立最小完整的本局摘要與權威排名。
     *
     * @param state 已結算的桌況。
     * @param directive 本局續局決策。
     * @param rankedIndices 依排名排列的玩家索引。
     * @param classification 本局結束分類。
     * @param beneficiaryIndices 本局受益玩家索引。
     * @return 進程判斷所需的上下文。
     */
    private fun progressionContext(
        state: TableState,
        directive: RoundTransitionDirective,
        rankedIndices: List<Int>,
        classification: RoundCompletionClassification,
        beneficiaryIndices: List<Int>,
    ): MatchProgressionContext = MatchProgressionContext(
        tableState = state,
        completion = RoundCompletionSummary(
            outcomeId = if (classification == RoundCompletionClassification.FORCED_END) RoundConclusion.ForcedEnd.OUTCOME_ID else "test:round_completed",
            classification = classification,
            beneficiaryPlayerIds = beneficiaryIndices.mapTo(mutableSetOf()) { state.players[it].id },
            transitionDirective = directive,
            settledScoresByPlayerId = state.players.associate { it.id to it.score },
            nextComboCountOverride = null,
        ),
        rankedPlayerIds = rankedIndices.map { state.players[it].id },
    )
}
