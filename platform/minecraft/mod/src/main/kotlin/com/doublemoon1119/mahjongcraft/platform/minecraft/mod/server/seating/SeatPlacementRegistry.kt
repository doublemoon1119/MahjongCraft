package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.SeatPlacementRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.seating.v0.SeatPlacementDefinition

/** 保存初始化期間的放置能力，執行期只讀取排序後的獨立清單。 */
internal class SeatPlacementRegistry : SeatPlacementRegistrar {
    /** 依完整識別碼保存定義。 */
    private val definitions = linkedMapOf<String, SeatPlacementDefinition>()

    override val registrationKeys: Set<String>
        get() = definitions.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: SeatPlacementDefinition) {
        check(!isFrozen) { "Seat placement registry is frozen" }
        require(definitions.putIfAbsent(definition.id, definition) == null) { "Duplicate seat placement: ${definition.id}" }
    }

    /** 初始化完成後停止登記。 */
    fun freeze() {
        isFrozen = true
    }

    /**
     * 取得依優先順序排列的能力快照。
     *
     * @return 優先值由大到小，同值依識別碼排列的清單。
     */
    fun entries(): List<SeatPlacementDefinition> = definitions.values.sortedWith(
        comparator = compareByDescending<SeatPlacementDefinition> { it.priority }.thenBy { it.id },
    )
}
