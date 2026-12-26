package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.achievement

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
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.testing.bundledMatchRanks
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證 [HongKongGameAchievementResolver] 從香港麻將食糊番種與終局事實判定的成果。 */
class HongKongGameAchievementResolverTest {
    /** 有專屬成果的番種各自取得成果。沒有專屬成果的番種不產生成果。 */
    @Test
    fun `fans with their own achievements credit the winner`() {
        val game = hongKongGame()
        val winner = game.tableState.players.first()

        val result = resolve(game, win(winner.id, HongKongFanType.BigThreeDragons, HongKongFanType.FullFlush, HongKongFanType.DragonTriplet))

        assertEquals(mapOf(winner.id to setOf(HongKongAchievementIds.BIG_THREE_DRAGONS, HongKongAchievementIds.FULL_FLUSH)), result)
    }

    /** 每一種有專屬成果的番種都對應到自己的成果。 */
    @Test
    fun `every fans with an achievement maps to it`() {
        val game = hongKongGame()
        val winner = game.tableState.players.first()
        val expected = mapOf(
            HongKongFanType.BigFourWinds to HongKongAchievementIds.BIG_FOUR_WINDS,
            HongKongFanType.AllHonors to HongKongAchievementIds.ALL_HONORS,
            HongKongFanType.AllTerminals to HongKongAchievementIds.ALL_TERMINALS,
            HongKongFanType.FourConcealedTriplets to HongKongAchievementIds.FOUR_CONCEALED_TRIPLETS,
            HongKongFanType.FourKongs to HongKongAchievementIds.FOUR_KONGS,
            HongKongFanType.ThirteenOrphans to HongKongAchievementIds.THIRTEEN_ORPHANS,
            HongKongFanType.NineGates to HongKongAchievementIds.NINE_GATES,
            HongKongFanType.BigFlowerWin to HongKongAchievementIds.BIG_FLOWER_WIN,
            HongKongFanType.FullFlush to HongKongAchievementIds.FULL_FLUSH,
            HongKongFanType.BigThreeDragons to HongKongAchievementIds.BIG_THREE_DRAGONS,
            HongKongFanType.SmallFlowerWin to HongKongAchievementIds.SMALL_FLOWER_WIN,
        )

        expected.forEach { (type, achievement) ->
            assertEquals(mapOf(winner.id to setOf(achievement)), resolve(game, win(winner.id, type)), "unexpected achievements for $type")
        }
    }

    /** 花糊的番種與其他食糊一樣取得成果。 */
    @Test
    fun `flower wins credit their winners`() {
        val game = hongKongGame()
        val winner = game.tableState.players.first()
        val settled = win(winner.id, HongKongFanType.SmallFlowerWin).copy(outcomeId = HongKongRoundOutcomeIds.FLOWER_WIN)

        assertEquals(mapOf(winner.id to setOf(HongKongAchievementIds.SMALL_FLOWER_WIN)), resolve(game, settled))
    }

    /** 正常打完的對局讓每位完成的玩家解鎖香港麻將頁籤。中途中止不授予。 */
    @Test
    fun `completed matches unlock the tab and aborted matches do not`() {
        val game = hongKongGame()
        val scores = game.tableState.players.associate { it.id to it.score }

        val completed = resolve(game, HistoryFact.MatchCompleted(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED, scores, bundledMatchRanks(game.tableState)))
        val aborted = resolve(game, HistoryFact.MatchAborted("mahjongcraft:table_missing"))

        assertEquals(game.tableState.players.associate { it.id to setOf(HongKongAchievementIds.MATCH_COMPLETED) }, completed)
        assertTrue(aborted.isEmpty())
    }

    /**
     * 以香港麻將 resolver 判定單一測試事實。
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
        return HongKongGameAchievementResolver().resolve(batch)
    }

    /**
     * 建立四人香港麻將測試對局。
     *
     * @return 測試對局。
     */
    private fun hongKongGame(): Game {
        val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind -> FakeMahjongPlayerFactory.create(initialSeat = wind) }
        return Game(FakeTableStateFactory.create(players = players, config = HongKongRuleConfig()), GameFlowConfig())
    }

    /**
     * 建立自摸食糊的結算事實，番數欄位列出指定番種。
     *
     * @param winnerId 食糊玩家 UUID。
     * @param types 成立的番種。
     * @return 對應的食糊歷史事實。
     */
    private fun win(winnerId: Uuid, vararg types: HongKongFanType) = HistoryFact.WinSettled(
        outcomeId = BuiltInRoundOutcomeIds.TSUMO,
        winDetails = listOf(
            element = HistoryWinDetails(
                playerId = winnerId,
                detailFields = listOf(
                    element = WinSettlementDetailField(
                        id = HongKongWinSettlementIds.FAN_FIELD,
                        value = WinSettlementDetailValue.Entries(types.map { WinSettlementDetailEntry(HongKongWinSettlementIds.fan(it)) }),
                    ),
                ),
            ),
        ),
    )
}
