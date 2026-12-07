package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import net.minecraft.world.entity.Entity
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [EntitySpawnRefusal]。沒有登記時不拒絕任何生成。 */
class EntitySpawnRefusals {
    /** 登記的條件。 */
    private val refusals = CopyOnWriteArrayList<EntitySpawnRefusal>()

    /**
     * 登記一個條件。
     *
     * @param refusal 要登記的條件。
     */
    fun register(refusal: EntitySpawnRefusal) {
        refusals += refusal
    }

    /**
     * 是否有任何登記的條件拒絕這次生成。
     *
     * @param source 生成來源識別。
     * @param tableId 實體所屬麻將桌。不屬於任何麻將桌時為 null。
     * @param entity 要生成、還沒加入世界的實體。
     * @return 拒絕時為 true。
     */
    fun refuses(source: String, tableId: Uuid?, entity: Entity): Boolean = refusals.any { refusal -> refusal.refuses(source, tableId, entity) }
}
