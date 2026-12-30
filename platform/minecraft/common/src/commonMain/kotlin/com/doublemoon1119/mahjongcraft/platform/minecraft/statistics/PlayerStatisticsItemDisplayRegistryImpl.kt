package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplayDefinition

/** [PlayerStatisticsItemDisplayRegistry] 的記憶體實作。 */
class PlayerStatisticsItemDisplayRegistryImpl : PlayerStatisticsItemDisplayRegistry {
    private val displays = mutableMapOf<String, PlayerStatisticsItemDisplay>()

    override val registrationKeys: Set<String> get() = displays.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: PlayerStatisticsItemDisplayDefinition) {
        val id = definition.id
        check(!isFrozen) { "Player statistics item display registry is frozen" }
        NamespacedId.requireValid(id) { "Player statistics item display ID must be namespaced: $id" }
        require(displays.putIfAbsent(id, definition.display) == null) { "Duplicate player statistics item display ID: $id" }
    }

    override fun find(id: String): PlayerStatisticsItemDisplay? = displays[id]

    override fun freeze() {
        isFrozen = true
    }
}
