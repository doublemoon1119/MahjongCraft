package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionContext
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentReadContext
import com.doublemoon1119.mahjongcraft.logic.module.DeclarationEffect
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.characters
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.registerSichuanComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** 驗證四川麻將規則查詢與正式結算一致，並只依評估者看得到的狀態回答。 */
class SichuanPositionRulesTest {
    /** 自摸的和牌價值等於正式自摸結算的收入。 */
    @Test
    fun `self-draw value matches the formal settlement`() {
        val table = table(plainHand())
        val subject = table.players[SUBJECT]
        val module = module()

        val formal = checkNotNull(module.declareTsumo(table, subject.copy(hand = subject.hand.copy(lastDrawn = winningTile()))))

        assertEquals(WinValue.Points(formal.totalGained), module.createPositionRules().winValue(view(table), subject.hand, WINNING_VALUE, isTsumo = true))
    }

    /** 榮和的和牌價值等於一家放槍時正式結算的收入。 */
    @Test
    fun `discard win value matches the formal settlement of one discarder`() {
        val table = table(plainHand())
        val subject = table.players[SUBJECT]
        val module = module()

        val formal = checkNotNull(module.declareRon(table, subject, winningTile(), table.players[0].id, isRobbingKan = false))

        assertEquals(WinValue.Points(formal.totalGained), module.createPositionRules().winValue(view(table), subject.hand, WINNING_VALUE, isTsumo = false))
    }

    /** 已經和牌離場的玩家不付自摸的錢，與正式結算相同。 */
    @Test
    fun `players who already left do not pay for a self-draw`() {
        val full = table(plainHand())
        val table = full.copy(finishedPlayerIds = setOf(full.players[LEFT].id))
        val subject = table.players[SUBJECT]
        val module = module()

        val formal = checkNotNull(module.declareTsumo(table, subject.copy(hand = subject.hand.copy(lastDrawn = winningTile()))))
        val value = assertIs<WinValue.Points>(module.createPositionRules().winValue(view(table), subject.hand, WINNING_VALUE, isTsumo = true))

        assertEquals(formal.totalGained, value.points)
        val everyone = assertIs<WinValue.Points>(module.createPositionRules().winValue(view(full), subject.hand, WINNING_VALUE, isTsumo = true))
        assertEquals(everyone.points * (OPPONENTS - 1) / OPPONENTS, value.points)
    }

    /** 番數照封頂計分，未達起和番數時不能和。 */
    @Test
    fun `the fan cap and the minimum fan to win apply`() {
        val cappedModule = module(SichuanRuleConfig(scoreConfig = SichuanScoreConfig(fanCap = 1)))
        val flush = table(fullFlushHand(), config = cappedModule.config)
        val formal = checkNotNull(cappedModule.declareRon(flush, flush.players[SUBJECT], winningTile(), flush.players[0].id, isRobbingKan = false))

        assertEquals(
            expected = WinValue.Points(formal.totalGained),
            actual = cappedModule.createPositionRules().winValue(view(flush), flush.players[SUBJECT].hand, WINNING_VALUE, isTsumo = false),
        )
        val strictConfig = SichuanRuleConfig(minimumWinConstraint = 1)
        val plain = table(plainHand(), config = strictConfig)
        assertEquals(WinValue.NotWinnable, module(strictConfig).createPositionRules().winValue(view(plain), plain.players[SUBJECT].hand, WINNING_VALUE, isTsumo = false))
    }

    /** 自摸改成多算一番時，未封頂與已封頂的自摸價值都等於正式結算的收入。 */
    @Test
    fun `self-draw value matches the formal settlement when the bonus adds a fan`() {
        listOf(
            SichuanScoreConfig(selfDrawBonus = SichuanSelfDrawBonus.ADD_FAN) to plainHand(),
            SichuanScoreConfig(selfDrawBonus = SichuanSelfDrawBonus.ADD_FAN, fanCap = 1) to fullFlushHand(),
        ).forEach { (scoreConfig, hand) ->
            val module = module(SichuanRuleConfig(scoreConfig = scoreConfig))
            val table = table(hand, config = module.config)
            val subject = table.players[SUBJECT]

            val formal = checkNotNull(module.declareTsumo(table, subject.copy(hand = subject.hand.copy(lastDrawn = winningTile()))))

            assertEquals(WinValue.Points(formal.totalGained), module.createPositionRules().winValue(view(table), subject.hand, WINNING_VALUE, isTsumo = true))
        }
    }

    /** 手上還有定缺那門的牌時不能和。 */
    @Test
    fun `a hand holding its void suit cannot win`() {
        val table = table(plainHand(), components = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Character))

