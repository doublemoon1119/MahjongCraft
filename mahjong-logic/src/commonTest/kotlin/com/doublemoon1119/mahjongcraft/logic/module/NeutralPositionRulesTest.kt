package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.module.internal.NeutralPositionRules
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiPositionRules
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanPositionRules
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
/** 驗證沒有規則知識的規則查詢不回報任何規則事實，以及規則模組如何提供規則查詢。 */
class NeutralPositionRulesTest {
    private val self = FakeMahjongPlayerFactory.create(Wind.SOUTH)
    private val opponent = FakeMahjongPlayerFactory.create(
        initialSeat = Wind.EAST,
        discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.Red)),
    )
    private val view = PositionView(
        snapshot = FakeRiichiTableStateFactory.create(players = listOf(opponent, self)).toSnapshot(visibleHandPlayerIds = setOf(self.id)),
        evaluatorId = self.id,
    )

    /** 和牌價值無法判斷。 */
    @Test
    fun `win values are unknown`() {
        assertEquals(WinValue.Unknown, NeutralPositionRules.winValue(view, Hand(), TileValue(Tile.Honor.Red), isTsumo = true))
    }

    /** 宣告沒有任何效果，聽牌後也沒有可以宣告的動作。 */
    @Test
    fun `declarations have no effect`() {
        assertEquals(DeclarationEffect.NONE, NeutralPositionRules.declarationEffect(view, GameAction.Extension(OtherAction)))
        assertEquals(emptySet(), NeutralPositionRules.prospectiveDeclarations(view, Hand()))
    }

    /** 不知道規則時，即使是對手自己打過的牌也不能確定他不能榮和，沒有依牌張加計的打點，也沒有宣告聽牌時打出的牌。 */
    @Test
    fun `no tile is excluded bonus or declared`() {
        assertEquals(RonExclusions.NONE, NeutralPositionRules.ronExclusions(view, opponent.id))
        assertEquals(0, NeutralPositionRules.bonusTileCount(view, TileValue(Tile.Honor.Red)))
        assertNull(NeutralPositionRules.declarationTile(view, opponent.id))
    }

    /** 內建規則都提供自己的規則查詢。 */
    @Test
    fun `built-in rule modules provide their own position rules`() {
        assertIs<TaiwanPositionRules>(TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig()).createPositionRules())
        assertIs<RiichiPositionRules>(RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()).createPositionRules())
    }

    /** 測試用的擴充動作。 */
    private object OtherAction : ExtensionGameAction {
        override val id: String = "example:other"
    }
}
