package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.DefenseScope
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.ExpectationParameters
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.FutureRiskTiles
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.InformationLevel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.context
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.hand
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.m
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.p
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.player
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.reactionId
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.s
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.strategy
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.table
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.PositionRules
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWallSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.ai.RiichiOpponentModel
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiGameCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.toRiichiSnapshotForTests
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** 以日麻固定手牌驗證三個資訊等級的期望值決策。 */
class ExpectedValueAiStrategyTest {
    /** 三個內建等級。 */
    private val allLevels = listOf(InformationLevel.BEGINNER, InformationLevel.INTERMEDIATE, InformationLevel.ADVANCED)

    /** 初級與中級以基本深度讀牌。高級以進階深度讀牌，並且不計後續風險。 */
    @Test
    fun `only the advanced level reads at the advanced depth`() {
        assertEquals(ReadingDepth.BASIC, InformationLevel.BEGINNER.readingDepth)
        assertEquals(ReadingDepth.BASIC, InformationLevel.INTERMEDIATE.readingDepth)
        assertEquals(ReadingDepth.ADVANCED, InformationLevel.ADVANCED.readingDepth)
        assertEquals(false, InformationLevel.ADVANCED.considersFutureRisk)
    }

    /** 初級不區分打點，中級只粗略區分，高級使用完整打點。 */
    @Test
    fun `the built-in levels see win values in increasing detail`() {
        assertEquals(0.0, InformationLevel.BEGINNER.winValueDetail)
        assertTrue(InformationLevel.INTERMEDIATE.winValueDetail in 0.0..1.0)
        assertTrue(InformationLevel.INTERMEDIATE.winValueDetail > InformationLevel.BEGINNER.winValueDetail)
        assertTrue(InformationLevel.INTERMEDIATE.winValueDetail < InformationLevel.ADVANCED.winValueDetail)
        assertEquals(1.0, InformationLevel.ADVANCED.winValueDetail)
    }

    /** 策略以自己的讀牌深度向 registry 建立對手模型。 */
    @Test
    fun `the strategy builds opponent models at its own reading depth`() = runTest {
        val requested = mutableListOf<ReadingDepth>()
        val registry = OpponentModelRegistry().apply {
            register(OpponentModelDefinition(ExpectationFixtures.module.id) { _, depth -> NeutralOpponentModel(depth).also { requested += depth } })
        }
        val self = player(Wind.SOUTH, hand = hand(listOf(m(1), m(2), m(3), p(4), p(5), p(6), s(7), s(8), m(6), m(7), s(9), s(9), Tile.Honor.East), drawn = Tile.Honor.North))
        val table = fourPlayers(self)

        allLevels.forEach { level ->
            ExpectedValueAiStrategy(
                level = level,
                services = RegisteredAiStrategyServices(
                    moduleRegistry = ExpectationFixtures.moduleRegistry,
                    extensionActionRegistry = ExpectationFixtures.extensionRegistry,
                    opponentModelRegistry = registry,
                    ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
                ),
            ).decideGameCommand(context(table, self))
        }

        assertEquals(allLevels.map { it.readingDepth }, requested)
    }

