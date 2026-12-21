package com.doublemoon1119.mahjongcraft.rules.sichuan

import com.doublemoon1119.mahjongcraft.format.testing.NetworkFormatRoundTrip
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.extension.SichuanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import kotlin.test.Test

/** 四川麻將登記的每種網路資料，傳送後內容不變。 */
class NetworkFormatTest {
    /** 規則設定的各欄位另由 `SichuanConfigFormatTest` 逐一檢查。 */
    @Test
    fun `everything Sichuan mahjong registers survives the network format`() {
        with(NetworkFormatRoundTrip(SichuanMahjongExtension::registerNetworkDtos)) {
            assertRuleConfigs(SichuanRuleConfig())
            assertScoreConfigs(SichuanScoreConfig(baseScore = 5, fanCap = 4, selfDrawBonus = SichuanSelfDrawBonus.ADD_FAN, initialScore = 100))
            assertGameLengths(SichuanGameLength(totalRounds = 8))
            assertExhaustiveDrawReasons(SichuanExhaustiveDrawReason.Normal)
            assertComponentViews(SichuanPlayerComponentViews.VOID_SUIT, *Tile.Suit.entries.toTypedArray())
            assertComponentViews(SichuanPlayerComponentViews.PASSED_WIN_FAN, 0, 3)
            assertEveryRegistrationUsed()
        }
    }
}
