package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableMeldArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
/**
 * [TableTileLayoutProfileRegistry] 的記憶體實作。
 *
 * 登記時拒絕只看配置就知道放不下的組合，例如副露放在牌牆與手牌之間、標準 17 墩的牌牆卻沒有往桌心移動夠多。
 * 跟規則牌牆墩數有關的部分要等擺牌時才知道墩數，留在擺牌時檢查。
 */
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
        requireFits(ruleModuleId, definition.profile)
        require(definitions.putIfAbsent(ruleModuleId, definition) == null) { "Duplicate table tile layout profile: $ruleModuleId" }
    }

    override fun profileFor(ruleModuleId: String): TableTileLayoutProfile = definitions[ruleModuleId]?.profile ?: TableTileLayoutProfile.STANDARD

    override fun setAsideTileLimitFor(ruleModuleId: String): Int = definitions[ruleModuleId]?.setAsideTileLimit ?: 0

    /**
     * 拒絕只看配置就知道放不下的組合。
     *
     * @param ruleModuleId 登記的規則模組識別碼，用於錯誤訊息。
     * @param profile 登記的配置。
     */
    private fun requireFits(ruleModuleId: String, profile: TableTileLayoutProfile) {
        if (profile.meldArea != TableMeldArea.BETWEEN_WALL_AND_HAND) return
        val shortfall = MahjongTileTableLayout.frontMeldWallShortfall(MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE, profile)
        require(shortfall < 0.0) {
            "Table tile layout profile of $ruleModuleId lays melds between the wall and the hand, so a standard " +
                "${MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE}-stack wall needs a wall inset above ${profile.wallInset + shortfall}: ${profile.wallInset}"
        }
    }

    override fun freeze() {
        isFrozen = true
    }
}
