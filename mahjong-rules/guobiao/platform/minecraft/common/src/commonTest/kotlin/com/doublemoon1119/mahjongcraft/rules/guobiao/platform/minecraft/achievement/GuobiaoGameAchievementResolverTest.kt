package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.testing.bundledMatchRanks
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證 [GuobiaoGameAchievementResolver] 從國標麻將和牌番種與終局事實判定的成果。 */
class GuobiaoGameAchievementResolverTest {
    /** 有專屬成果的番種各自取得成果。沒有專屬成果的番種不產生成果。 */
    @Test
    fun `fans with their own achievements credit the winner`() {
        val game = guobiaoGame()
        val winner = game.tableState.players.first()

        val result = resolve(game, win(winner.id, GuobiaoFanType.BigThreeDragons, GuobiaoFanType.FullFlush, GuobiaoFanType.DragonPung))

        assertEquals(mapOf(winner.id to setOf(GuobiaoAchievementIds.BIG_THREE_DRAGONS, GuobiaoAchievementIds.FULL_FLUSH)), result)
    }

    /** 每一種有專屬成果的番種都對應到自己的成果。 */
    @Test
    fun `every fans with an achievement maps to it`() {
        val game = guobiaoGame()
        val winner = game.tableState.players.first()
        val expected = mapOf(
            GuobiaoFanType.BigFourWinds to GuobiaoAchievementIds.BIG_FOUR_WINDS,
            GuobiaoFanType.BigThreeDragons to GuobiaoAchievementIds.BIG_THREE_DRAGONS,
            GuobiaoFanType.AllGreen to GuobiaoAchievementIds.ALL_GREEN,
            GuobiaoFanType.NineGates to GuobiaoAchievementIds.NINE_GATES,
            GuobiaoFanType.FourKongs to GuobiaoAchievementIds.FOUR_KONGS,
            GuobiaoFanType.SevenShiftedPairs to GuobiaoAchievementIds.SEVEN_SHIFTED_PAIRS,
            GuobiaoFanType.ThirteenOrphans to GuobiaoAchievementIds.THIRTEEN_ORPHANS,
            GuobiaoFanType.FullFlush to GuobiaoAchievementIds.FULL_FLUSH,
            GuobiaoFanType.GreaterHonorsAndKnittedTiles to GuobiaoAchievementIds.GREATER_HONORS_AND_KNITTED_TILES,
            GuobiaoFanType.KnittedStraight to GuobiaoAchievementIds.KNITTED_STRAIGHT,
            GuobiaoFanType.ChickenHand to GuobiaoAchievementIds.CHICKEN_HAND,
        )

        expected.forEach { (type, achievement) ->
            assertEquals(mapOf(winner.id to setOf(achievement)), resolve(game, win(winner.id, type)), "unexpected achievements for $type")
        }
    }

    /** 正常打完的對局讓每位完成的玩家解鎖國標麻將頁籤。中途中止不授予。 */
    @Test
    fun `completed matches unlock the tab and aborted matches do not`() {
        val game = guobiaoGame()
        val scores = game.tableState.players.associate { it.id to it.score }

        val completed = resolve(game, HistoryFact.MatchCompleted(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED, scores, bundledMatchRanks(game.tableState)))
        val aborted = resolve(game, HistoryFact.MatchAborted("mahjongcraft:table_missing"))

        assertEquals(game.tableState.players.associate { it.id to setOf(GuobiaoAchievementIds.MATCH_COMPLETED) }, completed)
        assertTrue(aborted.isEmpty())
    }

    /**
     * 以國標麻將 resolver 判定單一測試事實。
     *
     * @param game 要判定的對局。
     * @param fact 要加入歷史資料的事實。
     * @return 玩家 UUID 對應的成果 ID 集合。
     */
    private fun resolve(game: Game, fact: HistoryFact): Map<Uuid, Set<String>> {
        val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val committedFacts = CommittedGameFacts(
            venueId = game.id,
            previousGame = game,
            game = game,
            facts = listOf(HistoryEventDraft(null, fact)),
        )
        val batch = GameEventProjector(modules).projectBatch(committedFacts) ?: return emptyMap()
        return GuobiaoGameAchievementResolver().resolve(batch)
    }

    /**
     * 建立四人國標麻將測試對局。
     *
     * @return 測試對局。
     */
    private fun guobiaoGame(): Game {
        val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind -> FakeMahjongPlayerFactory.create(initialSeat = wind) }
        return Game(FakeTableStateFactory.create(players = players, config = GuobiaoRuleConfig()), GameFlowConfig())
    }

    /**
     * 建立自摸和牌的結算事實，番數欄位列出指定番種。
     *
     * @param winnerId 和牌玩家 UUID。
     * @param types 成立的番種。
     * @return 對應的和牌歷史事實。
     */
    private fun win(winnerId: Uuid, vararg types: GuobiaoFanType) = HistoryFact.WinSettled(
        outcomeId = BuiltInRoundOutcomeIds.TSUMO,
        winDetails = listOf(
            element = HistoryWinDetails(
                playerId = winnerId,
                detailFields = listOf(
                    element = WinSettlementDetailField(
                        id = GuobiaoWinSettlementIds.FAN_FIELD,
                        value = WinSettlementDetailValue.Entries(types.map { WinSettlementDetailEntry(GuobiaoWinSettlementIds.fan(it)) }),
                    ),
                ),
            ),
        ),
    )
}
