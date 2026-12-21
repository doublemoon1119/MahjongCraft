package com.doublemoon1119.mahjongcraft.rules.taiwan

import com.doublemoon1119.mahjongcraft.format.testing.NetworkFormatRoundTrip
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.rules.taiwan.extension.TaiwanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanDeclareReadyCommand
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TaiwanGameAction
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanReadyKind
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanScoreConfig
import kotlin.test.Test
import kotlin.uuid.Uuid

/** 台灣麻將登記的每種網路資料，傳送後內容不變。 */
class NetworkFormatTest {
    /** 設定的每個欄位都使用非預設值，避免漏傳的欄位剛好等於預設值。 */
    @Test
    fun `everything Taiwan mahjong registers survives the network format`() {
        val scoreConfig = TaiwanScoreConfig(baseScore = 50, pointPerTai = 20, initialScore = 1000, bustThreshold = -500)

        with(NetworkFormatRoundTrip(TaiwanMahjongExtension::registerNetworkDtos)) {
            assertRuleConfigs(
                TaiwanRuleConfig(),
                TaiwanRuleConfig(
                    useFlowerTiles = false,
                    fourWindsAbortiveDraw = true,
                    kanClearsPassedWin = true,
                    generalReadyDeclaration = true,
                    paoLiability = true,
                    minimumWinConstraint = 3,
                    scoreConfig = scoreConfig,
                    gameLength = TaiwanGameLength.FourWinds,
                    multiRonPolicy = MultiRonPolicy(doubleRonResolution = RonResolution.ALL_WINNERS, tripleRonResolution = RonResolution.ALL_WINNERS),
                ),
            )
            assertScoreConfigs(TaiwanScoreConfig(), scoreConfig)
            assertGameLengths(TaiwanGameLength.OneGame, TaiwanGameLength.East, TaiwanGameLength.TwoWinds, TaiwanGameLength.FourWinds)
            assertExhaustiveDrawReasons(
                TaiwanExhaustiveDrawReason.Normal,
                TaiwanExhaustiveDrawReason.NoSupplementalTile,
                TaiwanExhaustiveDrawReason.FourKans,
                TaiwanExhaustiveDrawReason.FourWinds,
            )
            assertGameActions(TaiwanGameAction.RevealFlower, TaiwanGameAction.DeclareReady)
            assertGameCommands(TaiwanDeclareReadyCommand(Uuid.random()))
            assertComponentViews(TaiwanPlayerComponentViews.READY_DECLARATION, *TaiwanReadyKind.entries.toTypedArray())
            assertComponentViews(TaiwanPlayerComponentViews.PASSED_WIN, Unit)
            assertEveryRegistrationUsed()
        }
    }
}
