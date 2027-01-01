package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.api.Config
import dev.detekt.api.RuleName
import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

/** 提供 MahjongCraft 專用的檢查規則集合：KDoc 格式與參數標籤、多行呼叫的參數名稱、自動測試不以實際時間等待、直接寫入權威狀態的 opt-in、不直接讀取系統時間，以及共用程式不引用版本專用的繪製型別。 */
class MahjongCraftRuleSetProvider : RuleSetProvider {
    /** 規則集合在 detekt 中使用的識別碼。 */
    override val ruleSetId: RuleSetId = RuleSetId("mahjongcraft")

    /** 建立此規則集合的規則實例。 */
    override fun instance(): RuleSet = RuleSet(
        ruleSetId,
        mapOf(
            RuleName("KDocOpeningLine") to { config: Config -> KDocOpeningLineRule(config) },
            RuleName("KDocTagSpacing") to { config: Config -> KDocTagSpacingRule(config) },
            RuleName("KDocParameterTags") to { config: Config -> KDocParameterTagsRule(config) },
            RuleName("MultilineCallArgumentName") to { config: Config -> MultilineCallArgumentNameRule(config) },
            RuleName("AutotestTimedWait") to { config: Config -> AutotestTimedWaitRule(config) },
            RuleName("RawAuthoritativeWriteOptIn") to { config: Config -> RawAuthoritativeWriteOptInRule(config) },
            RuleName("DirectSystemTime") to { config: Config -> DirectSystemTimeRule(config) },
            RuleName("VersionSpecificDrawing") to { config: Config -> VersionSpecificDrawingRule(config) },
        ),
    )
}