    /** 一向聽時打出孤張字牌，不拆搭子。 */
    @Test
    fun `every level discards an isolated honor rather than breaking a shape`() = runTest {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(2), m(3), p(4), p(5), p(6), s(7), s(8), m(6), m(7), s(9), s(9), Tile.Honor.East),
                drawn = Tile.Honor.North,
            ),
        )
        val table = fourPlayers(self)

        allLevels.forEach { level ->
            val tile = discardedTile(table, self, strategy(level).decideGameCommand(context(table, self)))
            assertTrue(tile == Tile.Honor.East || tile == Tile.Honor.North, "$level discarded $tile")
        }
    }

    /** 同樣聽牌時選擇聽牌張數多的兩面，而不是坎張。 */
    @Test
    fun `the intermediate level keeps the wider wait`() = runTest {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(2), m(3), m(4), m(5), m(6), m(7), m(8), m(9), p(1), p(1), s(3), s(4)),
                drawn = s(6),
            ),
        )
        val table = fourPlayers(self)

        val command = strategy(InformationLevel.INTERMEDIATE).decideGameCommand(context(table, self))

        assertEquals(GameCommand.Discard(checkNotNull(self.hand.lastDrawn).id), command)
    }

    /** 莊家立直、自己兩向聽時，中級與高級改打現物。初級不防守，照樣打出孤張。 */
    @Test
    fun `against a riichi only the intermediate and advanced levels fold with a distant hand`() = runTest {
        val dealer = player(Wind.EAST, discards = listOf(Tile.Honor.North, Tile.Honor.White, p(7)), riichi = true)
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(2), m(3), s(7), s(8), s(9), p(4), p(6), p(7), p(7), m(5), s(5), m(8)),
                drawn = s(2),
            ),
        )
        val table = table(listOf(dealer, self, player(Wind.WEST), player(Wind.NORTH)), liveTiles = 24)

        listOf(InformationLevel.INTERMEDIATE, InformationLevel.ADVANCED).forEach { level ->
            assertEquals(p(7), discardedTile(table, self, strategy(level).decideGameCommand(context(table, self))), "$level")
        }
        assertNotEquals(p(7), discardedTile(table, self, strategy(InformationLevel.BEGINNER).decideGameCommand(context(table, self))))
    }

    /** 碰三元牌後聽牌且有役，選擇碰。 */
    @Test
    fun `a pon that gives a yaku and tenpai is taken`() = runTest {
        val (table, self, pon) = ponSituation(ponTile = Tile.Honor.Red, others = listOf(Tile.Honor.Red, Tile.Honor.Red, m(9)))

        val command = strategy(InformationLevel.INTERMEDIATE).decideGameCommand(
            context = context(table, self, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(pon, GameAction.Pass)),
        )

        assertEquals(GameCommand.RespondToDiscard(pon, reactionId, pon.withTiles), command)
    }

    /** 吃有兩個用牌選項時（例如透明與不透明的五萬），策略從合法選項中挑一個吃，不因選項變多而放棄。 */
    @Test
    fun `a chi with several tile choices takes one of them`() = runTest {
        val self = player(Wind.SOUTH, hand = hand(listOf(m(5), m(5), m(6), p(2), p(3), p(4), s(6), s(7), s(8), s(3), s(4), p(6), p(6))))
        val east = player(Wind.EAST, discards = listOf(m(4)))
        val table = table(listOf(east, self, player(Wind.WEST), player(Wind.NORTH)))
        val seatedSelf = table.players.first { it.id == self.id }
        val claimed = table.players.first { it.id == east.id }.discardPile.entries.last().tile
        val fives = seatedSelf.hand.tiles.filter { it.tile == m(5) }
        val six = seatedSelf.hand.tiles.first { it.tile == m(6) }
        val choices = fives.map { five -> GameAction.Chi(tileId = claimed.id, withTiles = listOf(five.id, six.id)) }

        val command = strategy(InformationLevel.INTERMEDIATE).decideGameCommand(
            context = context(table, seatedSelf, phase = AiDecisionPhase.RespondingToDiscard, legalActions = choices + GameAction.Pass),
        )

        assertTrue(
            actual = command in choices.map { GameCommand.RespondToDiscard(it, reactionId, it.withTiles) },
            message = "$command",
        )
    }

    /** 碰牌後沒有任何役可以和牌時，所有等級都不碰。 */
    @Test
    fun `a pon that leaves no yaku is declined`() = runTest {
        val (table, self, pon) = ponSituation(ponTile = s(1), others = listOf(Tile.Honor.West, Tile.Honor.North, m(9)))

        allLevels.forEach { level ->
            val command = strategy(level).decideGameCommand(
                context = context(table, self, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(pon, GameAction.Pass)),
            )
            assertEquals(GameCommand.RespondToDiscard(GameAction.Pass, reactionId), command, "$level")
        }
    }

    /** 能自摸或榮和時一律和牌。 */
    @Test
    fun `a legal win is always taken`() = runTest {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(listOf(m(1), m(2), m(3), m(4), m(5), m(6), m(7), m(8), m(9), p(1), p(1), s(3), s(4)), drawn = s(5)),
        )
        val table = fourPlayers(self)
        val ron = GameAction.Ron(checkNotNull(self.hand.lastDrawn).id)

        allLevels.forEach { level ->
            assertEquals(
                expected = GameCommand.Tsumo,
                actual = strategy(level).decideGameCommand(context(table, self, legalActions = listOf(GameAction.Tsumo))),
            )
            assertEquals(
                expected = GameCommand.RespondToDiscard(ron, reactionId),
                actual = strategy(level).decideGameCommand(
                    context = context(table, self, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(GameAction.Pass, ron)),
                ),
            )
            assertEquals(
                expected = GameCommand.RespondToRobbing(ron, reactionId),
                actual = strategy(level).decideGameCommand(
                    context = context(table, self, phase = AiDecisionPhase.RespondingToRobbing, legalActions = listOf(GameAction.Pass, ron)),
                ),
            )
        }
    }

    /** 沒有役的門前聽牌立直後才能榮和：打出同一張牌時，中級與高級評估立直優於默聽。 */
    @Test
    fun `riichi scores above dama for a closed tenpai without yaku`() {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(2), m(3), m(4), p(4), p(5), p(6), p(7), p(8), p(9), s(2), s(3), s(4), s(5)),
                drawn = Tile.Honor.North,
            ),
        )
        val table = fourPlayers(self)
        val context = context(table, self, legalActions = listOf(RIICHI_GAME_ACTION))
        val north = checkNotNull(self.hand.lastDrawn)
        val dama = DecisionCandidate.Discard(tile = north, declaration = null, command = GameCommand.Discard(north.id))
        val riichi = DecisionCandidate.Discard(
            tile = north,
            declaration = RIICHI_GAME_ACTION,
            command = GameCommand.Extension(RiichiGameCommand(north.id)),
        )

        listOf(InformationLevel.INTERMEDIATE, InformationLevel.ADVANCED).forEach { level ->
            val (damaScore, riichiScore) = ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, ExpectationFixtures.module, ExpectationFixtures.opponentModel(level), context).scoreAll(listOf(dama, riichi))
            assertTrue(riichiScore.expectedValue > damaScore.expectedValue, "$level riichi $riichiScore dama $damaScore")
            assertTrue(riichiScore.winProbability > damaScore.winProbability)
        }
    }

    /**
     * 三人麻將聽牌時摸到北：拔北與打出北之後的手牌相同，但拔北後多一張拔北寶牌，和牌價值較高。不計防守時兩者沒有其他差別，
     * 因此拔北的期望值較高。
     */
    @Test
    fun `pulling a north values the extra pulled north dora`() {
        val module = ThreePlayerRiichiRuleModule(RiichiRuleModuleIds.THREE_PLAYER, ThreePlayerRiichiRuleConfig())
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = List(3) { m(9) } + listOf(p(4), p(5), p(6), p(7), p(8), p(9), Tile.Honor.Red, Tile.Honor.Red, Tile.Honor.Red, s(2)),
                drawn = Tile.Honor.North,
            ),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(player(Wind.EAST), self, player(Wind.WEST)),
            config = ThreePlayerRiichiRuleConfig(),
            components = riichiTableComponents(potPoints = 0),
        )
        val context = AiDecisionContext(
            snapshot = table.toRiichiSnapshotForTests(self.id),
            selfId = self.id,
            phase = AiDecisionPhase.OwnTurn,
            legalActions = emptyList(),
            discardableTileIds = null,
        )
        val north = checkNotNull(self.hand.lastDrawn)
        val discard = DecisionCandidate.Discard(tile = north, declaration = null, command = GameCommand.Discard(north.id))
        val pull = DecisionCandidate.SetAside(tileId = north.id, command = GameCommand.Discard(north.id))
        val level = InformationLevel.ADVANCED.copy(defenseScope = DefenseScope.NONE)
        val opponentModel = ExpectationFixtures.opponentModelRegistry.create(module, level.readingDepth)

        val (discardScore, pullScore) = ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, module, opponentModel, context)
            .scoreAll(listOf(discard, pull))

        assertTrue(pullScore.expectedValue > discardScore.expectedValue, "pull $pullScore discard $discardScore")
    }

    /**
     * 有役的聽牌立直後打點較高：打點看得越仔細，立直相對默聽的期望值優勢越大。
     * 完全不區分打點時立直只剩成本，中間值介於兩者之間。
     */
    @Test
    fun `win value detail scales how much riichi adds over dama`() {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(2), m(3), m(4), p(4), p(5), p(6), p(7), p(8), p(9), Tile.Honor.Red, Tile.Honor.Red, Tile.Honor.Red, s(2)),
                drawn = Tile.Honor.North,
            ),
        )
        val context = context(fourPlayers(self), self, legalActions = listOf(RIICHI_GAME_ACTION))
        val north = checkNotNull(self.hand.lastDrawn)
        val dama = DecisionCandidate.Discard(tile = north, declaration = null, command = GameCommand.Discard(north.id))
        val riichi = DecisionCandidate.Discard(tile = north, declaration = RIICHI_GAME_ACTION, command = GameCommand.Extension(RiichiGameCommand(north.id)))

        /**
         * 計算指定打點細節下立直相對默聽的期望值差。
         *
         * @param detail 和牌打點細節比例。
         * @return 立直評分減去默聽評分的差值。
         */
        fun riichiAdvantage(detail: Double): Double {
            val level = InformationLevel.INTERMEDIATE.copy(winValueDetail = detail)
            val (damaScore, riichiScore) = ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, ExpectationFixtures.module, ExpectationFixtures.opponentModel(level), context).scoreAll(listOf(dama, riichi))
            return riichiScore.expectedValue - damaScore.expectedValue
        }

        val flat = riichiAdvantage(0.0)
        val middle = riichiAdvantage(0.5)
        val exact = riichiAdvantage(1.0)

        assertTrue(flat < middle, "flat $flat middle $middle")
        assertTrue(middle < exact, "middle $middle exact $exact")
    }

    /**
     * 單騎聽五筒、剩下的五筒都是 2 張時：赤五筒還沒出現的一桌，其中一張胡到會多一張赤寶牌，
     * 期望值高於赤五筒已經被打出的一桌。
     */
    @Test
    fun `an unseen red five adds value to a wait on five`() {
        /**
         * 以指定已公開五筒計算單騎聽五筒的期望值。
         *
         * @param visibleFive 桌上可見的普通五筒或赤五筒。
         * @return 單一捨牌候選的期望值。
         */
        fun expectedValue(visibleFive: TileValue): Double {
            val self = player(
                wind = Wind.SOUTH,
                hand = hand(
                    tiles = listOf(m(2), m(3), m(4), p(1), p(2), p(3), p(7), p(8), p(9), Tile.Honor.Red, Tile.Honor.Red, Tile.Honor.Red, p(5)),
                    drawn = Tile.Honor.North,
                ),
            )
            val discarder = player(Wind.EAST).copy(discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(visibleFive)))
            val table = table(listOf(discarder, self, player(Wind.WEST), player(Wind.NORTH)))
            val context = context(table, self)
            val north = checkNotNull(self.hand.lastDrawn)
            val discard = DecisionCandidate.Discard(tile = north, declaration = null, command = GameCommand.Discard(north.id))
            val level = InformationLevel.ADVANCED
            return ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, ExpectationFixtures.module, ExpectationFixtures.opponentModel(level), context)
                .scoreAll(listOf(discard))
                .single()
                .expectedValue
        }

        val redStillUnseen = expectedValue(visibleFive = TileValue(p(5)))
        val redAlreadyDiscarded = expectedValue(visibleFive = RiichiTileValues.redFive(Tile.Suit.Dot))

        assertTrue(redStillUnseen > redAlreadyDiscarded, "red unseen $redStillUnseen, red discarded $redAlreadyDiscarded")
    }

    /** 鳴取他家打出的赤五時保留赤寶牌特徵，碰赤五的期望值高於碰普通五。 */
    @Test
    fun `a pon of a red five keeps its red dora value`() {
        /**
         * 計算碰下指定五筒的候選與期望值。
         *
         * @param discardedFive 西家打出的五筒。
         * @return 碰牌候選與其期望值。
         */
        fun pon(discardedFive: TileValue): Pair<DecisionCandidate.Claim, Double> {
            val self = player(Wind.SOUTH, hand = hand(listOf(m(2), m(3), m(4), p(2), p(3), p(4), s(2), s(3), s(4), s(6), s(7), p(5), p(5))))
            val west = player(Wind.WEST).copy(discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(discardedFive)))
            val table = table(listOf(player(Wind.EAST), self, west, player(Wind.NORTH)))
            val seatedSelf = table.players.first { it.id == self.id }
            val claimed = table.players.first { it.id == west.id }.discardPile.entries.last().tile
            val action = GameAction.Pon(tileId = claimed.id, withTiles = seatedSelf.hand.tiles.filter { it.tile == p(5) }.take(2).map { it.id })
            val level = InformationLevel.ADVANCED
            val evaluator = ExpectedValueEvaluator(
                level = level,
                parameters = ExpectationParameters.DEFAULT,
                module = ExpectationFixtures.module,
                opponentModel = ExpectationFixtures.opponentModel(level),
                context = context(table, seatedSelf, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(action)),
            )
            val claim = assertIs<DecisionCandidate.Claim>(evaluator.claimCandidates().single())
            return claim to evaluator.scoreAll(listOf(claim)).single().expectedValue
        }

        val (redClaim, redValue) = pon(RiichiTileValues.redFive(Tile.Suit.Dot))
        val (_, plainValue) = pon(TileValue(p(5)))

        assertEquals(Unit, redClaim.claimedTile.components[RiichiTileComponents.RED_DORA])
        assertTrue(redValue > plainValue, "red $redValue, plain $plainValue")
    }

    /** 打點看得多仔細只能介於 0 到 1。 */
    @Test
    fun `win value detail must be between zero and one`() {
        assertFailsWith<IllegalArgumentException> { InformationLevel.INTERMEDIATE.copy(winValueDetail = -0.1) }
        assertFailsWith<IllegalArgumentException> { InformationLevel.INTERMEDIATE.copy(winValueDetail = 1.1) }
    }

    /** 莊家已立直、自己的單騎只剩一張時，計入後續風險的等級考慮立直後不能換牌的風險而不立直。 */
    @Test
    fun `future risk keeps a thin wait from riichi into a dealer riichi`() = runTest {
        val dealer = player(Wind.EAST, discards = listOf(Tile.Honor.North, Tile.Honor.West, s(1)), riichi = true)
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(2), m(3), m(4), p(4), p(5), p(6), p(6), p(7), p(8), s(2), s(3), s(4), s(5)),
                drawn = m(8),
            ),
        )
        val west = player(Wind.WEST, discards = listOf(s(5), s(5)))
        val table = table(listOf(dealer, self, west, player(Wind.NORTH)))

        val command = strategy(WITH_FUTURE_RISK).decideGameCommand(context(table, self, legalActions = listOf(RIICHI_GAME_ACTION)))

        assertIs<GameCommand.Discard>(command)
    }

    /** 沒有高威脅的對手時，後續風險只計高威脅對手就等於不計，同一手牌的期望值較高。 */
    @Test
    fun `future risk against high threats only ignores quiet opponents`() {
        val quietDiscards = listOf(Tile.Honor.North, Tile.Honor.West, s(1), p(9), m(9), Tile.Honor.White)
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(2), m(3), m(4), m(5), m(6), m(7), m(8), m(9), p(1), p(1), s(3), s(4)),
                drawn = s(6),
            ),
        )
        val table = table(
            players = listOf(
                player(Wind.EAST, discards = quietDiscards),
                self,
                player(Wind.WEST, discards = quietDiscards),
                player(Wind.NORTH, discards = quietDiscards),
            ),
        )
        val context = context(table, self)
        val six = checkNotNull(self.hand.lastDrawn)
        val discard = DecisionCandidate.Discard(tile = six, declaration = null, command = GameCommand.Discard(six.id))

        /**
         * 以指定參數評估同一捨牌候選。
         *
         * @param parameters 後續風險估計參數。
         * @return 候選的期望值。
         */
        fun score(parameters: ExpectationParameters): Double = ExpectedValueEvaluator(WITH_FUTURE_RISK, parameters, ExpectationFixtures.module, ExpectationFixtures.opponentModel(WITH_FUTURE_RISK), context).scoreAll(listOf(discard)).single().expectedValue

        assertTrue(score(ExpectationParameters(futureRiskHighThreatOnly = true)) > score(ExpectationParameters.DEFAULT))
    }

    /**
     * 莊家已立直時：立直的後續風險折扣越低，立直的期望值越高。假設之後打出最安全的牌時，默聽的後續風險比全部平均小。
     */
    @Test
    fun `future risk parameters change how risky continuing looks`() {
        val dealer = player(Wind.EAST, discards = listOf(Tile.Honor.North, Tile.Honor.West, s(1)), riichi = true)
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(2), m(3), m(4), p(4), p(5), p(6), p(6), p(7), p(8), s(2), s(3), s(4), s(5)),
                drawn = m(8),
            ),
        )
        val table = table(listOf(dealer, self, player(Wind.WEST), player(Wind.NORTH)))
        val context = context(table, self, legalActions = listOf(RIICHI_GAME_ACTION))
        val eight = checkNotNull(self.hand.lastDrawn)
        val dama = DecisionCandidate.Discard(tile = eight, declaration = null, command = GameCommand.Discard(eight.id))
        val riichi = DecisionCandidate.Discard(tile = eight, declaration = RIICHI_GAME_ACTION, command = GameCommand.Extension(RiichiGameCommand(eight.id)))

        /**
         * 以指定參數評估默聽與立直候選。
         *
         * @param parameters 後續風險估計參數。
         * @return 依候選輸入順序排列的評分。
         */
        fun scores(parameters: ExpectationParameters): List<CandidateScore> = ExpectedValueEvaluator(WITH_FUTURE_RISK, parameters, ExpectationFixtures.module, ExpectationFixtures.opponentModel(WITH_FUTURE_RISK), context).scoreAll(listOf(dama, riichi))

        val (defaultDama, defaultRiichi) = scores(ExpectationParameters.DEFAULT)
        val (_, discountedRiichi) = scores(ExpectationParameters(lockedFutureRiskFactor = 0.0))
        val (safestDama, _) = scores(ExpectationParameters(futureRiskTiles = FutureRiskTiles.SAFEST))

        assertTrue(discountedRiichi.expectedValue > defaultRiichi.expectedValue, "discounted $discountedRiichi default $defaultRiichi")
        assertTrue(safestDama.expectedValue >= defaultDama.expectedValue, "safest $safestDama default $defaultDama")
    }

    /**
     * 剩餘摸牌次數不足以聽牌後再和牌時，一向聽與遠向聽的手牌都沒有和牌機會，期望值仍是有限值，
     * 也不試算假設的進張或預備宣告。摸牌次數足夠時，同一手牌會試算進張，一向聽也會查詢預備宣告。
     */
    @Test
    fun `a hand without enough draws left to win skips hypothetical draws`() {
        val calculator = ExpectationFixtures.module.createShantenCalculator()
        assertEquals(1, assertIs<ShantenResult.NotTenpai>(calculator.calculate(hand(tiles = ONE_SHANTEN_TILES))).shanten)
        assertTrue(assertIs<ShantenResult.NotTenpai>(calculator.calculate(hand(tiles = DISTANT_TILES))).shanten >= 2)

        listOf(ONE_SHANTEN_TILES to 1, DISTANT_TILES to 2).forEach { (tiles, ownDraws) ->
            val isOneShanten = tiles == ONE_SHANTEN_TILES
            allLevels.forEach { level ->
                val short = northDiscardSituation(tiles = tiles, liveTiles = ownDraws * 4)
                assertEquals(ownDraws, DrawOutlook.from(short.context.snapshot, ExpectationParameters.DEFAULT).ownDraws)
                val shortRules = CountingRiichiModule()
                val score = ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, shortRules, ExpectationFixtures.opponentModel(level), short.context)
                    .scoreAll(listOf(short.discard))
                    .single()

                assertEquals(0.0, score.winProbability, "$level with $ownDraws draws")
                assertTrue(score.expectedValue.isFinite(), "$level with $ownDraws draws")
                assertEquals(0, shortRules.hypotheticalShantenCalls, "$level with $ownDraws draws")
                assertEquals(0, shortRules.prospectiveDeclarationCalls, "$level with $ownDraws draws")

                val long = northDiscardSituation(tiles = tiles, liveTiles = 40)
                val longRules = CountingRiichiModule()
                ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, longRules, ExpectationFixtures.opponentModel(level), long.context)
                    .scoreAll(listOf(long.discard))

                assertTrue(longRules.hypotheticalShantenCalls > 0, "$level with enough draws")
                if (isOneShanten) {
                    assertTrue(longRules.prospectiveDeclarationCalls > 0, "$level with enough draws")
                } else {
                    assertEquals(0, longRules.prospectiveDeclarationCalls, "$level with enough draws")
                }
            }
        }
    }

    /** 遠向聽在摸牌次數不足時，仍取得並檢查捨牌後局面的基準打點：0 點時完成，負值時以例外失敗。 */
    @Test
    fun `a distant hand without enough draws still checks its baseline win value`() {
        val situation = northDiscardSituation(tiles = DISTANT_TILES, liveTiles = 8)
        val selfId = situation.context.selfId

        allLevels.forEach { level ->
            /**
             * 以只改寫捨北後局面基準打點的登記模型評分。
             *
             * @param points 捨北後局面的基準打點。
             * @return 評分結果與捨北後局面的基準打點查詢次數。
             */
            fun evaluate(points: Int): Pair<Result<CandidateScore>, Int> {
                var model: CandidateBaselineModel? = null
                val registry = OpponentModelRegistry().apply {
                    register(
                        definition = OpponentModelDefinition(ruleModuleId = ExpectationFixtures.module.id) { module, depth ->
                            CandidateBaselineModel(
                                delegate = riichiModel(module, depth),
                                selfId = selfId,
                                discardedTileId = situation.discard.tile.id,
                                points = points,
                            ).also { model = it }
                        },
                    )
                }
                val evaluator = ExpectedValueEvaluator(
                    level = level,
                    parameters = ExpectationParameters.DEFAULT,
                    module = ExpectationFixtures.module,
                    opponentModel = registry.create(ExpectationFixtures.module, level.readingDepth),
                    context = situation.context,
                )
                val result = runCatching { evaluator.scoreAll(listOf(situation.discard)).single() }
                return result to checkNotNull(model).candidateCalls
            }

            val (zero, zeroCalls) = evaluate(0)
            assertEquals(0.0, zero.getOrThrow().winProbability, "$level")
            assertTrue(zeroCalls > 0, "$level")

            val (negative, negativeCalls) = evaluate(-1000)
            val failure = assertIs<IllegalStateException>(negative.exceptionOrNull(), "$level")
            assertTrue(negativeCalls > 0, "$level")
            assertTrue(failure.message.orEmpty().contains("-1000 for $selfId"), "$level: ${failure.message}")
        }
    }

    /**
     * 每人超過 64 輪時，評分與剛好 64 輪時相同，63 輪時不同。
     *
     * 莊家還沒有捨牌，威脅低，默聽扣除後續風險後仍有正的攻擊價值。立直後不能換牌與默聽可以換牌的後續風險都計入評分，
     * 因此兩種後續風險的輪數都受上限限制。
     */
    @Test
    fun `the estimate looks ahead at most the draw limit`() {
        val dealer = player(Wind.EAST)
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(2), m(3), m(4), p(4), p(5), p(6), p(6), p(7), p(8), s(2), s(3), s(4), s(5)),
                drawn = m(8),
            ),
        )
        val table = table(listOf(dealer, self, player(Wind.WEST), player(Wind.NORTH)))
        val baseContext = context(table, self, legalActions = listOf(RIICHI_GAME_ACTION))
        val eight = checkNotNull(self.hand.lastDrawn)
        val dama = DecisionCandidate.Discard(tile = eight, declaration = null, command = GameCommand.Discard(eight.id))
        val riichi = DecisionCandidate.Discard(tile = eight, declaration = RIICHI_GAME_ACTION, command = GameCommand.Extension(RiichiGameCommand(eight.id)))
        // 可換牌的後續風險輪數取剩餘輪數與攻擊回合數的較小者，攻擊回合數放大後由剩餘輪數決定。
        val parameters = ExpectationParameters(attackTurnsPerShanten = 200)

        /**
         * 在同一局面的牌山前端補上蓋著的牌，使每人有 [drawsPerPlayer] 次摸牌後評分。
         *
         * @param drawsPerPlayer 每位玩家剩餘的摸牌次數。
         * @param scoring 估計參數。
         * @return 依默聽、立直順序排列的評分。
         */
        fun scores(drawsPerPlayer: Int, scoring: ExpectationParameters = parameters): List<CandidateScore> {
            val snapshot = baseContext.snapshot
            val liveTiles = snapshot.tileWall.tiles.size - snapshot.config.reservedTileCount
            val hidden = List(drawsPerPlayer * snapshot.players.size - liveTiles) { IdentifiedTileSnapshot(id = Uuid.random(), face = null) }
            val widened = baseContext.copy(snapshot = snapshot.copy(tileWall = TileWallSnapshot(hidden + snapshot.tileWall.tiles)))
            return ExpectedValueEvaluator(WITH_FUTURE_RISK, scoring, ExpectationFixtures.module, ExpectationFixtures.opponentModel(WITH_FUTURE_RISK), widened)
                .scoreAll(listOf(dama, riichi))
        }

        val atLimit = scores(64)
        val (damaAtLimit, riichiAtLimit) = atLimit
        val (damaBelow, riichiBelow) = scores(63)

        assertEquals(atLimit, scores(100))
        assertNotEquals(damaAtLimit.expectedValue, damaBelow.expectedValue)
        assertNotEquals(riichiAtLimit.expectedValue, riichiBelow.expectedValue)
        assertNotEquals(damaAtLimit.expectedValue, scores(64, parameters.copy(attackTurnsPerShanten = 0))[0].expectedValue)
        assertNotEquals(riichiAtLimit.expectedValue, scores(64, parameters.copy(lockedFutureRiskFactor = 0.0))[1].expectedValue)
    }

    /** 假設的聽牌張數多於還沒看到的牌時，遠向聽手牌的和牌機率與期望值仍是有限值，機率介於 0 到 1。 */
    @Test
    fun `a typical wait larger than the unseen tiles keeps the estimate finite`() {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(4), m(7), p(2), p(5), p(8), s(3), s(6), s(9), Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.Red),
                drawn = Tile.Honor.North,
            ),
        )
        val context = context(fourPlayers(self), self)
        val north = checkNotNull(self.hand.lastDrawn)
        val discard = DecisionCandidate.Discard(tile = north, declaration = null, command = GameCommand.Discard(north.id))
        val parameters = ExpectationParameters(typicalWaitTiles = 1000)

        allLevels.forEach { level ->
            val score = ExpectedValueEvaluator(level, parameters, ExpectationFixtures.module, ExpectationFixtures.opponentModel(level), context).scoreAll(listOf(discard)).single()

            assertTrue(score.expectedValue.isFinite(), "$level expected value ${score.expectedValue}")
            assertTrue(score.winProbability in 0.0..1.0, "$level win probability ${score.winProbability}")
        }
    }

    /** 期望值不是有限值的選項不參與比較；差距在容差內時取前面的選項；全部都不是有限值時選擇第一個選項。 */
    @Test
    fun `options that are not finite are left out of the choice`() {
        /**
         * 建立打出指定牌面、指定期望值的評分。
         *
         * @param tile 打出的牌面。
         * @param value 期望值。
         * @return 評分。
         */
        fun score(tile: Tile, value: Double): CandidateScore {
            val identified = FakeIdentifiedTileFactory.create(tile)
            return CandidateScore(
                candidate = DecisionCandidate.Discard(tile = identified, declaration = null, command = GameCommand.Discard(identified.id)),
                expectedValue = value,
                winProbability = 0.0,
            )
        }
        val notANumber = score(Tile.Honor.East, Double.NaN)
        val finite = score(Tile.Honor.South, -500.0)
        val infinite = score(Tile.Honor.West, Double.POSITIVE_INFINITY)
        val negativeInfinite = score(Tile.Honor.North, Double.NEGATIVE_INFINITY)
        val tied = score(Tile.Honor.White, -500.0 + ExpectedValueEvaluator.EXPECTED_VALUE_TIE_TOLERANCE / 2)
        val better = score(Tile.Honor.Green, -499.0)

        assertEquals(finite, ExpectedValueEvaluator.bestOrFirst(listOf(notANumber, finite, infinite)) { it.expectedValue })
        assertEquals(finite, ExpectedValueEvaluator.bestOrFirst(listOf(negativeInfinite, finite)) { it.expectedValue })
        assertEquals(notANumber, ExpectedValueEvaluator.bestOrFirst(listOf(notANumber, negativeInfinite, infinite)) { it.expectedValue })
        assertEquals(infinite, ExpectedValueEvaluator.bestOrFirst(listOf(infinite, notANumber)) { it.expectedValue })
        assertEquals(finite, ExpectedValueEvaluator.bestOrFirst(listOf(finite, tied)) { it.expectedValue })
        assertEquals(better, ExpectedValueEvaluator.bestOrFirst(listOf(finite, better)) { it.expectedValue })
    }

    /**
     * 鳴牌後打出某張牌的評分不是有限值時，改以其他打法評估鳴牌，鳴牌不因此被放棄。
     *
     * 這張牌也在原本的手牌裡，因此過的評分同樣不是有限值。這裡保護的是鳴牌內部的比較；
     * 最後挑選取期望值最高者而不是第一個有限值，由過與碰都是有限值的碰牌測試保護。
     */
    @Test
    fun `a claim skips a discard after it that has no finite score`() = runTest {
        val (table, self, pon) = ponSituation(ponTile = Tile.Honor.Red, others = listOf(Tile.Honor.Red, Tile.Honor.Red, m(9)))
        val context = context(table, self, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(pon, GameAction.Pass))
        val level = InformationLevel.ADVANCED
        val model = AdjustedOpponentModel(delegate = ExpectationFixtures.opponentModel(level), danger = { if (it == p(7)) Double.NaN else null })

        val command = ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, ExpectationFixtures.module, model, context).decide(ExpectationFixtures.services)

        assertEquals(GameCommand.RespondToDiscard(pon, reactionId, pon.withTiles), command)
    }

    /** 所有選項的評分都不是有限值時，選擇候選清單中的第一個選項：回應捨牌時為過。 */
    @Test
    fun `a choice with no finite option takes the first candidate`() = runTest {
        val (table, self, pon) = ponSituation(ponTile = Tile.Honor.Red, others = listOf(Tile.Honor.Red, Tile.Honor.Red, m(9)))
        val context = context(table, self, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(pon, GameAction.Pass))
        val level = InformationLevel.ADVANCED
        val model = AdjustedOpponentModel(delegate = ExpectationFixtures.opponentModel(level), danger = { Double.NaN })

        val command = ExpectedValueEvaluator(level, ExpectationParameters.DEFAULT, ExpectationFixtures.module, model, context).decide(ExpectationFixtures.services)

        assertEquals(GameCommand.RespondToDiscard(GameAction.Pass, reactionId), command)
    }

    /** 登記的對手模型回傳的危險度不是 0 到 1 的數字時，兩種讀牌深度的決策都以例外失敗。剛好 0 或 1 則接受。 */
    @Test
    fun `a discard danger outside zero to one fails the decision`() = runTest {
        val (table, self, pon) = ponSituation(ponTile = Tile.Honor.Red, others = listOf(Tile.Honor.Red, Tile.Honor.Red, m(9)))
        val context = context(table, self, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(pon, GameAction.Pass))
        val levels = ReadingDepth.entries.map { InformationLevel.ADVANCED.copy(readingDepth = it) }

        levels.forEach { level -> assertEquals(GameCommand.RespondToDiscard(pon, reactionId, pon.withTiles), strategy(level).decideGameCommand(context)) }
        levels.forEach { level ->
            listOf(Double.NaN, -0.1, 1.5).forEach { danger ->
                val strategy = strategyWithModel(level) { module, depth ->
                    AdjustedOpponentModel(delegate = riichiModel(module, depth), danger = { if (it == p(7)) danger else null })
                }
                assertFailsWith<IllegalStateException>("$level $danger") { strategy.decideGameCommand(context) }
            }
            listOf(0.0, 1.0).forEach { danger ->
                val strategy = strategyWithModel(level) { module, depth -> AdjustedOpponentModel(delegate = riichiModel(module, depth), danger = { danger }) }
                strategy.decideGameCommand(context)
            }
        }
    }

    /** 登記的對手模型回傳負的基準打點時，決策以例外失敗。0 點則接受。 */
    @Test
    fun `a negative baseline win value fails the decision`() = runTest {
        val (table, self, pon) = ponSituation(ponTile = Tile.Honor.Red, others = listOf(Tile.Honor.Red, Tile.Honor.Red, m(9)))
        val context = context(table, self, phase = AiDecisionPhase.RespondingToDiscard, legalActions = listOf(pon, GameAction.Pass))

        allLevels.forEach { level ->
            val negative = strategyWithModel(level) { module, depth -> AdjustedOpponentModel(delegate = riichiModel(module, depth), baseline = { -1000 }) }
            val zero = strategyWithModel(level) { module, depth -> AdjustedOpponentModel(delegate = riichiModel(module, depth), baseline = { 0 }) }

            assertFailsWith<IllegalStateException>("$level") { negative.decideGameCommand(context) }
            zero.decideGameCommand(context)
        }
    }

    /** 只有已立直的高威脅對手回傳負的基準打點時，只防守高威脅對手的中級決策也以例外失敗。0 點則接受。 */
    @Test
    fun `a negative baseline win value of a high threat fails the decision`() = runTest {
        val dealer = player(Wind.EAST, discards = listOf(Tile.Honor.North, Tile.Honor.White, p(7)), riichi = true)
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(2), m(3), s(7), s(8), s(9), p(4), p(6), p(7), p(7), m(5), s(5), m(8)),
                drawn = s(2),
            ),
        )
        val table = table(listOf(dealer, self, player(Wind.WEST), player(Wind.NORTH)), liveTiles = 24)
        val level = InformationLevel.INTERMEDIATE

        /**
         * 只把莊家的基準打點改成 [points] 的策略。
         *
         * @param points 莊家的基準打點。
         * @return 使用該對手模型的中級策略。
         */
        fun dealerBaseline(points: Int) = strategyWithModel(level) { module, depth ->
            AdjustedOpponentModel(delegate = riichiModel(module, depth), baseline = { if (it == dealer.id) points else null })
        }

        assertFailsWith<IllegalStateException> { dealerBaseline(-1000).decideGameCommand(context(table, self)) }
        dealerBaseline(0).decideGameCommand(context(table, self))
    }

    /** 剛好九種么九牌、其他牌也連不起來的手牌和牌機率很低，宣告途中流局。接近聽牌的手牌則繼續。 */
    @Test
    fun `an abortive draw is declared only for a hopeless hand`() = runTest {
        val kyuushu = GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)
        val hopeless = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(
                    m(1), m(9), p(1), p(9), s(1),
                    Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North,
                    m(4), p(6), s(3), s(7),
                ),
                drawn = p(3),
            ),
        )
        val ready = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(2), m(3), m(4), m(5), m(6), m(7), m(8), m(9), p(1), p(1), s(3), s(4)),
                drawn = Tile.Honor.East,
            ),
        )

        assertEquals(
            expected = GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai),
            actual = strategy(InformationLevel.INTERMEDIATE).decideGameCommand(context(fourPlayers(hopeless), hopeless, legalActions = listOf(kyuushu))),
        )
        assertIs<GameCommand.Discard>(
            value = strategy(InformationLevel.INTERMEDIATE).decideGameCommand(context(fourPlayers(ready), ready, legalActions = listOf(kyuushu))),
        )
        val neverDeclares = ExpectationParameters(abortiveDrawWinProbability = 0.0)
        assertIs<GameCommand.Discard>(
            value = strategy(InformationLevel.INTERMEDIATE, neverDeclares)
                .decideGameCommand(context(fourPlayers(hopeless), hopeless, legalActions = listOf(kyuushu))),
            message = "the strategy must use the parameters it was given",
        )
    }

    /** 立直後規則強制打出摸到的牌，所有等級都只打出那張牌。 */
    @Test
    fun `a forced discard is obeyed`() = runTest {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(2), m(3), m(4), p(4), p(5), p(6), p(7), p(8), p(9), s(2), s(3), s(4), s(5)),
                drawn = m(5),
            ),
            riichi = true,
        )
        val table = fourPlayers(self)

        allLevels.forEach { level ->
            assertEquals(GameCommand.Discard(checkNotNull(self.hand.lastDrawn).id), strategy(level).decideGameCommand(context(table, self)))
        }
    }

    /** 同一局面重複詢問得到相同決策，且打出的牌一定在自己手中。 */
    @Test
    fun `decisions are deterministic and use own tiles`() = runTest {
        val self = player(
            wind = Wind.SOUTH,
            hand = hand(
                tiles = listOf(m(1), m(3), m(5), p(2), p(4), p(8), s(1), s(6), s(9), Tile.Honor.East, Tile.Honor.Red, m(9), p(9)),
                drawn = s(4),
            ),
        )
        val table = fourPlayers(self)
        val ownIds = self.hand.standingTiles.map { it.id }.toSet()

        allLevels.forEach { level ->
            val first = strategy(level).decideGameCommand(context(table, self))
            val second = strategy(level).decideGameCommand(context(table, self))
            assertEquals(first, second)
            assertTrue(assertIs<GameCommand.Discard>(first).tileId in ownIds)
        }
    }

    /**
     * 將 [self] 放在第二個座位，其他三家沒有手牌的四人桌。
     *
     * @param self 南家及測試決策者。
     * @return 依東、[self]、西、北順序排列的四人桌。
     */
    private fun fourPlayers(self: MahjongPlayer): TableState = table(listOf(player(Wind.EAST), self, player(Wind.WEST), player(Wind.NORTH)))

    /**
     * 取得命令打出的牌面。
     *
     * @param table 執行命令前的桌況。
     * @param self 執行命令的玩家。
     * @param command 待檢查的遊戲命令。
     * @return 命令指定牌識別碼對應的手牌牌面。
     */
    private fun discardedTile(
        table: TableState,
        self: MahjongPlayer,
        command: GameCommand,
    ): Tile {
        val tileId = assertIs<GameCommand.Discard>(command).tileId
        return table.players.first { it.id == self.id }.hand.standingTiles.first { it.id == tileId }.tile
    }

    /**
     * 西家剛打出 [ponTile]、南家可以用手中兩張碰的局面。
     *
     * 南家手牌：一二三萬、七八九筒、五六條、一一條，加上三張 [others]。
     *
     * @param ponTile 西家剛打出的牌面。
     * @param others 南家手牌中補足牌型的三張牌。
     * @return 桌況、南家玩家與對應的碰牌合法動作。
     */
    private fun ponSituation(ponTile: Tile, others: List<Tile>): Triple<TableState, MahjongPlayer, GameAction.Pon> {
        val self = player(Wind.SOUTH, hand = hand(listOf(m(1), m(2), m(3), p(7), p(8), p(9), s(5), s(6), s(1), s(1)) + others))
        val west = player(Wind.WEST, discards = listOf(ponTile))
        val table = table(listOf(player(Wind.EAST), self, west, player(Wind.NORTH)))
        val seatedSelf = table.players.first { it.id == self.id }
        val claimed = table.players.first { it.id == west.id }.discardPile.entries.last().tile
        val withTiles = seatedSelf.hand.tiles.filter { it.tile == ponTile }.take(2).map { it.id }
        return Triple(table, seatedSelf, GameAction.Pon(tileId = claimed.id, withTiles = withTiles))
    }

    /**
     * 建立以 [model] 作為日麻登記對手模型的策略。
     *
     * @param level 策略的資訊等級。
     * @param model 依規則模組與讀牌深度建立對手模型的方式。
     * @return 使用該對手模型登記的策略。
     */
    private fun strategyWithModel(
        level: InformationLevel,
        model: (MahjongRuleModule<*>, ReadingDepth) -> OpponentModel,
    ): ExpectedValueAiStrategy = ExpectedValueAiStrategy(
        level = level,
        services = RegisteredAiStrategyServices(
            moduleRegistry = ExpectationFixtures.moduleRegistry,
            extensionActionRegistry = ExpectationFixtures.extensionRegistry,
            opponentModelRegistry = OpponentModelRegistry().apply { register(OpponentModelDefinition(ExpectationFixtures.module.id, model)) },
            ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
        ),
    )

    /**
     * 未經登記表包裝的內建日麻對手模型。
     *
     * @param module 本局的規則模組。
     * @param depth 讀牌深度。
     * @return 日麻對手模型。
     */
    private fun riichiModel(module: MahjongRuleModule<*>, depth: ReadingDepth): OpponentModel = RiichiOpponentModel(rules = module.createPositionRules(), readingDepth = depth)

    /**
     * 改寫部分估計的對手模型，其他估計交給 [delegate]。
     *
     * @property delegate 提供其他估計的對手模型。
     * @property danger 依牌面改寫的危險度。回傳 null 時使用 [delegate] 的估計。
     * @property baseline 依玩家改寫的基準打點。回傳 null 時使用 [delegate] 的估計。
     */
    private class AdjustedOpponentModel(
        private val delegate: OpponentModel,
        private val danger: (Tile) -> Double? = { null },
        private val baseline: (Uuid) -> Int? = { null },
    ) : OpponentModel by delegate {
        override fun baselineWinValue(view: PositionView, playerId: Uuid): Int = baseline(playerId) ?: delegate.baselineWinValue(view, playerId)

        override fun discardDanger(
            view: PositionView,
            opponentId: Uuid,
            tile: Tile,
        ): Double = danger(tile) ?: delegate.discardDanger(view, opponentId, tile)
    }

    /**
     * 南家立牌為 [tiles]、剛摸到北，其他三家沒有手牌的局面，以及打出北的候選。
     *
     * @param tiles 南家的立牌。
     * @param liveTiles 牌山中扣除王牌後還能摸的張數。
     * @return 南家的決策情境與打出北的候選。
     */
    private fun northDiscardSituation(tiles: List<Tile>, liveTiles: Int): NorthDiscardSituation {
        val self = player(wind = Wind.SOUTH, hand = hand(tiles = tiles, drawn = Tile.Honor.North))
        val table = table(listOf(player(Wind.EAST), self, player(Wind.WEST), player(Wind.NORTH)), liveTiles = liveTiles)
        val north = checkNotNull(self.hand.lastDrawn)
        return NorthDiscardSituation(
            context = context(table, self),
            discard = DecisionCandidate.Discard(tile = north, declaration = null, command = GameCommand.Discard(north.id)),
        )
    }

    /**
     * 打出剛摸到的北的決策情境。
     *
     * @property context 南家的決策情境。
     * @property discard 打出北的候選。
     */
    private data class NorthDiscardSituation(
        val context: AiDecisionContext,
        val discard: DecisionCandidate.Discard,
    )

    /** 記錄假設進張的向聽計算與預備宣告查詢次數的日麻規則模組，其他規則交給內建日麻。 */
    private class CountingRiichiModule : MahjongRuleModule<RiichiRuleConfig> by ExpectationFixtures.module {
        /** 手牌含假設摸進的牌（識別碼為 [Uuid.NIL]）的向聽計算次數。 */
        var hypotheticalShantenCalls: Int = 0
            private set

        /** 預備宣告的查詢次數。 */
        var prospectiveDeclarationCalls: Int = 0
            private set

        override fun createShantenCalculator(): ShantenCalculator {
            val delegate = ExpectationFixtures.module.createShantenCalculator()
            return object : ShantenCalculator by delegate {
                override fun calculate(hand: Hand): ShantenResult {
                    if (hand.allTiles.any { it.id == Uuid.NIL }) hypotheticalShantenCalls++
                    return delegate.calculate(hand)
                }
            }
        }

        override fun createPositionRules(): PositionRules {
            val delegate = ExpectationFixtures.module.createPositionRules()
            return object : PositionRules by delegate {
                override fun prospectiveDeclarations(view: PositionView, hand: Hand): Set<GameAction.Extension> {
                    prospectiveDeclarationCalls++
                    return delegate.prospectiveDeclarations(view, hand)
                }
            }
        }
    }

    /**
     * 只改寫評估者打出指定牌後局面的自己基準打點，其他估計交給 [delegate]。
     *
     * 評估者手牌已沒有該牌、牌河最後一張是該牌時，視為打出該牌後的局面。
     *
     * @property delegate 提供其他估計的對手模型。
     * @property selfId 評估者的玩家 ID。
     * @property discardedTileId 假設打出的牌張 ID。
     * @property points 打出該牌後局面的基準打點。
     */
    private class CandidateBaselineModel(
        private val delegate: OpponentModel,
        private val selfId: Uuid,
        private val discardedTileId: Uuid,
        private val points: Int,
    ) : OpponentModel by delegate {
        /** 打出該牌後局面的基準打點查詢次數。 */
        var candidateCalls: Int = 0
            private set

        override fun baselineWinValue(view: PositionView, playerId: Uuid): Int {
            val evaluator = view.evaluator
            val isCandidate = playerId == selfId &&
                view.evaluatorId == selfId &&
                (evaluator.hand.standingTiles + listOfNotNull(evaluator.hand.lastDrawn)).none { it.id == discardedTileId } &&
                evaluator.discardPile.entries.lastOrNull()?.tile?.id == discardedTileId
            if (!isCandidate) return delegate.baselineWinValue(view, playerId)
            candidateCalls++
            return points
        }
    }

    /** 測試常數。 */
    private companion object {
        /** 高級另外計入後續風險，用於驗證後續風險的計算。 */
        val WITH_FUTURE_RISK: InformationLevel = InformationLevel.ADVANCED.copy(considersFutureRisk = true)

        /** 一向聽：打出北後差一張聽牌。 */
        val ONE_SHANTEN_TILES: List<Tile> = listOf(m(1), m(2), m(3), p(4), p(5), p(6), s(7), s(8), m(6), m(7), s(9), s(9), Tile.Honor.East)

        /** 遠向聽：打出北後沒有對子與搭子。 */
        val DISTANT_TILES: List<Tile> = listOf(
            m(1), m(4), m(7), p(2), p(5), p(8), s(3), s(6), s(9),
            Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.Red,
        )
    }
}
