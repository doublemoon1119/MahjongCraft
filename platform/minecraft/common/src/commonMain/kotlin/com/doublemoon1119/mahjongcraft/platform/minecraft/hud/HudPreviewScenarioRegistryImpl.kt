package com.doublemoon1119.mahjongcraft.platform.minecraft.hud

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewScenarioDefinition

/** [HudPreviewScenarioRegistry] 的記憶體實作。 */
class HudPreviewScenarioRegistryImpl : HudPreviewScenarioRegistry {
    /** 依登記順序保存的情境。 */
    private val definitions = mutableListOf<HudPreviewScenarioDefinition>()

    override var isFrozen: Boolean = false
        private set

    override val scenarios: List<HudPreviewScenarioDefinition> get() = definitions.toList()

    override fun register(definition: HudPreviewScenarioDefinition) {
        check(!isFrozen) { "HUD preview scenario registry is frozen" }
        NamespacedId.requireValid(definition.id) { "HUD preview scenario ID must be namespaced: ${definition.id}" }
        require(definitions.none { it.id == definition.id }) { "Duplicate HUD preview scenario: ${definition.id}" }
        definitions += definition.copy(actions = definition.actions.map { it.copy(previewTileAssetKeys = it.previewTileAssetKeys.toList()) })
    }

    override fun freeze() {
        isFrozen = true
    }
}
