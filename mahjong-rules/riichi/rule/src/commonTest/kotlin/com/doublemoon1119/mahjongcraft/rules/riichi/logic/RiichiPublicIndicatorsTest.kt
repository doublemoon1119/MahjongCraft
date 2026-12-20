package com.doublemoon1119.mahjongcraft.rules.riichi.logic

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證日麻公開標記只標出桌上看得到的點棒：立直、莊家的本場數與延續供託。 */
class RiichiPublicIndicatorsTest {
    /** 莊家標出本場數與延續供託；這局立直的棒子不算延續供託，只標在立直的玩家身上。 */
    @Test
    fun `dealer shows honba and carried deposits while riichi sticks stay with their owner`() {
        val table = state(riichiSeatIndices = setOf(1), dealerSeatIndex = 0, comboCount = 2, stickPotCount = 3)
        val module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig())

        assertEquals(
            expected = listOf(
                PublicPlayerIndicator(RiichiPublicIndicatorIds.HONBA, PublicPlayerIndicatorValue.Count(2)),
                PublicPlayerIndicator(RiichiPublicIndicatorIds.CARRIED_DEPOSITS, PublicPlayerIndicatorValue.Count(2)),
            ),
            actual = module.getPublicPlayerIndicators(table, table.players[0]),
        )
        assertEquals(listOf(PublicPlayerIndicator(RiichiPublicIndicatorIds.RIICHI)), module.getPublicPlayerIndicators(table, table.players[1]))
        assertEquals(emptyList(), module.getPublicPlayerIndicators(table, table.players[2]))
    }

    /** 沒有本場也沒有延續供託時，莊家不顯示數量為零的標記。 */
    @Test
    fun `dealer shows no zero counts`() {
        val table = state(riichiSeatIndices = setOf(0), dealerSeatIndex = 0, stickPotCount = 1)

        assertEquals(
            expected = listOf(PublicPlayerIndicator(RiichiPublicIndicatorIds.RIICHI)),
            actual = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()).getPublicPlayerIndicators(table, table.players[0]),
        )
    }

    /**
     * 建立可指定立直、莊家、本場與供託數的四人日麻桌況。
     *
     * @param riichiSeatIndices 已立直玩家的座位索引。
     * @param dealerSeatIndex 莊家座位索引。
     * @param comboCount 本場數。
     * @param stickPotCount 場上供託的支數，包含這局宣告的立直棒。
     * @return 依指定玩家狀態建立的桌況。
     */
    private fun state(riichiSeatIndices: Set<Int>, dealerSeatIndex: Int, comboCount: Int = 0, stickPotCount: Int = 0): TableState {
        val players = Wind.entries.mapIndexed { seatIndex, wind ->
            FakeMahjongPlayerFactory.create(
                seatWind = wind,
                components = riichiDeclarationComponents(
                    declarationTile = FakeIdentifiedTileFactory.create(Tile.Honor.East).takeIf { seatIndex in riichiSeatIndices },
                ),
            )
        }
        return FakeRiichiTableStateFactory.create(
            players = players,
            dealerPlayerId = players[dealerSeatIndex].id,
            comboCount = comboCount,
            components = riichiTableComponents(potPoints = stickPotCount * RIICHI_STICK_POINTS),
        )
    }
}
