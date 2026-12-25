package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario

/** 保存 MahjongCraft 內建 development-only 權威對局情境的凍結式 registry。 */
class DebugGameScenarioRegistry {
    /** 依 ID 排序的不可變情境索引。 */
    private val scenariosById: Map<String, DebugGameScenario> = ALL_SCENARIOS
        .onEach { scenario -> NamespacedId.requireValid(scenario.id) { "Invalid debug scenario ID: ${scenario.id}" } }
        .associateBy(DebugGameScenario::id)
        .also { indexed -> require(indexed.size == ALL_SCENARIOS.size) { "Duplicate debug scenario ID" } }
        .toSortedMap()

    /**
     * 取得指定識別碼的情境。
     *
     * @param id 情境的完整識別碼。
     * @return 已登記的情境。未知識別碼為 null。
     */
    fun get(id: String): DebugGameScenario? = scenariosById[id]

    /**
     * 取得全部已登記情境。
     *
     * @return 依識別碼排序的情境清單副本。
     */
    fun getAll(): List<DebugGameScenario> = scenariosById.values.toList()
}

/** 依規則分組登記的全部情境。 */
private val ALL_SCENARIOS: List<DebugGameScenario> = RiichiDebugGameScenarios.all + TaiwanDebugGameScenarios.all + SichuanDebugGameScenarios.all +
    GuobiaoDebugGameScenarios.all + HongKongDebugGameScenarios.all
