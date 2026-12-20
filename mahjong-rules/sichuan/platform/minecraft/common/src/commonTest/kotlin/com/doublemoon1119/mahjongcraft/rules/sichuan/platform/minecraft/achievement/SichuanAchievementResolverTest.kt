package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.achievement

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
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.testing.bundledMatchRanks
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證 [SichuanAchievementResolver] 從四川麻將胡牌番種與終局事實判定的成果。 */
class SichuanAchievementResolverTest {
    /** 每一種有專屬成果的番種都授予自己的成果，合成的牌型也授予所含牌型的成果。 */
    @Test
    fun `every fan with an achievement maps to it and to the patterns it contains`() {
        val game = sichuanGame()
        val winner = game.tableState.players.first()
        val expected = mapOf(
            SichuanFanType.FULL_FLUSH to setOf(SichuanAchievementIds.FULL_FLUSH),
            SichuanFanType.SEVEN_PAIRS to setOf(SichuanAchievementIds.SEVEN_PAIRS),
            SichuanFanType.TERMINALS_IN_ALL_SETS to setOf(SichuanAchievementIds.TERMINALS_IN_ALL_SETS),
            SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS to setOf(SichuanAchievementIds.TWO_FIVE_EIGHT_ALL_PUNGS),
            SichuanFanType.FULL_FLUSH_ALL_PUNGS to setOf(SichuanAchievementIds.FULL_FLUSH_ALL_PUNGS, SichuanAchievementIds.FULL_FLUSH),
            SichuanFanType.FULL_FLUSH_SEVEN_PAIRS to setOf(
                SichuanAchievementIds.FULL_FLUSH_SEVEN_PAIRS,
                SichuanAchievementIds.FULL_FLUSH,
                SichuanAchievementIds.SEVEN_PAIRS,
            ),
            SichuanFanType.HEAVENLY_WIN to setOf(SichuanAchievementIds.HEAVENLY_WIN),
            SichuanFanType.EARTHLY_WIN to setOf(SichuanAchievementIds.EARTHLY_WIN),
        )

        expected.forEach { (type, achievements) ->
            assertEquals(mapOf(winner.id to achievements), resolve(game, win(winner.id, type)), "unexpected achievements for $type")
        }
    }

    /** 沒有專屬成果的番種不產生成果，包括只有根的一般和牌。 */
    @Test
    fun `fans without achievements produce none`() {
        val game = sichuanGame()
        val winner = game.tableState.players.first()

        val result = resolve(game, win(winner.id, SichuanFanType.PLAIN, SichuanFanType.ROOT, SichuanFanType.WIN_AFTER_KAN, SichuanFanType.SELF_DRAW))

        assertTrue(result.isEmpty())
    }

    /** 七對或清七對同時有根時另外授予龍七對。 */
    @Test
    fun `seven pairs with a root credit dragon seven pairs`() {
        val game = sichuanGame()
        val winner = game.tableState.players.first()

        val dragon = resolve(game, win(winner.id, SichuanFanType.SEVEN_PAIRS, SichuanFanType.ROOT))
        val fullFlushDragon = resolve(game, win(winner.id, SichuanFanType.FULL_FLUSH_SEVEN_PAIRS, SichuanFanType.ROOT))

        assertEquals(mapOf(winner.id to setOf(SichuanAchievementIds.SEVEN_PAIRS, SichuanAchievementIds.DRAGON_SEVEN_PAIRS)), dragon)
        val fullFlushDragonAchievements = setOf(
            SichuanAchievementIds.FULL_FLUSH_SEVEN_PAIRS,
            SichuanAchievementIds.FULL_FLUSH,
            SichuanAchievementIds.SEVEN_PAIRS,
            SichuanAchievementIds.DRAGON_SEVEN_PAIRS,
        )
        assertEquals(mapOf(winner.id to fullFlushDragonAchievements), fullFlushDragon)
    }

    /** 一炮多響時每位贏家依自己的番種各自取得成果。 */
    @Test
    fun `every winner of one discard is credited separately`() {
        val game = sichuanGame()
        val (first, second) = game.tableState.players

        val result = resolve(
            game = game,
            fact = HistoryFact.WinSettled(
                outcomeId = BuiltInRoundOutcomeIds.RON,
                winDetails = listOf(winDetails(first.id, SichuanFanType.FULL_FLUSH), winDetails(second.id, SichuanFanType.SEVEN_PAIRS)),
            ),
        )

        assertEquals(mapOf(first.id to setOf(SichuanAchievementIds.FULL_FLUSH), second.id to setOf(SichuanAchievementIds.SEVEN_PAIRS)), result)
    }

    /** 正常打完的對局讓每位完成的玩家解鎖四川麻將頁籤。中途中止不授予。 */
    @Test
    fun `completed matches unlock the tab and aborted matches do not`() {
        val game = sichuanGame()
        val scores = game.tableState.players.associate { it.id to it.score }

        val completed = resolve(game, HistoryFact.MatchCompleted(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED, scores, bundledMatchRanks(game.tableState)))
        val aborted = resolve(game, HistoryFact.MatchAborted("mahjongcraft:table_missing"))

        assertEquals(game.tableState.players.associate { it.id to setOf(SichuanAchievementIds.MATCH_COMPLETED) }, completed)
        assertTrue(aborted.isEmpty())
    }

    /**
     * 以四川麻將 resolver 判定單一測試事實。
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
        return SichuanAchievementResolver().resolve(batch)
    }

    /**
     * 建立四人四川麻將測試對局。
     *
     * @return 測試對局。
     */
    private fun sichuanGame(): Game {
        val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind -> FakeMahjongPlayerFactory.create(initialSeat = wind) }
        return Game(FakeTableStateFactory.create(players = players, config = SichuanRuleConfig()), GameFlowConfig())
    }

    /**
     * 建立單一贏家的自摸結算事實。
     *
     * @param winnerId 胡牌玩家 UUID。
     * @param types 成立的番種。
     * @return 對應的胡牌歷史事實。
     */
    private fun win(winnerId: Uuid, vararg types: SichuanFanType) = HistoryFact.WinSettled(
        outcomeId = BuiltInRoundOutcomeIds.TSUMO,
        winDetails = listOf(winDetails(winnerId, *types)),
    )

    /**
     * 建立一位贏家的結算詳情，番種欄位列出指定番種。
     *
     * @param winnerId 胡牌玩家 UUID。
     * @param types 成立的番種。
     * @return 贏家的結算詳情。
     */
    private fun winDetails(winnerId: Uuid, vararg types: SichuanFanType) = HistoryWinDetails(
        playerId = winnerId,
        detailFields = listOf(
            element = WinSettlementDetailField(
                id = SichuanWinSettlementIds.FAN_FIELD,
                value = WinSettlementDetailValue.Entries(types.map { WinSettlementDetailEntry(SichuanWinSettlementIds.fan(it), null) }),
            ),
        ),
    )
}
