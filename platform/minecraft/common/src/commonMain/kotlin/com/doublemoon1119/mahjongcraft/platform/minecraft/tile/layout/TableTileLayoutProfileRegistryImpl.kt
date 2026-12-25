package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
/**
 * [TableTileLayoutProfileRegistry] 的記憶體實作。
 *
 * 登記時拒絕只看配置就知道放不下的組合，例如：
 *
 * - 副露放在牌牆與手牌之間，標準 17 墩的牌牆卻沒有往桌心移動夠多。
 * - 斜擺的標準 17 墩牌牆超出桌面。
 * - 牌河排成整齊的列，牌牆內縮或斜擺得太多，牌河往桌心收到相鄰兩家碰在一起。
 * - 有正要交給其他玩家的牌區，牌牆中段卻碰到手牌前方的走道。
 *
 * 墩數更多的牌牆要等擺牌時才知道墩數，留在建立牌牆投影時檢查，見 [MahjongTileTableLayout.requireWallFits]。
 * 散放的牌河放不放得下也取決於實際的墩數，留在開局前檢查，見 [MahjongTileTableLayout.requireScatterRoom]。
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
        if (definition.passingAreaIds.isNotEmpty()) {
            val shortfall = MahjongTileTableLayout.passingLaneWallShortfall(definition.profile)
            require(shortfall <= 0.0) { "Table tile layout profile of $ruleModuleId leaves the wall in the passing lane: $shortfall" }
        }
        require(definitions.putIfAbsent(ruleModuleId, definition) == null) { "Duplicate table tile layout profile: $ruleModuleId" }
    }

    override fun profileFor(ruleModuleId: String): TableTileLayoutProfile = definitions[ruleModuleId]?.profile ?: TableTileLayoutProfile.STANDARD

    override fun setAsideTileLimitFor(ruleModuleId: String): Int = definitions[ruleModuleId]?.setAsideTileLimit ?: 0

    override fun passingAreaIdsFor(ruleModuleId: String): Set<String> = definitions[ruleModuleId]?.passingAreaIds.orEmpty()

    override fun centreDiscardReasons(): Map<String, String> = definitions.entries.mapNotNull { (ruleModuleId, definition) ->
        MahjongTileTableLayout.centreDiscardReason(definition.profile)?.let { ruleModuleId to it }
    }.toMap()

    /**
     * 拒絕只看配置就知道放不下的組合。
     *
     * @param ruleModuleId 登記的規則模組識別碼，用於錯誤訊息。
     * @param profile 登記的配置。
     */
    private fun requireFits(ruleModuleId: String, profile: TableTileLayoutProfile) {
        runCatching { MahjongTileTableLayout.requireWallFits(MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE, profile) }.onFailure { error ->
            throw IllegalArgumentException("Table tile layout profile of $ruleModuleId does not fit: ${error.message}", error)
        }
        if (profile.discardArea == TableDiscardArea.ROWS) {
            val gap = MahjongTileTableLayout.discardRowCenterGap(profile)
            require(gap >= profile.tileSize.padding) {
                "Table tile layout profile of $ruleModuleId moves the discard rows so far toward the centre that neighbouring rows meet: $gap"
            }
        }
    }

    override fun freeze() {
        isFrozen = true
    }
}
