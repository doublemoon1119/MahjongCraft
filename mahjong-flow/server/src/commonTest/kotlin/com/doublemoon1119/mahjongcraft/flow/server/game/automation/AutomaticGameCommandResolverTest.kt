package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [AutomaticGameCommandResolver] 的安全代操作測試。 */
class AutomaticGameCommandResolverTest {
    /** 驗證規則允許的立牌不是摸入牌時，解析器只會打出允許的牌。 */
    @Test
    fun `discard restriction selects an allowed standing tile`() {
        val required = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val other = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val playerId = Uuid.random()
        val state = ownTurnState(
            player = FakeMahjongPlayerFactory.create(
                id = playerId,
                hand = Hand(tiles = listOf(required, other)),
            ).recordAction(GameAction.Pon(Uuid.random(), listOf(Uuid.random(), Uuid.random()))),
        )

        assertEquals(
            expected = GameCommand.Discard(required.id),
            actual = resolver(setOf(required.id)).resolve(state, playerId),
        )
    }

    /** 驗證規則允許的牌都不在手牌時，解析器不會改打其他牌。 */
    @Test
    fun `missing allowed discard returns no command`() {
        val playerId = Uuid.random()
        val state = ownTurnState(
            player = FakeMahjongPlayerFactory.create(
                id = playerId,
                hand = Hand(tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.Red))),
            ).recordAction(GameAction.Pon(Uuid.random(), listOf(Uuid.random(), Uuid.random()))),
        )

        assertNull(resolver(setOf(Uuid.random())).resolve(state, playerId))
    }

    /** 驗證不在反應視窗資格內的玩家不會被代送 Pass。 */
    @Test
    fun `ineligible player does not receive pass`() {
        val eligible = Uuid.random()
        val bystander = Uuid.random()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val state = FakeRiichiTableStateFactory.create(
            config = RiichiRuleConfig(),
            players = listOf(
                discarder,
                FakeMahjongPlayerFactory.create(id = eligible),
                FakeMahjongPlayerFactory.create(id = bystander),
            ),
            pendingReaction = PendingReaction(
                discarderId = discarder.id,
                tileId = discardedTile.id,
                eligiblePlayerIds = setOf(eligible),
                ronPlayerIds = setOf(eligible),
                id = Uuid.random(),
            ),
        )

        assertNull(resolver(null).resolve(state, bystander))
    }

    /** 驗證玩家雖在反應資格內，但規則不允許 Pass 時不會產生代操作命令。 */
    @Test
    fun `eligible player does not receive pass when validator rejects pass`() {
        val eligible = Uuid.random()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val state = FakeRiichiTableStateFactory.create(
            config = RiichiRuleConfig(),
            players = listOf(discarder, FakeMahjongPlayerFactory.create(id = eligible)),
            pendingReaction = PendingReaction(
                discarderId = discarder.id,
                tileId = discardedTile.id,
                eligiblePlayerIds = setOf(eligible),
                ronPlayerIds = setOf(eligible),
                id = Uuid.random(),
            ),
        )

        assertNull(resolver(discardableTileIds = null, rejectPass = true).resolve(state, eligible))
    }

    /** 建立剛鳴牌後、需要直接捨牌的測試桌況。 */
    private fun ownTurnState(player: MahjongPlayer): TableState = FakeRiichiTableStateFactory.create(
        config = RiichiRuleConfig(),
        players = listOf(player, FakeMahjongPlayerFactory.create()),
        currentPlayerIndex = 0,
        turnPhase = if (player.hand.lastDrawn != null) TurnPhase.AwaitingAction else TurnPhase.AwaitingDiscard,
    )

    /** 建立可覆寫捨牌限制與反應跳過資格的測試解析器。 */
    private fun resolver(
        discardableTileIds: Set<Uuid>?,
        rejectPass: Boolean = false,
    ): AutomaticGameCommandResolver {
        val registry = MahjongModuleRegistryImpl().apply {
            register(
                definition = MahjongModuleDefinition(RiichiRuleConfig::class, "test:discard_restriction") { config, id ->
                    DiscardRestrictionRuleModule(RiichiRuleModule(id, config), discardableTileIds, rejectPass)
                },
            )
        }
        return AutomaticGameCommandResolver(registry)
    }

    /**
     * 只替測試覆寫捨牌限制與 Pass 合法性的日麻規則包裝器。
     *
     * @property delegate 正式日麻規則模組，提供其餘規則行為。
     * @property discardableTileIds 測試要求規則允許打出的牌。null 表示不限制。
     * @property rejectPass 是否讓測試 validator 移除 Pass 動作。
     */
    private class DiscardRestrictionRuleModule(
        private val delegate: RiichiRuleModule,
        private val discardableTileIds: Set<Uuid>?,
        private val rejectPass: Boolean,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        /** 回傳測試指定的捨牌限制。 */
        override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid>? = discardableTileIds

        /** 保留原判定，並依測試情境移除跳過選項。 */
        override fun createLegalActionValidator(): LegalActionValidator {
            val validator = delegate.createLegalActionValidator()
            return object : LegalActionValidator by validator {
                /** 產生當下合法動作，再套用本測試的跳過限制。 */
                override fun getLegalActions(context: LegalActionContext): List<GameAction> = validator.getLegalActions(context).filterNot { rejectPass && it == GameAction.Pass }
            }
        }
    }
}
