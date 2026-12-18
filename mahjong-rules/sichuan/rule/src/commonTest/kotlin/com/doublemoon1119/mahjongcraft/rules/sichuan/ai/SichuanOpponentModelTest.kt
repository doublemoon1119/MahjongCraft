package com.doublemoon1119.mahjongcraft.rules.sichuan.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionContext
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentReadContext
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.registerSichuanComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證四川麻將對手模型只依公開資訊估計對手威脅、捨牌危險度與打點。 */
class SichuanOpponentModelTest {
    /** 受測的對手模型。 */
    private val model = SichuanOpponentModel(scoreConfig = SichuanScoreConfig(), readingDepth = ReadingDepth.BASIC)

    /** 對手定缺的那一門對這位對手完全安全，其他門仍有危險。定缺從評估者看得到的公開資料讀取。 */
    @Test
    fun `tiles of the opponent's void suit are safe against that opponent`() {
        val table = table(opponentComponents = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Dot))
        val opponentId = table.players[OPPONENT].id

        assertEquals(0.0, model.discardDanger(view(table), opponentId, Tile.Numeric(Tile.Suit.Dot, 5)))
        assertTrue(model.discardDanger(view(table), opponentId, Tile.Numeric(Tile.Suit.Bamboo, 5)) > 0.0)
    }

    /** 還沒定缺的對手，任何一門都有危險。 */
    @Test
    fun `every suit is dangerous before the opponent chooses a void suit`() {
        val table = table()

        Tile.Suit.entries.forEach { suit ->
            assertTrue(model.discardDanger(view(table), table.players[OPPONENT].id, Tile.Numeric(suit, 5)) > 0.0, "$suit")
        }
    }

    /** 已經和牌離開這一局的對手不會再和牌，不需要防守。 */
    @Test
    fun `an opponent who already won needs no defence`() {
        val base = table()
        val opponentId = base.players[OPPONENT].id
        val table = base.copy(finishedPlayerIds = setOf(opponentId))

        assertEquals(0.0, model.threat(view(table), opponentId).readyProbability)
        assertEquals(0.0, model.discardDanger(view(table), opponentId, Tile.Numeric(Tile.Suit.Bamboo, 5)))
    }

    /** 全是同一門的碰讓估計的打點變大，但不超過封頂。 */
    @Test
    fun `one-suit pungs raise the expected value up to the cap`() {
        val plain = table()
        val pungs = table(opponentMelds = listOf(pon(Tile.Suit.Bamboo, 2), pon(Tile.Suit.Bamboo, 7)))
        val capped = SichuanOpponentModel(scoreConfig = SichuanScoreConfig(fanCap = 2), readingDepth = ReadingDepth.BASIC)

        val plainValue = model.threat(view(plain), plain.players[OPPONENT].id).expectedWinValue
        val pungsValue = model.threat(view(pungs), pungs.players[OPPONENT].id).expectedWinValue
        val cappedValue = capped.threat(view(pungs), pungs.players[OPPONENT].id).expectedWinValue

        assertTrue(pungsValue > plainValue, "pungs $pungsValue must exceed plain $plainValue")
        assertEquals(1 shl 2, cappedValue)
    }

    /**
     * 建立四人桌況，第二位是受估計的對手，第三位是評估者。
     *
     * @param opponentComponents 對手的玩家組件。
     * @param opponentMelds 對手的副露。
     * @return 桌況。
     */
    private fun table(
        opponentComponents: ComponentSet = ComponentSet.EMPTY,
        opponentMelds: List<Meld> = emptyList(),
    ): TableState = SichuanTestTables.table(
        subject = SichuanTestTables.player(wind = Wind.SOUTH, hand = Hand(melds = opponentMelds), components = opponentComponents),
    )

    /**
     * 以第三位玩家為評估者的視角，玩家組件依正式公開範圍投影。
     *
     * @param table 權威桌況。
     * @return 查詢視角。
     */
    private fun view(table: TableState): PositionView {
        val evaluatorId = table.players[EVALUATOR].id
        val registry = ComponentRegistryImpl().apply {
            BuiltInComponentOwners.ALL.forEach(::registerOwner)
            registerSichuanComponents(this)
            freeze()
        }
        val snapshot = table.toSnapshot(setOf(evaluatorId))
        return PositionView(
            snapshot = snapshot.copy(
                players = snapshot.players.map { player ->
                    val owner = table.players.single { it.id == player.id }
                    player.copy(
                        componentViews = registry.project(
                            context = ComponentProjectionContext(
                                ruleModuleId = "test:sichuan",
                                tableState = table,
                                ownerType = BuiltInComponentOwners.PLAYER,
                                owner = owner,
                                reader = ComponentReadContext.Player(evaluatorId),
                            ),
                            components = owner.components,
                        ),
                    )
                },
            ),
            evaluatorId = evaluatorId,
        )
    }

    /**
     * 建立碰副露。
     *
     * @param suit 花色。
     * @param value 點數。
     * @return 三張相同牌面組成的碰副露。
     */
    private fun pon(suit: Tile.Suit, value: Int): Meld = FakeMeldFactory.create(
        type = MeldType.Pon,
        tiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(suit, value)) },
        sourceDirection = RelativeDirection.Left,
    )

    /** 測試常數。 */
    private companion object {
        /** 受估計的對手座位。 */
        const val OPPONENT = 1

        /** 評估者座位。 */
        const val EVALUATOR = 2
    }
}
