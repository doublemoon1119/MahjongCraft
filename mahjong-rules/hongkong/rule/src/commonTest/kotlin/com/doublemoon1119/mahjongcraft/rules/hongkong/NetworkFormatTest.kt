package com.doublemoon1119.mahjongcraft.rules.hongkong

import com.doublemoon1119.mahjongcraft.format.testing.NetworkFormatRoundTrip
import com.doublemoon1119.mahjongcraft.rules.hongkong.extension.HongKongMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HongKongGameAction
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.tilesOf
import kotlin.test.Test

/** 香港麻將登記的每種網路資料，傳送後內容不變。 */
class NetworkFormatTest {
    /** 規則設定的每個欄位都改成非預設值。 */
    @Test
    fun `everything Hong Kong mahjong registers survives the network format`() {
        val scoreConfig = HongKongScoreConfig(HongKongDiscardPayment.Shared, HongKongPointScale.FullSpicy)
        with(NetworkFormatRoundTrip(HongKongMahjongExtension::registerNetworkDtos)) {
            assertRuleConfigs(
                HongKongRuleConfig(
                    useFlowerTiles = false,
                    multipleWinners = true,
                    liability = false,
                    dealerRepeats = true,
                    minimumWinConstraint = 1,
                    gameLength = HongKongGameLength.TwoWinds,
                    scoreConfig = scoreConfig,
                ),
            )
            assertScoreConfigs(HongKongScoreConfig(), scoreConfig)
            assertGameLengths(*HongKongGameLength.entries.toTypedArray())
            assertExhaustiveDrawReasons(HongKongExhaustiveDrawReason.Normal, HongKongExhaustiveDrawReason.NoReplacementTile)
            assertGameActions(HongKongGameAction.RevealFlower)
            assertComponentViews(HongKongPlayerComponentViews.PASSED_WINS, HongKongPassedWins(tilesOf("9p1mB").toSet()))
            assertEveryRegistrationUsed()
        }
    }
}
