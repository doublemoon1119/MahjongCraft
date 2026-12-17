package com.doublemoon1119.mahjongcraft.rules.riichi.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.command.dispatchThenDrive
import com.doublemoon1119.mahjongcraft.flow.server.game.simulation.SimulationRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.completeRiichiReservedWall
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.withFirstKanPhysicalWallLayout
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiGameCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 從實際對局流程送出宣告、捨牌與榮和，驗證要看對局經過的古役會寫進胡牌結算。
 *
 * 和牌者的手牌另有役牌（發）成立，因此關閉古役時同一張牌仍能榮和，可以比較兩種設定的結算差異。
 *
 * 放在 flow-server 而不是日麻規則的測試，因為槓後補牌需要的實體牌山與王牌排列由 flow-server 自己的測試輔助建立，
 * 擴充測試桌只能從正式開局的牌山調整桌況。
 */
class RiichiLocalYakuFlowTest {
    /** 測試對局識別碼。 */
    private val gameId = Uuid.random()

    /** 打出和牌張的玩家識別碼。 */
    private val discarderId = Uuid.random()

    /** 榮和玩家識別碼。 */
    private val winnerId = Uuid.random()

    /** 暗槓補牌後打出的牌被榮和：啟用古役時結算有槓振，關閉時沒有任何古役，役牌照常計算。 */
    @Test
    fun `ron on the discard after a kan settles kanburi only when local yaku are enabled`() = runTest {
        val enabled = ronOnDiscardAfterKan(useLocalYaku = true)
        val disabled = ronOnDiscardAfterKan(useLocalYaku = false)

        assertTrue(RiichiYakuType.Kanburi in enabled, "Settled yaku: $enabled")
        assertTrue(RiichiYakuType.GreenDragon in enabled && RiichiYakuType.GreenDragon in disabled)
        assertTrue(disabled.none { it.isLocal }, "Settled yaku: $disabled")
    }

    /** 以立直宣言牌榮和：啟用古役時結算有燕返，關閉時沒有任何古役，役牌照常計算。 */
    @Test
    fun `ron on a riichi declaration tile settles tsubame gaeshi only when local yaku are enabled`() = runTest {
        val enabled = ronOnRiichiDeclaration(useLocalYaku = true)
        val disabled = ronOnRiichiDeclaration(useLocalYaku = false)

        assertTrue(RiichiYakuType.TsubameGaeshi in enabled, "Settled yaku: $enabled")
        assertTrue(RiichiYakuType.GreenDragon in enabled && RiichiYakuType.GreenDragon in disabled)
        assertTrue(disabled.none { it.isLocal }, "Settled yaku: $disabled")
    }

