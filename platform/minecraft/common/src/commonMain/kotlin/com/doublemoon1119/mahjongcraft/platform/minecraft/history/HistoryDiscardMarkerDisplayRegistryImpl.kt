package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryDiscardMarkerDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryDiscardMarkerDisplayDefinition
/** [HistoryDiscardMarkerDisplayRegistry] 的記憶體實作。 */
class HistoryDiscardMarkerDisplayRegistryImpl : HistoryDiscardMarkerDisplayRegistry {
    private val displays = mutableMapOf<String, HistoryDiscardMarkerDisplay>()

    override var isFrozen: Boolean = false
        private set

    override val registrationKeys: Set<String> get() = displays.keys.toSet()

    override fun register(definition: HistoryDiscardMarkerDisplayDefinition) {
        val markerId = definition.markerId
        val display = definition.display
        check(!isFrozen) { "History discard marker display registry is frozen" }
        NamespacedId.requireValid(markerId) { "History discard marker ID must be namespaced: $markerId" }
        require(displays.putIfAbsent(markerId, display) == null) { "Duplicate history discard marker display: $markerId" }
    }

    override fun find(markerId: String): HistoryDiscardMarkerDisplay? = displays[markerId]

    override fun freeze() {
        isFrozen = true
    }
}
