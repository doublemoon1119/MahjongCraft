package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
/** [TableTileLayoutProfileRegistry] 的記憶體實作。 */
class TableTileLayoutProfileRegistryImpl : TableTileLayoutProfileRegistry {
    /** 依規則模組識別碼索引的登記內容。 */
    private val definitions = mutableMapOf<String, TableTileLayoutProfileDefinition>()

    override val registrationKeys: Set<String> get() = definitions.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: TableTileLayoutProfileDefinition) {
        val ruleModuleId = definition.ruleModuleId
        check(!isFrozen) { "Table tile layout profile registry is frozen" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
        require(definitions.putIfAbsent(ruleModuleId, definition) == null) { "Duplicate table tile layout profile: $ruleModuleId" }
    }

    override fun profileFor(ruleModuleId: String): TableTileLayoutProfile = definitions[ruleModuleId]?.profile ?: TableTileLayoutProfile.STANDARD

    override fun setAsideTileLimitFor(ruleModuleId: String): Int = definitions[ruleModuleId]?.setAsideTileLimit ?: 0

    override fun freeze() {
        isFrozen = true
    }
}
