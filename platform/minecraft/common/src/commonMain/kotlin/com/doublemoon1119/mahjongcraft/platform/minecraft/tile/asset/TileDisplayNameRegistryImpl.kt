package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileStyleDisplayNameDefinition
/**
 * [TileDisplayNameRegistry] 的預設記憶體實作。
 *
 * 建構時不預先加入任何映射。內建與第三方顯示名稱使用相同的 [register] 流程，並由外層組裝完成後
 * 呼叫 [freeze]。
 */
class TileDisplayNameRegistryImpl : TileDisplayNameRegistry {
    /** 依牌種 ID 保存顯示名稱 translation key。 */
    private val translationKeysByTypeId = mutableMapOf<TileTypeId, String>()

    /** 依外觀樣式與基本牌面保存顯示名稱 translation key。 */
    private val translationKeysByStyle = mutableMapOf<Pair<String, Tile>, String>()

    override val registrationKeys: Set<String>
        get() = translationKeysByTypeId.keys.mapTo(mutableSetOf(), TileTypeId::toString) +
            translationKeysByStyle.keys.map { (styleId, tile) -> "$styleId:$tile" }

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: TileDisplayNameDefinition) {
        val typeId = definition.typeId
        val translationKey = definition.translationKey
        check(!isFrozen) { "Tile display name registry is frozen" }
        require(typeId !in translationKeysByTypeId) {
            "Display name already registered for tile type: $typeId"
        }
        translationKeysByTypeId[typeId] = translationKey
    }

    override fun register(definition: TileStyleDisplayNameDefinition) {
        val key = definition.styleId to definition.tile
        check(!isFrozen) { "Tile display name registry is frozen" }
        require(key !in translationKeysByStyle) {
            "Display name already registered for tile style: ${definition.styleId} on ${definition.tile}"
        }
        translationKeysByStyle[key] = definition.translationKey
    }

    override fun freeze() {
        isFrozen = true
    }

    override fun find(typeId: TileTypeId): String? = translationKeysByTypeId[typeId]

    override fun findStyle(styleId: String, tile: Tile): String? = translationKeysByStyle[styleId to tile]
}