    /**
     * 莊家暗槓並補牌後打出紅中，由和牌者榮和。
     *
     * @param useLocalYaku 是否啟用古役。
     * @return 實際和牌結算中的役種。
     */
    private suspend fun ronOnDiscardAfterKan(useLocalYaku: Boolean): Set<RiichiYakuType> {
        val kanTiles = List(4) { tile(m(1)) }
        val red = tile(Tile.Honor.Red)
        val otherTiles = listOf(p(1), p(1), p(9), p(9), s(1), s(9), Tile.Honor.South, Tile.Honor.West, Tile.Honor.North).map(::tile)
        val discarder = discarder(hand = Hand(tiles = kanTiles.take(3) + red + otherTiles, lastDrawn = kanTiles.last()))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, winner()),
            config = RiichiRuleConfig(useLocalYaku = useLocalYaku),
            reservedWallTiles = completeRiichiReservedWall(tile(s(2))),
            currentPlayerIndex = 0,
            components = riichiTableComponents(potPoints = 0),
        ).withFirstKanPhysicalWallLayout()

        return play(
            table = table,
            discarderId to GameCommand.Kan(GameAction.KanType.CLOSED_KAN, kanTiles.last().id),
            discarderId to GameCommand.Discard(red.id),
            winnerId to GameCommand.RespondToDiscard(GameAction.Ron(red.id), Uuid.random()),
        )
    }

    /**
     * 莊家以紅中宣告立直，由和牌者榮和宣言牌。
     *
     * @param useLocalYaku 是否啟用古役。
     * @return 實際和牌結算中的役種。
     */
    private suspend fun ronOnRiichiDeclaration(useLocalYaku: Boolean): Set<RiichiYakuType> {
        val red = tile(Tile.Honor.Red)
        val standing = listOf(m(1), m(2), m(3), p(4), p(5), p(6), s(7), s(8), s(9), Tile.Honor.East, Tile.Honor.East, s(2)).map(::tile)
        val discarder = discarder(hand = Hand(tiles = standing + red, lastDrawn = tile(s(3))))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, winner()),
            config = RiichiRuleConfig(useLocalYaku = useLocalYaku),
            currentPlayerIndex = 0,
            components = riichiTableComponents(potPoints = 0),
        )

        return play(
            table = table,
            discarderId to GameCommand.Extension(RiichiGameCommand(red.id)),
            winnerId to GameCommand.RespondToDiscard(GameAction.Ron(red.id), Uuid.random()),
        )
    }

    /**
     * 依序執行命令並檢查每一步成功，再取得和牌結算。
     *
     * @param table 初始桌況。
     * @param commands 玩家識別碼與命令的執行序列。
     * @return 和牌者在結算中的役種。
     */
    private suspend fun play(table: TableState, vararg commands: Pair<Uuid, GameCommand>): Set<RiichiYakuType> {
        val runtime = SimulationRuntime(defaultStrategyKey = "unused")
        runtime.gameRepository.setTableState(table)
        commands.forEach { (playerId, command) ->
            val commandWithReactionId = if (command is GameCommand.RespondToDiscard) {
                command.copy(reactionId = checkNotNull(runtime.gameRepository.getTableState(gameId)?.pendingReaction).id)
            } else {
                command
            }
            val result = runtime.coordinator.dispatchThenDrive(gameId, playerId, commandWithReactionId)
            assertTrue(result is Outcome.Success, "$command failed: $result")
        }
        val settled = runtime.gameRepository.historyDrafts.map { it.fact }.filterIsInstance<HistoryFact.WinSettled>().single()
        val fields = settled.winDetails.single { it.playerId == winnerId }.detailFields
        val yaku = fields.single { it.id == RiichiWinSettlementIds.YAKU_FIELD }.value as WinSettlementDetailValue.Entries
        return yaku.entries.mapNotNull { RiichiWinSettlementIds.yakuType(it.id) }.toSet()
    }

    /**
     * 建立已打過牌、點數足夠立直的莊家。
     *
     * @param hand 莊家本次行動前的手牌。
     * @return 已記錄摸牌、捨牌及再次摸牌的玩家。
     */
    private fun discarder(hand: Hand): MahjongPlayer {
        val earlier = tile(Tile.Honor.North)
        return FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            hand = hand,
            discardPile = RiichiDiscardPile().discardTile(earlier),
            components = riichiDeclarationComponents(),
        ).copy(score = STARTING_SCORE).recordAction(GameAction.Draw).recordAction(GameAction.Discard(earlier.id)).recordAction(GameAction.Draw)
    }

    /** 已打過一巡、發刻子成立、單騎聽紅中的和牌者。 */
    private fun winner(): MahjongPlayer {
        val earlier = tile(Tile.Honor.West)
        val tiles = listOf(
            Tile.Honor.Green,
            Tile.Honor.Green,
            Tile.Honor.Green,
            m(2),
            m(3),
            m(4),
            p(5),
            p(6),
            p(7),
            s(6),
            s(7),
            s(8),
            Tile.Honor.Red,
        )
        return FakeMahjongPlayerFactory.create(
            id = winnerId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = tiles.map(::tile)),
            discardPile = RiichiDiscardPile().discardTile(earlier),
            components = riichiDeclarationComponents(),
        ).copy(score = STARTING_SCORE).recordAction(GameAction.Draw).recordAction(GameAction.Discard(earlier.id))
    }

    /**
     * 替牌種建立獨立的牌識別碼。
     *
     * @param tile 要建立的牌種。
     * @return 具識別碼的牌。
     */
    private fun tile(tile: Tile): IdentifiedTile = FakeIdentifiedTileFactory.create(tile)

    /**
     * 建立萬子牌種。
     *
     * @param value 牌面數字。
     * @return 指定數字的萬子。
     */
    private fun m(value: Int): Tile = Tile.Numeric(Tile.Suit.Character, value)

    /**
     * 建立筒子牌種。
     *
     * @param value 牌面數字。
     * @return 指定數字的筒子。
     */
    private fun p(value: Int): Tile = Tile.Numeric(Tile.Suit.Dot, value)

    /**
     * 建立索子牌種。
     *
     * @param value 牌面數字。
     * @return 指定數字的索子。
     */
    private fun s(value: Int): Tile = Tile.Numeric(Tile.Suit.Bamboo, value)

    /** 共用的測試點數。 */
    private companion object {
        /** 兩位玩家的點數。 */
        const val STARTING_SCORE = 25_000
    }
}
