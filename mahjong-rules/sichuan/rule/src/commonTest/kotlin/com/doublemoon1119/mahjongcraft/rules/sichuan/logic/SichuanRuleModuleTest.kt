package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoringContext
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedWinContext
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawContext
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawDecision
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileAreaEntry
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileFaceAccess
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.characters
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.player
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.table
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayment
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayments
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 四川麻將規則模組的放過和牌、槓錢、補牌與公開狀態。 */
class SichuanRuleModuleTest {
    private val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig())

    /** 放過 2 番的點炮後記下 2 番，摸牌後解除。 */
    @Test
    fun `declining a win records its fan until the next draw`() {
        val waiter = player(Wind.SOUTH, Hand(tiles = characters(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 9)))
        val state = table(waiter)

        val declined = module.onPlayerDeclinedWin(
            context = DeclinedWinContext(
                tableState = state,
                player = waiter,
                winningTile = tile(Tile.Suit.Character, 9),
                discarderId = state.players[0].id,
                isRobbingKan = false,
            ),
        ).applyTo(waiter.components, BuiltInComponentOwners.PLAYER)

        assertEquals(2, declined[SichuanPlayerComponents.PASSED_WIN_FAN])
        val drew = module.onPlayerDrew(waiter.copy(components = declined)).applyTo(declined, BuiltInComponentOwners.PLAYER)
        assertNull(drew[SichuanPlayerComponents.PASSED_WIN_FAN])
    }

    /** 關閉放過和牌限制時不記錄。 */
    @Test
    fun `declining a win records nothing when the restriction is off`() {
        val off = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig(passedWinRestriction = false))
        val waiter = player(Wind.SOUTH, Hand(tiles = characters(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 9)))
        val state = table(waiter, config = off.config)

        val patch = off.onPlayerDeclinedWin(
            context = DeclinedWinContext(state, waiter, tile(Tile.Suit.Character, 9), discarderId = state.players[0].id, isRobbingKan = false),
        )

        assertNull(patch.applyTo(waiter.components, BuiltInComponentOwners.PLAYER)[SichuanPlayerComponents.PASSED_WIN_FAN])
    }

    /** 暗槓由其他三家各付 2 份底分，以下雨為收付原因，並記進槓錢紀錄。 */
    @Test
    fun `closed kan collects two from every other player`() {
        val state = table(player(Wind.SOUTH))
        val actor = state.players[1].id

        val kanTile = tile(Tile.Suit.Dot, 1)
        val scoring = module.createActionScoringPolicy().resolve(scoringContext(state, GameAction.Kan(GameAction.KanType.CLOSED_KAN, kanTile.id, emptyList()), sourcePlayerId = null))!!

        assertEquals(state.players.associate { it.id to if (it.id == actor) 6 else -2 }, scoring.scoreDeltas)
        assertEquals(SichuanSettlementIds.KAN_RAIN, scoring.reasonId)
        val recorded = scoring.tableComponents.applyTo(state.components, BuiltInComponentOwners.TABLE)[SichuanTableComponents.KAN_PAYMENTS]
        assertEquals(SichuanKanPayments(listOf(SichuanKanPayment(actor, kanTile.id, state.players.filter { it.id != actor }.associate { it.id to 2 }))), recorded)
    }

    /** 明槓由打出那張牌的玩家付 2 份底分，以刮風為收付原因。 */
    @Test
    fun `open kan collects two from the discarder`() {
        val state = table(player(Wind.SOUTH))
        val discarder = state.players[0].id

        val scoring = module.createActionScoringPolicy().resolve(scoringContext(state, GameAction.Kan(GameAction.KanType.OPEN_KAN, tile(Tile.Suit.Dot, 1).id, emptyList()), discarder))!!

        assertEquals(mapOf(discarder to -2, state.players[1].id to 2), scoring.scoreDeltas)
        assertEquals(SichuanSettlementIds.KAN_WIND, scoring.reasonId)
    }

    /** 用剛摸到的牌加槓時其他三家各付 1 份底分；用早就在手上的牌加槓不收。 */
    @Test
    fun `added kan pays only with the drawn tile`() {
        val held = tile(Tile.Suit.Dot, 1)
        val drawn = tile(Tile.Suit.Dot, 2)
        val state = table(player(Wind.SOUTH, Hand(tiles = listOf(held), lastDrawn = drawn)))
        val policy = module.createActionScoringPolicy()

        val withDrawn = policy.resolve(scoringContext(state, GameAction.Kan(GameAction.KanType.ADDED_KAN, drawn.id, emptyList()), sourcePlayerId = null))!!
        assertEquals(3, withDrawn.scoreDeltas[state.players[1].id])
        assertNull(policy.resolve(scoringContext(state, GameAction.Kan(GameAction.KanType.ADDED_KAN, held.id, emptyList()), sourcePlayerId = null)))
    }

    /** 已經和牌離開牌局的玩家不付槓錢。 */
    @Test
    fun `finished players do not pay kan payments`() {
        val base = table(player(Wind.SOUTH))
        val state = base.copy(finishedPlayerIds = setOf(base.players[3].id))

        val scoring = module.createActionScoringPolicy().resolve(scoringContext(state, GameAction.Kan(GameAction.KanType.CLOSED_KAN, tile(Tile.Suit.Dot, 1).id, emptyList()), sourcePlayerId = null))!!

        assertEquals(4, scoring.scoreDeltas[state.players[1].id])
        assertNull(scoring.scoreDeltas[state.players[3].id])
    }

    /** 槓後從牌牆尾端補牌。 */
    @Test
    fun `kan replacement comes from the end of the wall`() {
        val state = table(player(Wind.SOUTH))
        val last = state.tileWall.getAllTiles().last()

        val decision = module.createSupplementalDrawPolicy().resolve(
            context = SupplementalDrawContext(
                tableStateBeforeAction = state,
                tableStateAfterAction = state,
                actorPlayerId = state.players[1].id,
                action = GameAction.Kan(GameAction.KanType.CLOSED_KAN, tile(Tile.Suit.Dot, 1).id, emptyList()),
            ),
        )

        val completed = assertIs<SupplementalDrawDecision.Completed>(decision)
        assertEquals(listOf(last), completed.drawnTiles)
        assertEquals(state.tileWall.getAllTiles().dropLast(1), completed.tileWall.getAllTiles())
    }

    /** 定缺的花色公開在玩家資訊。 */
    @Test
    fun `void suit is a public indicator`() {
        val subject = player(Wind.SOUTH, components = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Dot))

        assertEquals(
            expected = listOf(PublicPlayerIndicator(SichuanPublicIndicatorIds.VOID_SUIT, PublicPlayerIndicatorValue.Option(SichuanPublicIndicatorIds.voidSuitOption(Tile.Suit.Dot)))),
            actual = module.getPublicPlayerIndicators(table(subject), subject),
        )
        assertEquals(Tile.Suit.Dot, SichuanPublicIndicatorIds.suitOf(SichuanPublicIndicatorIds.voidSuitOption(Tile.Suit.Dot)))
    }

    /** 換三張途中的牌背面朝上、誰都讀不到牌面；已和的牌仍正面朝上公開。 */
    @Test
    fun `exchanged tiles stay face down and private`() {
        val subject = player(Wind.SOUTH)
        val state = table(subject)
        val exchanging = module.tileRegionComponents(
            tableState = state,
            area = TileAreaEntry(tile(Tile.Suit.Dot, 1), TileRegion.SET_ASIDE, subject.id, SichuanPlayerTileAreaIds.EXCHANGE),
        )
        val won = module.tileRegionComponents(state, TileAreaEntry(tile(Tile.Suit.Dot, 2), TileRegion.SET_ASIDE, subject.id, SichuanPlayerTileAreaIds.WON_TILES))

        assertEquals(TilePose.FACE_DOWN, exchanging[BuiltInTileComponents.POSE])
        assertEquals(TileFaceAccess.None, exchanging[BuiltInTileComponents.FACE_ACCESS])
        assertEquals(TilePose.FACE_UP, won[BuiltInTileComponents.POSE])
        assertEquals(TileFaceAccess.Public, won[BuiltInTileComponents.FACE_ACCESS])
    }

    /** 自摸由其他仍在牌局中的玩家各付底分乘 2 的番數次方，再加 1 份底分。 */
    @Test
    fun `self draw is paid by every active opponent`() {
        val winning = tile(Tile.Suit.Character, 9)
        val base = table(player(Wind.SOUTH, Hand(tiles = characters(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 9), lastDrawn = winning)))
        val state = base.copy(finishedPlayerIds = setOf(base.players[3].id))

        val result = module.declareTsumo(state, state.players[1])!!

        assertEquals(mapOf(state.players[0].id to 5, state.players[2].id to 5), result.paymentsByPlayerId)
    }

    /**
     * 建立受測玩家槓牌的計分情境。
     *
     * @param state 槓牌前的桌況。
     * @param action 槓。
     * @param sourcePlayerId 明槓時打出那張牌的玩家。
     * @return 計分情境。
     */
    private fun scoringContext(state: TableState, action: GameAction, sourcePlayerId: Uuid?): ActionScoringContext = ActionScoringContext(
        tableStateBeforeAction = state,
        tableStateAfterAction = state,
        actorPlayerId = state.players[1].id,
        action = action,
        sourcePlayerId = sourcePlayerId,
    )
}
