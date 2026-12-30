package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.PlayerStatisticsItemRegistrar
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/** 以規則模組 ID 登記、bootstrap 後凍結的玩家統計項目。擴充只透過 [PlayerStatisticsItemRegistrar] 登記。 */
@MahjongCraftPlatformApi
class PlayerStatisticsItemRegistry : PlayerStatisticsItemRegistrar {
    /** 以規則模組 ID 索引的項目，不含所有規則共同的項目。 */
    private val items = linkedMapOf<String, List<PlayerStatisticsItem>>()

    override val registrationKeys: Set<String> get() = items.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: PlayerStatisticsItemsDefinition) {
        check(!isFrozen) { "Player statistics item registry is frozen" }
        NamespacedId.requireValid(definition.ruleModuleId) { "Rule module ID must be namespaced: ${definition.ruleModuleId}" }
        require(definition.ruleModuleId !in items) { "Duplicate player statistics items: ${definition.ruleModuleId}" }
        val ids = (CommonStatisticsItems.ALL + definition.items).map { it.id }
        require(ids.distinct().size == ids.size) { "Duplicate player statistics item IDs: ${definition.ruleModuleId}" }
        items[definition.ruleModuleId] = definition.items.toList()
    }

    /**
     * 取得一個規則的全部項目。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 所有規則共同的項目，接著是規則登記的項目。
     */
    fun itemsOf(ruleModuleId: String): List<PlayerStatisticsItem> = CommonStatisticsItems.ALL + items[ruleModuleId].orEmpty()

    /**
     * 取得一個規則全部項目的累計方式。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 以項目 ID 索引的累計方式，依顯示順序排列。
     */
    fun kindsOf(ruleModuleId: String): Map<String, PlayerStatisticsItemKind> = itemsOf(ruleModuleId).associate { item ->
        item.id to when (item) {
            is PlayerStatisticsItem.RoundShare -> PlayerStatisticsItemKind.ROUND_SHARE
            is PlayerStatisticsItem.WinAverage -> PlayerStatisticsItemKind.WIN_AVERAGE
            is PlayerStatisticsItem.MatchShare -> PlayerStatisticsItemKind.MATCH_SHARE
        }
    }

    /** 凍結 registry，禁止後續註冊。 */
    fun freeze() {
        isFrozen = true
    }
}
