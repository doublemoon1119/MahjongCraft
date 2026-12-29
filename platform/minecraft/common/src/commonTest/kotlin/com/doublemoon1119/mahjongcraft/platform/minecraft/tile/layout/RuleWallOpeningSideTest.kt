package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證骰子決定的開門牌牆，在桌上位於從莊家逆時針數到的玩家面前。 */
class RuleWallOpeningSideTest {
    /** 只擲一次骰子的規則，每一種總點數、每一位莊家都開對牌牆。牌牆比總點數短的情況會接著數下一面，不在這裡檢查。 */
    @Test
    fun `the counted player has the opened wall in front of them`() {
        val rules = mapOf(
            4 to listOf(
                RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()),
                TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig()),
                SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig()),
                HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig()),
            ),
            3 to listOf(ThreePlayerRiichiRuleModule(RiichiRuleModuleIds.THREE_PLAYER, ThreePlayerRiichiRuleConfig())),
        )

        rules.forEach { (playerCount, modules) -> modules.forEach { checkOpenings(it, playerCount) } }
    }

    /**
     * 檢查一種規則的所有總點數與莊家座位。
     *
     * @param module 規則模組。
     * @param playerCount 玩家人數。
     */
    private fun checkOpenings(module: MahjongRuleModule<*>, playerCount: Int) {
        val policy = assertNotNull(module.createWallOpeningPolicy())
        val seats = MahjongTableSeatLayout.forPlayerCount(playerCount)
        (policy.diceCount..policy.diceCount * DIE_FACES).forEach { total ->
            val side = policy.resolve(diceWithTotal(policy.diceCount, total)).wallSideOffsetFromDealer
            repeat(playerCount) { dealer ->
                val walls = assertNotNull(MahjongTileWallSideLayout.forRule(module, playerCount, dealer))
                val countedSeat = (dealer + total - 1) % playerCount
                assertEquals(seats.sideOf(countedSeat), walls.sideOf(side), "${module.id}: total $total, dealer seat $dealer")
            }
        }
    }

    /**
     * 建立指定總點數的骰子結果。
     *
     * @param count 骰子數量。
     * @param total 總點數。
     * @return 每顆都在一到六點的結果。
     */
    private fun diceWithTotal(count: Int, total: Int): DiceRollResult {
        var extra = total - count
        return DiceRollResult.of(
            values = List(count) {
                val added = minOf(extra, DIE_FACES - 1)
                extra -= added
                1 + added
            },
        )
    }

    private companion object {
        /** 一顆骰子的最大點數。 */
        const val DIE_FACES = 6
    }
}
