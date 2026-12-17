package com.doublemoon1119.mahjongcraft.platform.minecraft.rule

import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar

/**
 * 開放註冊的麻將規則模組顯示名稱對照表。擴充只透過 [RuleModuleDisplayNameRegistrar] 登記。
 *
 * 比照 [AiStrategyDisplayNameRegistry] 的既有設計。
 * key 用 [MahjongModuleRegistry] 本來就有的穩定
 * `String` 識別碼（`MahjongRuleModule.id`，例如 `"mahjongcraft:riichi"`），
 * 第三方規則模組登記時沿用同一個 id，不需要另外設計一套識別碼。
 */
interface RuleModuleDisplayNameRegistry : RuleModuleDisplayNameRegistrar {

    /** 凍結 registry。凍結後不得新增顯示名稱。 */
    fun freeze()

    /** 查詢 [ruleModuleId] 的顯示名稱 translation key。未登記時回傳 null。 */
    fun find(ruleModuleId: String): String?
}
