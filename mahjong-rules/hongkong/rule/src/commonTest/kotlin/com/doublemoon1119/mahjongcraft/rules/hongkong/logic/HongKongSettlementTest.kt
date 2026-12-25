package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.WinSettlementScores
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionContext
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentReadContext
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.player
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.table
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.with
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiability
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiabilityKind
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.registerHongKongComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.fanTypes
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 香港麻將的付分、包牌與流局。食糊者都坐南，上家是東家。 */
class HongKongSettlementTest {
    private val module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig(minimumWinConstraint = 1))

    /** 出銃由一人付全數，自摸三人各付一份。 */
    @Test
    fun `a discard is paid by one player and a self-draw by three`() {
        val state = table(player(Wind.SOUTH, hand(WAIT)))

        assertEquals(mapOf(state.players[WEST].id to 16), claim(state, from = WEST).settlement.paymentsByPlayerId)
        assertEquals(state.players.map { it.id }.minus(state.players[SOUTH].id).associateWith { 16 }, selfDraw(state).settlement.paymentsByPlayerId)
    }

    /** 搶槓由開槓者付三家自摸的分數。搶暗槓時從桌況判斷。 */
    @Test
    fun `a robbed kong is paid as three self-draws`() {
        val state = table(player(Wind.SOUTH, hand(WAIT)))
        val declarer = state.players[NORTH].id
        val winning = tile("9p")
        val pending = PendingRobbingReaction(
            declarerId = declarer,
            declaredAction = GameAction.Kan(GameAction.KanType.CLOSED_KAN, winning.id, emptyList()),
            robbedTile = winning,
            eligiblePlayerIds = setOf(state.players[SOUTH].id),
            id = Uuid.random(),
        )

        val added = assertNotNull(module.declareRon(state, state.players[SOUTH], winning, declarer, isRobbingKan = true))
        val concealed = assertNotNull(module.declareRon(state.copy(turnPhase = TurnPhase.AwaitingRobbingReaction(pending)), state.players[SOUTH], winning, declarer, isRobbingKan = false))

        assertEquals(mapOf(declarer to 48), added.settlement.paymentsByPlayerId)
        assertEquals(added, concealed)
        assertContains(assertIs<HongKongHandValueResult>(added.handValueResult).fanTypes(), HongKongFanType.RobbingKong)
    }

    /** 有人包牌時，自摸由包牌者付三家的分數。別人出銃時仍由出銃者付。 */
    @Test
    fun `a liable player pays for a self-draw but not for a discard`() {
        val state = table(player(Wind.SOUTH, hand(WAIT)).with(HongKongPlayerComponents.LIABILITY, LIABLE_PREVIOUS))
        val liable = state.players[EAST].id

        val selfDraw = selfDraw(state).settlement
        assertEquals(mapOf(liable to 48), selfDraw.paymentsByPlayerId)
        assertEquals(mapOf(liable to BuiltInPaymentReasonIds.PAO), selfDraw.paymentReasonIdsByPlayerId)
        assertEquals(mapOf(state.players[WEST].id to 16), claim(state, from = WEST).settlement.paymentsByPlayerId)
    }

    /** 開槓後直接補進的牌自摸時沒有人包牌。補過花之後恢復包牌。 */
    @Test
    fun `nobody is liable for a win right after a kong`() {
        val kong = GameAction.Kan(GameAction.KanType.CLOSED_KAN, Uuid.random(), emptyList())
        fun payers(vararg actions: GameAction): Int {
            val winner = player(Wind.SOUTH, hand("456789m11p78p", melds = listOf("ankan EEEE")), actions = actions.toList()).with(HongKongPlayerComponents.LIABILITY, LIABLE_PREVIOUS)
            return selfDraw(table(winner)).settlement.paymentsByPlayerId.size
        }

        assertEquals(3, payers(GameAction.Draw, kong, GameAction.Draw))
        assertEquals(1, payers(GameAction.Draw, kong, GameAction.Draw, HONG_KONG_REVEAL_FLOWER_ACTION, GameAction.Draw))
    }

    /** 第四副副露造成十二章包，第三副三元牌造成大三元包。暗槓也算一副。新的包牌取代舊的。 */
    @Test
    fun `the claim that completes the melds makes the discarder liable`() {
        val melds = listOf("chi 123m", "chi 456p", "ankan EEEE")

        assertEquals(HongKongLiabilityKind.TWELVE_TILES, liability("5m5m9s1p", melds, "5m", MeldType.Pon))
        assertEquals(HongKongLiabilityKind.TWELVE_TILES, liability("5m6m9s1p", melds, "4m", MeldType.Chi))
        assertNull(liability("5m5m9s1p123s", melds.take(2), "5m", MeldType.Pon))
        assertEquals(HongKongLiabilityKind.BIG_THREE_DRAGONS, liability("BB12345m", listOf("pon CCC", "ankan FFFF"), "B", MeldType.Pon))
        assertNull(liability("BB12345m", listOf("pon CCC", "chi 123s"), "B", MeldType.Pon))
        assertNull(liability("5m5m9s1p", melds, "5m", MeldType.Pon, HongKongRuleConfig(liability = false)))
    }

    /** 半銃時三家都付，合計與全銃相同。自摸、搶槓與包牌的付法不變。 */
    @Test
    fun `a shared discard is paid by everyone`() {
        val shared = moduleOf(HongKongScoreConfig(discardPayment = HongKongDiscardPayment.Shared))
        val state = table(player(Wind.SOUTH, hand(WAIT)))
        val liable = table(player(Wind.SOUTH, hand(WAIT)).with(HongKongPlayerComponents.LIABILITY, LIABLE_PREVIOUS))
        val winner = state.players[SOUTH]
        val declarer = state.players[NORTH].id
        val claimed = claim(state, from = WEST, rules = shared).settlement

        assertEquals(mapOf(state.players[EAST].id to 4, state.players[WEST].id to 8, declarer to 4), claimed.paymentsByPlayerId)
        assertEquals(claim(state, from = WEST).settlement.totalGained, claimed.totalGained)
        assertEquals(selfDraw(state), selfDraw(state, shared))
        assertEquals(selfDraw(liable), selfDraw(liable, shared))
        assertEquals(
            expected = module.declareRon(state, winner, tile("9p"), declarer, isRobbingKan = true),
            actual = shared.declareRon(state, winner, tile("9p"), declarer, isRobbingKan = true),
        )
    }

    /** 半銃遇到兩人食同一張牌時，每位食糊者各自向其他三家收分，彼此也要付。 */
    @Test
    fun `two winners of a shared discard also pay each other`() {
        val rules = moduleOf(HongKongScoreConfig(discardPayment = HongKongDiscardPayment.Shared))
        val state = table(player(Wind.SOUTH, hand(WAIT)), player(Wind.NORTH, hand(WAIT)))
        val settlements = listOf(SOUTH, NORTH).map { state.players[it] }.associate { winner ->
            winner.id to assertNotNull(rules.declareRon(state, winner, tile("9p"), state.players[WEST].id, isRobbingKan = false)).settlement
        }

        val scores = WinSettlementScores.resolve(rules.id, state.players, settlements)

        assertEquals(listOf(-8, 12, -16, 12), state.players.map { scores.getValue(it.id) - it.score })
    }

    /** 辣辣上套用到出銃。 */
    @Test
    fun `the full spicy scale applies to a win`() {
        val spicy = moduleOf(HongKongScoreConfig(pointScale = HongKongPointScale.FullSpicy))
        val state = table(player(Wind.SOUTH, hand(FIVE_FAN_WAIT)))

        assertEquals(96, claim(state, from = WEST).settlement.totalGained)
        assertEquals(128, claim(state, from = WEST, rules = spicy).settlement.totalGained)
    }

    /** 流局沒有人付分。牌牆還有牌時不流局。 */
    @Test
    fun `an exhausted wall settles without payments`() {
        val state = table(wall = emptyList())

        assertEquals(state.players.associate { it.id to 0 }, assertNotNull(module.declareExhaustiveDraw(state)).scoreDeltas)
        assertNull(module.declareExhaustiveDraw(table()))
    }

    /** 規則查詢回報的分數與正式結算相同，放過的牌不能食。 */
    @Test
    fun `position rules match the settlement`() {
        val state = table(player(Wind.SOUTH, hand(WAIT)).with(HongKongPlayerComponents.PASSED_WINS, HongKongPassedWins(setOf(tile("6p").tile))))
        val rules = module.createPositionRules()
        val view = view(state)
        fun value(face: String, isTsumo: Boolean) = rules.winValue(view, state.players[SOUTH].hand, tile(face).toValue(), isTsumo, emptySet())

        assertEquals(WinValue.Points(claim(state, WEST).settlement.totalGained), value("9p", isTsumo = false))
        assertEquals(WinValue.Points(selfDraw(state).settlement.totalGained), value("9p", isTsumo = true))
        assertEquals(WinValue.NotWinnable, value("6p", isTsumo = false))
        assertEquals(WinValue.NotWinnable, value("5p", isTsumo = true))
    }

    /** 食糊者的視角，玩家組件依正式公開範圍投影。 */
    private fun view(state: TableState): PositionView {
        val observerId = state.players[SOUTH].id
        val registry = ComponentRegistryImpl().apply {
            BuiltInComponentOwners.ALL.forEach(::registerOwner)
            registerHongKongComponents(this)
            freeze()
        }
        val snapshot = state.toSnapshot(setOf(observerId))
        val players = snapshot.players.map { player ->
            val owner = state.players.single { it.id == player.id }
            val context = ComponentProjectionContext(
                ruleModuleId = HongKongRuleModuleIds.HONG_KONG,
                tableState = state,
                ownerType = BuiltInComponentOwners.PLAYER,
                owner = owner,
                reader = ComponentReadContext.Player(observerId),
            )
            player.copy(componentViews = registry.project(context, owner.components))
        }
        return PositionView(snapshot.copy(players = players), observerId)
    }

    /** 使用 [scoreConfig] 的規則。 */
    private fun moduleOf(scoreConfig: HongKongScoreConfig) = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig(minimumWinConstraint = 1, scoreConfig = scoreConfig))

    /** 食別人打出的九筒。 */
    private fun claim(state: TableState, from: Int, rules: HongKongRuleModule = module): WinResolutionResult = assertNotNull(rules.declareRon(state, state.players[SOUTH], tile("9p"), state.players[from].id, isRobbingKan = false))

    /** 自摸九筒。 */
    private fun selfDraw(state: TableState, rules: HongKongRuleModule = module): WinResolutionResult {
        val winner = state.players[SOUTH]
        return assertNotNull(rules.declareTsumo(state, winner.copy(hand = winner.hand.copy(lastDrawn = tile("9p")))))
    }

    /** 取走上家的牌後成立的包牌原因，並確認包牌者的方位。 */
    private fun liability(
        standing: String,
        melds: List<String>,
        called: String,
        type: MeldType,
        config: HongKongRuleConfig = HongKongRuleConfig(),
    ): HongKongLiabilityKind? {
        val claimant = player(Wind.SOUTH, hand(standing, melds)).with(HongKongPlayerComponents.LIABILITY, HongKongLiability(HongKongLiabilityKind.TWELVE_TILES, RelativeDirection.Right))
        val patch = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, config).beforeDiscardClaimed(claimant, type, tile(called), RelativeDirection.Left)
        val liability = patch.applyTo(claimant.components, BuiltInComponentOwners.PLAYER)[HongKongPlayerComponents.LIABILITY]
        return liability?.takeIf { it.direction == RelativeDirection.Left }?.kind
    }

    private companion object {
        /** 平糊加無花，食九筒兩番，自摸三番。 */
        const val WAIT = "123456789m11p78p"

        /** 混一色、圈風與無花，食九筒五番。 */
        const val FIVE_FAN_WAIT = "1112345678pEEE"

        /** 由上家包牌。 */
        val LIABLE_PREVIOUS = HongKongLiability(HongKongLiabilityKind.TWELVE_TILES, RelativeDirection.Left)

        /** 各座位的索引。 */
        const val EAST = 0
        const val SOUTH = 1
        const val WEST = 2
        const val NORTH = 3
    }
}
