package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiFamilyRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig

/**
 * [DebugAutoNorthRiichiRuleModule] 的規則配置。所有設定都沿用 [base]，只是改由開發用規則模組處理。
 *
 * @property base 三人日麻的完整設定。
 */
data class DebugAutoNorthRiichiRuleConfig(
    val base: ThreePlayerRiichiRuleConfig = ThreePlayerRiichiRuleConfig(),
) : RiichiFamilyRuleConfig by base
