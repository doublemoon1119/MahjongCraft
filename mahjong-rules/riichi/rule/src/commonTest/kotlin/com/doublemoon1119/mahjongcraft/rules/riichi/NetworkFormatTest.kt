package com.doublemoon1119.mahjongcraft.rules.riichi

import com.doublemoon1119.mahjongcraft.format.testing.NetworkFormatRoundTrip
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiGameCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiPullNorthCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclarationKind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoLiability
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoYaku
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiScoreConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponentViews
import kotlin.test.Test
import kotlin.uuid.Uuid

/** 日麻登記的每種網路資料，傳送後內容不變。 */
class NetworkFormatTest {
    /** 設定的每個欄位都使用非預設值，避免漏傳的欄位剛好等於預設值。 */
    @Test
    fun `everything riichi mahjong registers survives the network format`() {
        val scoreConfig = RiichiScoreConfig(initialScore = 30000, bustThreshold = null, minPointsToWin = 35000, notenPenaltyUnit = 1500)
        val multiRonPolicy = MultiRonPolicy(doubleRonResolution = RonResolution.NEAREST_WINNER, tripleRonResolution = RonResolution.ABORTIVE_DRAW)

        with(NetworkFormatRoundTrip(RiichiMahjongExtension::registerNetworkDtos)) {
            assertRuleConfigs(
                RiichiRuleConfig(),
                RiichiRuleConfig(
                    redDoraCount = 0,
                    allowOpenTanyao = false,
                    useLocalYaku = true,
                    minimumWinConstraint = 2,
                    scoreConfig = scoreConfig,
                    gameLength = RiichiGameLength.TwoWinds,
                    multiRonPolicy = multiRonPolicy,
                    transparentTiles = true,
                    buildsWall = false,
                    paoLiability = false,
                ),
                ThreePlayerRiichiRuleConfig(),
                ThreePlayerRiichiRuleConfig(
                    redDoraCount = 0,
                    allowOpenTanyao = false,
                    useLocalYaku = true,
                    minimumWinConstraint = 2,
                    scoreConfig = scoreConfig,
                    gameLength = RiichiGameLength.East,
                    multiRonPolicy = multiRonPolicy,
                    transparentTiles = true,
                    buildsWall = false,
                    paoLiability = false,
                ),
            )
            assertScoreConfigs(RiichiScoreConfig(), scoreConfig)
            assertGameLengths(RiichiGameLength.OneGame, RiichiGameLength.East, RiichiGameLength.TwoWinds)
            assertExhaustiveDrawReasons(
                RiichiExhaustiveDrawReason.Normal,
                RiichiExhaustiveDrawReason.KyuushuKyuuhai,
                RiichiExhaustiveDrawReason.SuufonRenda,
                RiichiExhaustiveDrawReason.SuukanNagare,
                RiichiExhaustiveDrawReason.SuuchaRiichi,
                RiichiExhaustiveDrawReason.SanchaHou,
                RiichiExhaustiveDrawReason.DoubleRonAbort,
            )
            assertGameActions(RiichiGameAction.Riichi, RiichiGameAction.PullNorth)
            assertGameCommands(RiichiGameCommand(Uuid.random()), RiichiPullNorthCommand)
            assertComponentViews(RiichiTileComponentViews.DORA_INDICATOR, Unit)
            assertComponentViews(RiichiTileComponentViews.RED_DORA, Unit)
            assertComponentViews(RiichiTableComponentViews.POT_POINTS, 0, 3000)
            RiichiDeclarationKind.entries.forEach { kind ->
                assertComponentViews(RiichiPlayerComponentViews.DECLARATION, RiichiDeclaration(kind = kind, discardTileId = Uuid.random(), isIppatsu = true))
            }
            assertComponentViews(RiichiPlayerComponentViews.PERMANENT_FURITEN, Unit)
            RiichiPaoYaku.entries.forEach { yaku ->
                assertComponentViews(RiichiPlayerComponentViews.PAO_LIABILITY, RiichiPaoLiability(yaku, RelativeDirection.Across))
            }
            assertEveryRegistrationUsed()
        }
    }
}
