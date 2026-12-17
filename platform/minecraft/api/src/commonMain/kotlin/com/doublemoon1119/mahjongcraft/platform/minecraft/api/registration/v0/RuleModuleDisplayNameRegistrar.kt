package com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition

/** 擴充登記規則名稱時取得的登記介面。查詢與凍結由 MahjongCraft 進行。 */
interface RuleModuleDisplayNameRegistrar {
    /** 目前已登記規則模組 ID 的快照，依登記順序排列。 */
    val registrationKeys: Set<String>

    /** 是否已禁止後續註冊。 */
    val isFrozen: Boolean

    /**
     * 登記完整描述。凍結後或身分重複時拒絕，不提前呼叫來源。
     *
     * @param definition 集中保存登記身分與內容的描述。
     */
    fun register(definition: RuleModuleDisplayNameDefinition)
}
