package com.doublemoon1119.mahjongcraft.rules.riichi.testing

import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiLegalActionValidator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiFamilyRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.TestTableStateFactory

/**
 * 用於日麻單元測試的 [TableState] 工廠：與 [FakeTableStateFactory] 相同，只多了日麻的預設桌況組件。
 *
 * - 預設牌山包含牌張，符合 [RiichiLegalActionValidator] 對河底、海底鳴牌與立直摸牌機會的檢查。
 * - 日麻系設定（[RiichiFamilyRuleConfig]）預設建立零供託與本局初始進度的組件，其他設定為空集合。
 */
object FakeRiichiTableStateFactory : TestTableStateFactory(
    defaultComponents = { config -> if (config is RiichiFamilyRuleConfig) riichiTableComponents() else ComponentSet.EMPTY },
)
