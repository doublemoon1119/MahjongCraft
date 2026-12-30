package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsBadgeDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsWinDisplayDefinition

/** [PlayerStatisticsItemDisplayRegistry] 的記憶體實作。 */
class PlayerStatisticsItemDisplayRegistryImpl : PlayerStatisticsItemDisplayRegistry {
    private val displays = mutableMapOf<String, PlayerStatisticsItemDisplay>()

    /** 以規則模組 ID 索引的和牌文字。 */
    private val wins = mutableMapOf<String, StatisticsWinDisplayDefinition>()

    /** 以規則模組 ID 索引的進度分頁。 */
    private val badgeRoots = mutableMapOf<String, String>()

    override val registrationKeys: Set<String> get() = displays.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: PlayerStatisticsItemDisplayDefinition) {
        val id = definition.id
        check(!isFrozen) { "Player statistics item display registry is frozen" }
        NamespacedId.requireValid(id) { "Player statistics item display ID must be namespaced: $id" }
        require(displays.putIfAbsent(id, definition.display) == null) { "Duplicate player statistics item display ID: $id" }
    }

    override fun registerWin(definition: StatisticsWinDisplayDefinition) {
        val ruleModuleId = definition.ruleModuleId
        check(!isFrozen) { "Player statistics item display registry is frozen" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
        require(wins.putIfAbsent(ruleModuleId, definition) == null) { "Duplicate statistics win display: $ruleModuleId" }
    }

    override fun registerBadges(definition: StatisticsBadgeDisplayDefinition) {
        val ruleModuleId = definition.ruleModuleId
        val root = definition.rootAdvancementId
        check(!isFrozen) { "Player statistics item display registry is frozen" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
        NamespacedId.requireValid(root) { "Badge root advancement ID must be namespaced: $root" }
        require(badgeRoots.putIfAbsent(ruleModuleId, root) == null) { "Duplicate statistics badges: $ruleModuleId" }
    }

    override fun findBadgeRoot(ruleModuleId: String): String? = badgeRoots[ruleModuleId]

    override fun findWin(ruleModuleId: String): StatisticsWinDisplayDefinition? = wins[ruleModuleId]

    override fun find(id: String): PlayerStatisticsItemDisplay? = displays[id]

    override fun freeze() {
        isFrozen = true
    }
}
