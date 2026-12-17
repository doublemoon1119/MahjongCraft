package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.scenario

import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryScenario
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig

/**
 * 除錯指令可用的對局生成情境：內建規則與場長，其餘設定為該規則的預設值。
 *
 * 牌譜生成與壓力測試指令的補完、控制器的查找與內建測試牌譜都使用這份清單。
 */
object HeadlessHistoryScenarios {
    /** 四人東風戰。 */
    val RIICHI_EAST = HeadlessHistoryScenario("mahjongcraft:riichi/history_scenario/east", RiichiRuleConfig(gameLength = RiichiGameLength.East))

    /** 四人半莊戰。 */
    val RIICHI_HANCHAN = HeadlessHistoryScenario("mahjongcraft:riichi/history_scenario/hanchan", RiichiRuleConfig(gameLength = RiichiGameLength.TwoWinds))

    /** 三人東風戰。 */
    val THREE_PLAYER_RIICHI_EAST = HeadlessHistoryScenario(
        identifier = "mahjongcraft:riichi_three_player/history_scenario/east",
        ruleConfig = ThreePlayerRiichiRuleConfig(gameLength = RiichiGameLength.East),
    )

    /** 三人半莊戰。 */
    val THREE_PLAYER_RIICHI_HANCHAN = HeadlessHistoryScenario(
        identifier = "mahjongcraft:riichi_three_player/history_scenario/hanchan",
        ruleConfig = ThreePlayerRiichiRuleConfig(gameLength = RiichiGameLength.TwoWinds),
    )

    /** 台灣麻將東風圈。 */
    val TAIWAN_EAST = HeadlessHistoryScenario("mahjongcraft:taiwan/history_scenario/east", TaiwanRuleConfig(gameLength = TaiwanGameLength.East))

    /** 台灣麻將一將（東南西北圈）。 */
    val TAIWAN_FOUR_WINDS = HeadlessHistoryScenario("mahjongcraft:taiwan/history_scenario/four_winds", TaiwanRuleConfig(gameLength = TaiwanGameLength.FourWinds))

    /** 所有情境，依指令補完顯示的順序排列。 */
    val all: List<HeadlessHistoryScenario> = listOf(
        RIICHI_EAST,
        RIICHI_HANCHAN,
        THREE_PLAYER_RIICHI_EAST,
        THREE_PLAYER_RIICHI_HANCHAN,
        TAIWAN_EAST,
        TAIWAN_FOUR_WINDS,
    )

    /**
     * 依識別碼找情境。
     *
     * @param identifier 情境的識別碼。
     * @return 對應的情境；沒有時為 null。
     */
    fun find(identifier: String): HeadlessHistoryScenario? = all.firstOrNull { it.identifier == identifier }
}
