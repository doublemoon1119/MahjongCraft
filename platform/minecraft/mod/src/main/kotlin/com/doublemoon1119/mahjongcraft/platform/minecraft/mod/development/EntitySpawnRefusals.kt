package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import net.minecraft.world.entity.Entity
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [EntitySpawnRefusal]。沒有登記時不拒絕任何生成。 */
class EntitySpawnRefusals {
    /** 記錄條件處理生成結果時拋出的例外。 */
    private val logger = mahjongCraftLogger(EntitySpawnRefusals::class)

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

    /**
     * 把一次生成的結果交給每個登記的條件。某個條件拋出例外時記錄下來，繼續交給其他條件，不影響生成的結果。
     *
     * @param source 生成來源識別。
     * @param tableId 實體所屬麻將桌。不屬於任何麻將桌時為 null。
     * @param entity 這次生成的實體。
     * @param spawned 實體是否加入了世界。
     */
    fun spawnCompleted(source: String, tableId: Uuid?, entity: Entity, spawned: Boolean) {
        refusals.forEach { refusal ->
            runCatching { refusal.spawnCompleted(source, tableId, entity, spawned) }.onFailure { throwable ->
                logger.error("Entity spawn result observer threw: source={} tableId={} uuid={}", source, tableId, entity.uuid, throwable)
            }
        }
    }
}
