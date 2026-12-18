package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.RuleDecisionDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange

/** [RuleDecisionDisplayNameRegistry] 的記憶體實作。 */
class RuleDecisionDisplayNameRegistryImpl : RuleDecisionDisplayNameRegistry {
    /** 依完整 ID 索引的 translation key。 */
    private val translations = mutableMapOf<String, String>()

    /** 依完整 ID 索引的選項預覽牌面範圍。 */
    private val previewTileRanges = mutableMapOf<String, TileFaceRange>()

    override val registrationKeys: Set<String> get() = translations.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: RuleDecisionDisplayNameDefinition) {
        val id = definition.id
        val translationKey = definition.translationKey
        check(!isFrozen) { "Rule-decision display-name registry is frozen" }
        NamespacedId.requireValid(id) {
            "Rule-decision display ID must be namespaced: $id"
        }
        require(translationKey.isNotBlank()) { "Translation key must not be blank" }
        require(translations.putIfAbsent(id, translationKey) == null) {
            "Duplicate rule-decision display ID: $id"
        }
        definition.previewTileRange?.let { previewTileRanges[id] = it }
    }

    override fun find(id: String): String? = translations[id]

    override fun findPreviewTileRange(id: String): TileFaceRange? = previewTileRanges[id]

    override fun freeze() {
        isFrozen = true
    }
}
