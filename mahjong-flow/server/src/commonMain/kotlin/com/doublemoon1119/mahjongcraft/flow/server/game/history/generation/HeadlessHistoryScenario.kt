package com.doublemoon1119.mahjongcraft.flow.server.game.history.generation

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig

/**
 * 開發用對局生成的情境：一組規則設定與它的穩定識別碼。開局仍沿用正式隨機初始化，座位全部由 AI 坐滿。
 *
 * 情境清單由組裝層提供，這裡不列舉任何具體規則。
 *
 * @property identifier 生成情境的穩定識別碼。
 * @property ruleConfig 對局規則設定。座位數取其人數上限。
 */
data class HeadlessHistoryScenario(val identifier: String, val ruleConfig: MahjongRuleConfig)
