package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status

import net.minecraft.world.entity.Entity
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 桌面局況面板顯示文字時，本機不畫的桌子中央的牌與物件。
 *
 * `EntityRenderDispatcherMixin` 對每個實體詢問 [isHidden]，所以第三方規則的物件也會隱藏。
 */
object HiddenTableCenterEntities {
    /** 不畫的實體。 */
    @Volatile
    private var hidden: Set<UUID> = emptySet()

    /**
     * 換成新的清單。
     *
     * @param entityIds 不畫的實體。
     */
    internal fun replace(entityIds: Set<Uuid>) {
        hidden = entityIds.mapTo(mutableSetOf(), Uuid::toJavaUuid)
    }

    /**
     * 實體目前是否不畫。
     *
     * @param entity 要畫的實體。
     * @return 不畫時為 true。
     */
    @JvmStatic
    fun isHidden(entity: Entity): Boolean = hidden.isNotEmpty() && entity.uuid in hidden
}
