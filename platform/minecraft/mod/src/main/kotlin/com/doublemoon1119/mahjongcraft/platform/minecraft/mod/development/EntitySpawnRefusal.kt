package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 開發工具讓正式實體生成失敗的條件，例如讓指定牌桌的牌牆生成失敗，觀察失敗時的呈現。
 *
 * 被拒絕的生成與世界拒絕加入實體一樣回報失敗，不加入世界。
 */
fun interface EntitySpawnRefusal {
    /**
     * 是否拒絕這次生成。
     *
     * @param source 生成來源識別，例如 `tile-wall`。
     * @param tableId 實體所屬麻將桌。不屬於任何麻將桌時為 null。
     * @param entity 要生成、還沒加入世界的實體。
     * @return 拒絕時為 true。
     */
    fun refuses(source: String, tableId: Uuid?, entity: Entity): Boolean
}
