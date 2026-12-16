package com.doublemoon1119.mahjongcraft.flow.server.game.history.generation

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig

/** 測試用的對局生成情境，以內建規則建立。 */
internal object TestHeadlessHistoryScenarios {
    val RIICHI_EAST = HeadlessHistoryScenario("test:riichi_east", RiichiRuleConfig(gameLength = RiichiGameLength.East))
    val RIICHI_HANCHAN = HeadlessHistoryScenario("test:riichi_hanchan", RiichiRuleConfig(gameLength = RiichiGameLength.TwoWinds))
    val THREE_PLAYER_RIICHI_EAST = HeadlessHistoryScenario("test:three_player_riichi_east", ThreePlayerRiichiRuleConfig(gameLength = RiichiGameLength.East))
    val THREE_PLAYER_RIICHI_HANCHAN = HeadlessHistoryScenario(
        identifier = "test:three_player_riichi_hanchan",
        ruleConfig = ThreePlayerRiichiRuleConfig(gameLength = RiichiGameLength.TwoWinds),
    )
    val TAIWAN_EAST = HeadlessHistoryScenario("test:taiwan_east", TaiwanRuleConfig(gameLength = TaiwanGameLength.East))
    val TAIWAN_FOUR_WINDS = HeadlessHistoryScenario("test:taiwan_four_winds", TaiwanRuleConfig(gameLength = TaiwanGameLength.FourWinds))
}