        assertEquals(WinValue.NotWinnable, module().createPositionRules().winValue(view(table), table.players[SUBJECT].hand, WINNING_VALUE, isTsumo = false))
    }

    /** 放過和牌後，番數沒有更高的榮和不能和，番數更高的榮和與自摸不受限制。 */
    @Test
    fun `a passed win blocks discard wins that are not worth more`() {
        val passed = ComponentSet.EMPTY.with(SichuanPlayerComponents.PASSED_WIN_FAN, 0)
        val plain = table(plainHand(), components = passed)
        val flush = table(fullFlushHand(), components = passed)
        val rules = module().createPositionRules()

        assertEquals(WinValue.NotWinnable, rules.winValue(view(plain), plain.players[SUBJECT].hand, WINNING_VALUE, isTsumo = false))
        assertIs<WinValue.Points>(rules.winValue(view(plain), plain.players[SUBJECT].hand, WINNING_VALUE, isTsumo = true))
        assertIs<WinValue.Points>(rules.winValue(view(flush), flush.players[SUBJECT].hand, WINNING_VALUE, isTsumo = false))
    }

    /** 放過和牌的番數只有本人看得到。 */
    @Test
    fun `the passed win fan is visible only to its owner`() {
        val table = table(plainHand(), components = ComponentSet.EMPTY.with(SichuanPlayerComponents.PASSED_WIN_FAN, 2))
        val subjectId = table.players[SUBJECT].id

        assertEquals(2, view(table).evaluator.componentViews[SichuanPlayerComponentViews.PASSED_WIN_FAN])
        assertNull(view(table, observer = 0).player(subjectId).componentViews[SichuanPlayerComponentViews.PASSED_WIN_FAN])
    }

    /** 四川麻將沒有宣告，任何擴充動作都沒有宣告效果。 */
    @Test
    fun `no declaration has an effect`() {
        val table = table(plainHand())
        val rules = module().createPositionRules()

        assertEquals(emptySet(), rules.prospectiveDeclarations(view(table), table.players[SUBJECT].hand))
        assertEquals(DeclarationEffect.NONE, rules.declarationEffect(view(table), GameAction.Extension(TestExtensionAction)))
    }

    /**
     * 建立規則模組。
     *
     * @param config 規則設定。
     * @return 規則模組。
     */
    private fun module(config: SichuanRuleConfig = SichuanRuleConfig()): SichuanRuleModule = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config)

    /**
     * 建立四人桌況，第二位是受測玩家。每位玩家都已打過一張牌，因此不是天胡、地胡。
     *
     * @param hand 受測玩家的手牌。
     * @param config 規則設定。
     * @param components 受測玩家的規則資料。
     * @return 桌況。
     */
    private fun table(
        hand: List<IdentifiedTile>,
        config: SichuanRuleConfig = SichuanRuleConfig(),
        components: ComponentSet = ComponentSet.EMPTY,
    ): TableState {
        val players = Wind.entries.mapIndexed { index, wind ->
            FakeMahjongPlayerFactory.create(
                initialSeat = wind,
                hand = if (index == SUBJECT) Hand(tiles = hand) else Hand(),
                discardPile = SichuanDiscardPile().discardTile(tile(Tile.Suit.Bamboo, 1)),
                components = if (index == SUBJECT) components else ComponentSet.EMPTY,
            )
        }
        return FakeTableStateFactory.create(
            players = players,
            dealerPlayerId = players.first().id,
            config = config,
            tileWall = TileWall(List(SichuanTestTables.LIVE_TILES) { tile(Tile.Suit.Bamboo, 9) }),
        )
    }

    /**
     * 以 [observer] 座位的玩家為觀察者的視角，玩家組件依正式公開範圍投影。
     *
     * @param table 權威桌況。
     * @param observer 觀察者的座位。
     * @return 查詢視角。
     */
    private fun view(table: TableState, observer: Int = SUBJECT): PositionView {
        val observerId = table.players[observer].id
        val registry = ComponentRegistryImpl().apply {
            BuiltInComponentOwners.ALL.forEach(::registerOwner)
            registerSichuanComponents(this)
            freeze()
        }
        val snapshot = table.toSnapshot(setOf(observerId))
        return PositionView(
            snapshot = snapshot.copy(
                players = snapshot.players.map { player ->
                    val owner: MahjongPlayer = table.players.single { it.id == player.id }
                    player.copy(
                        componentViews = registry.project(
                            context = ComponentProjectionContext(
                                ruleModuleId = "test:sichuan",
                                tableState = table,
                                ownerType = BuiltInComponentOwners.PLAYER,
                                owner = owner,
                                reader = ComponentReadContext.Player(observerId),
                            ),
                            components = owner.components,
                        ),
                    )
                },
            ),
            evaluatorId = observerId,
        )
    }

    /**
     * 萬子與筒子兩門、單騎五筒的平和手牌，0 番。
     *
     * @return 十三張手牌。
     */
    private fun plainHand(): List<IdentifiedTile> = characters(1, 2, 3, 4, 5, 6, 7, 8, 9) +
        listOf(tile(Tile.Suit.Dot, 2), tile(Tile.Suit.Dot, 3), tile(Tile.Suit.Dot, 4), tile(Tile.Suit.Dot, 5))

    /**
     * 清一色筒子、單騎五筒的手牌。
     *
     * @return 十三張手牌。
     */
    private fun fullFlushHand(): List<IdentifiedTile> = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 5).map { tile(Tile.Suit.Dot, it) }

    /**
     * 建立一張新的和牌張。
     *
     * @return 五筒。
     */
    private fun winningTile(): IdentifiedTile = tile(Tile.Suit.Dot, 5)

    /** 測試常數。 */
    private companion object {
        /** 受測玩家的座位。 */
        const val SUBJECT = 1

        /** 已經和牌離場的玩家的座位。目前輪到的玩家是東家，不能是離場的玩家。 */
        const val LEFT = 2

        /** 受測玩家的對手數。 */
        const val OPPONENTS = 3

        /** 受測玩家等待的牌值。 */
        val WINNING_VALUE = TileValue(Tile.Numeric(Tile.Suit.Dot, 5))
    }
}

/** 測試用的擴充動作。 */
private data object TestExtensionAction : ExtensionGameAction {
    override val id: String = "test:extension"
}
