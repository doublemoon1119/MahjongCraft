package com.doublemoon1119.mahjongcraft.rules.guobiao

import com.doublemoon1119.mahjongcraft.format.testing.NetworkFormatRoundTrip
import com.doublemoon1119.mahjongcraft.rules.guobiao.extension.GuobiaoMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoRevealFlowerCommand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoScoreConfig
import kotlin.test.Test

/** 國標麻將登記的每種網路資料，傳送後內容不變。 */
class NetworkFormatTest {
    /** 規則設定的每個欄位都改成非預設值。 */
    @Test
    fun `everything Guobiao mahjong registers survives the network format`() {
        with(NetworkFormatRoundTrip(GuobiaoMahjongExtension::registerNetworkDtos)) {
            assertRuleConfigs(GuobiaoRuleConfig(useFlowerTiles = false, optionalFlowerReplacement = true, minimumWinConstraint = 3, gameLength = GuobiaoGameLength.TwoWinds))
            assertScoreConfigs(GuobiaoScoreConfig)
            assertGameLengths(*GuobiaoGameLength.entries.toTypedArray())
            assertExhaustiveDrawReasons(GuobiaoExhaustiveDrawReason.Normal, GuobiaoExhaustiveDrawReason.NoReplacementTile)
            assertGameActions(GuobiaoGameAction.RevealFlower)
            assertGameCommands(GuobiaoRevealFlowerCommand)
            assertEveryRegistrationUsed()
        }
    }
}
