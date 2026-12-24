package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawContext
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawDecision
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.player
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.fanTypes
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 國標麻將從桌況判斷和牌情境、計番與付款。和牌者都坐南。 */
class GuobiaoSettlementTest {
    private val module = GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoRuleConfig())

    /** 和別人的牌時，打出的人付 8 加番數，另外兩人各付 8。自摸時三人都付 8 加番數。 */
    @Test
    fun `payments add the fan to the base of eight`() {
        val state = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT)))
        val winner = state.players[SOUTH]
        val discarder = state.players[WEST].id

        val ron = assertNotNull(module.declareRon(state, winner, tile("9p"), discarder, isRobbingKan = false))
        val tsumo = assertNotNull(module.declareTsumo(state, winner.copy(hand = winner.hand.copy(lastDrawn = tile("9p")))))

        val ronFan = assertIs<GuobiaoHandValueResult>(ron.handValueResult).totalFan
        val tsumoFan = assertIs<GuobiaoHandValueResult>(tsumo.handValueResult).totalFan
        val opponents = state.players.map { it.id } - winner.id
        assertEquals(opponents.associateWith { if (it == discarder) 8 + ronFan else 8 }, ron.settlement.paymentsByPlayerId)
        assertEquals(24 + ronFan, ron.settlement.totalGained)
        assertEquals(opponents.associateWith { 8 + tsumoFan }, tsumo.settlement.paymentsByPlayerId)
    }

    /** 花牌計入付款，但不能用來湊起和番數。 */
    @Test
    fun `flowers are paid but do not help reach the minimum`() {
        val flowers = GuobiaoTileTypes.ALL.map(::flower)
        val strong = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT), flowers = flowers.take(2)))
        val plain = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT)))
        val weak = table(player(Wind.SOUTH, hand(WEAK_WAIT), flowers = flowers))

        assertEquals(2, ronFan(strong) - ronFan(plain))
        assertNull(module.declareRon(weak, weak.players[SOUTH], tile("9p"), weak.players[WEST].id, isRobbingKan = false))
    }

    /** 開槓後直接補到的牌自摸是槓上開花。中間補過花時只算自摸，門前清的手牌由不求人包含自摸。 */
    @Test
    fun `a flower after a kong cancels the replacement win`() {
        val kong = GameAction.Kan(GameAction.KanType.CLOSED_KAN, Uuid.random(), emptyList())
        val kongHand = hand("123456789m1p", melds = listOf("ankan EEEE"), drawn = tile("1p"))

        val direct = tsumoFans(kongHand, listOf(GameAction.Draw, kong, GameAction.Draw))
        val afterFlower = tsumoFans(kongHand, listOf(GameAction.Draw, kong, GameAction.Draw, GUOBIAO_REVEAL_FLOWER_ACTION, GameAction.Draw))

        assertContains(direct, GuobiaoFanType.OutWithReplacementTile)
        assertFalse(GuobiaoFanType.OutWithReplacementTile in afterFlower)
        assertContains(afterFlower, GuobiaoFanType.FullyConcealedHand)
    }

    /** 牌牆摸完時，自摸是妙手回春，和別人打出的牌是海底撈月。 */
    @Test
    fun `the end of the wall scores the last tile fans`() {
        val state = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT)), wall = emptyList())
        val winner = state.players[SOUTH]

        val ron = assertNotNull(module.declareRon(state, winner, tile("9p"), state.players[WEST].id, isRobbingKan = false))
        val tsumo = assertNotNull(module.declareTsumo(state, winner.copy(hand = winner.hand.copy(lastDrawn = tile("9p")))))

        assertContains(assertIs<GuobiaoHandValueResult>(ron.handValueResult).fanTypes(), GuobiaoFanType.LastTileClaim)
        assertContains(assertIs<GuobiaoHandValueResult>(tsumo.handValueResult).fanTypes(), GuobiaoFanType.LastTileDraw)
    }

    /** 搶別人的加槓計搶槓和，由加槓的人付番數。 */
    @Test
    fun `robbing a kong is paid by the player who declared it`() {
        val state = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT)))
        val declarer = state.players[NORTH].id

        val win = assertNotNull(module.declareRon(state, state.players[SOUTH], tile("9p"), declarer, isRobbingKan = true))

        assertContains(assertIs<GuobiaoHandValueResult>(win.handValueResult).fanTypes(), GuobiaoFanType.RobbingTheKong)
        assertEquals(declarer, win.settlement.paymentsByPlayerId.maxBy { it.value }.key)
    }

    /** 牌河與明的副露裡已有另外三張時計和絕張。暗槓與被碰走的牌不重複計算。 */
    @Test
    fun `the last visible copy scores the last tile fan`() {
        val shown = table(
            player(Wind.SOUTH, hand(QUALIFYING_WAIT)),
            player(Wind.EAST, discards = tiles("9p")),
            player(Wind.NORTH, discards = tiles("99p")),
        )
        val pung = hand("", melds = listOf("pon 999p"))
        val claimed = table(
            player(Wind.SOUTH, hand(QUALIFYING_WAIT)),
            player(Wind.EAST, hand = pung),
            player(Wind.NORTH, discards = listOf(pung.melds.single().tiles.first())),
        )
        val onlyTwo = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT)), player(Wind.EAST, discards = tiles("99p")))

        assertContains(ronFans(shown), GuobiaoFanType.LastTile)
        assertContains(ronFans(claimed), GuobiaoFanType.LastTile)
        assertFalse(GuobiaoFanType.LastTile in ronFans(onlyTwo))
    }

    /** 規則查詢的和牌價值與正式結算的收入相同。番數不足時不能和。 */
    @Test
    fun `the win value matches the settlement`() {
        val state = table(
            player(Wind.SOUTH, hand(QUALIFYING_WAIT), flowers = listOf(flower(GuobiaoTileTypes.SPRING))),
            player(Wind.EAST, discards = tiles("999p")),
        )
        val winner = state.players[SOUTH]
        val view = view(state)
        val rules = module.createPositionRules()
        val winning = TileValue(tile("9p").tile)

        val ron = assertNotNull(module.declareRon(state, winner, tile("9p"), state.players[WEST].id, isRobbingKan = false))
        val tsumo = assertNotNull(module.declareTsumo(state, winner.copy(hand = winner.hand.copy(lastDrawn = tile("9p")))))

        assertEquals(WinValue.Points(ron.settlement.totalGained), rules.winValue(view, winner.hand, winning, isTsumo = false))
        assertEquals(WinValue.Points(tsumo.settlement.totalGained), rules.winValue(view, winner.hand, winning, isTsumo = true))
        assertEquals(WinValue.NotWinnable, rules.winValue(view, hand(WEAK_WAIT), TileValue(tile("6p").tile), isTsumo = false))
    }

    /** 牌牆摸完荒莊時不付款。還有牌時不會荒莊。 */
    @Test
    fun `an exhaustive draw moves no points`() {
        val state = table(wall = emptyList())
        val draw = assertNotNull(module.declareExhaustiveDraw(state))

        assertEquals(GuobiaoExhaustiveDrawReason.Normal, draw.reason)
        assertTrue(draw.scoreDeltas.values.all { it == 0 })
        assertNull(module.declareExhaustiveDraw(table()))
    }

    /** 開槓後從牌牆尾端補牌。沒有牌可以補時拒絕。 */
    @Test
    fun `a kong draws from the end of the wall`() {
        val wall = tiles("1234m")
        val state = table(player(Wind.SOUTH, hand("1p", melds = listOf("ankan 2222p"))), wall = wall)

        val drawn = assertIs<SupplementalDrawDecision.Completed>(supplementalDraw(state))
        assertEquals(listOf(wall[2]), drawn.drawnTiles)
        assertEquals(listOf(wall[0], wall[1], wall[3]), drawn.tileWall.getAllTiles())
        assertEquals(SupplementalDrawDecision.Rejected(SupplementalDrawReasonIds.WALL_EXHAUSTED), supplementalDraw(state.copy(tileWall = TileWall(emptyList()))))
    }

    /** 完成開槓後的補牌。 */
    private fun supplementalDraw(state: TableState): SupplementalDrawDecision = module.createSupplementalDrawPolicy().resolve(
        context = SupplementalDrawContext(
            tableStateBeforeAction = state,
            tableStateAfterAction = state,
            actorPlayerId = state.players[SOUTH].id,
            action = GameAction.Kan(GameAction.KanType.CLOSED_KAN, Uuid.random(), emptyList()),
        ),
    )

    /** 取得和西家打出的九筒成立的番種。 */
    private fun ronFans(state: TableState): List<GuobiaoFanType> = ronResult(state).fanTypes()

    /** 取得和西家打出的九筒的總番數。 */
    private fun ronFan(state: TableState): Int = ronResult(state).totalFan

    /** 和西家打出的九筒。 */
    private fun ronResult(state: TableState): GuobiaoHandValueResult = assertIs(
        value = assertNotNull(module.declareRon(state, state.players[SOUTH], tile("9p"), state.players[WEST].id, isRobbingKan = false)).handValueResult,
    )

    /** 取得做過指定動作後自摸成立的番種。 */
    private fun tsumoFans(hand: Hand, actions: List<GameAction>): List<GuobiaoFanType> {
        val state = table(player(Wind.SOUTH, hand, actions = actions), current = Wind.SOUTH)
        return assertIs<GuobiaoHandValueResult>(assertNotNull(module.declareTsumo(state, state.players[SOUTH])).handValueResult).fanTypes()
    }

    /** 建立南家看得到的局面。 */
    private fun view(state: TableState): PositionView = state.players[SOUTH].id.let { PositionView(state.toSnapshot(setOf(it)), it) }

    private companion object {
        /** 南家的座位索引。 */
        const val SOUTH = 1

        /** 西家的座位索引。 */
        const val WEST = 2

        /** 北家的座位索引。 */
        const val NORTH = 3

        /** 清龍聽六九筒，和九筒時超過起和番數。 */
        const val QUALIFYING_WAIT = "123456789m11p78p"

        /** 只有平和、門前清等小番，和九筒時達不到起和番數。 */
        const val WEAK_WAIT = "123m567p345s99m78p"
    }
}
