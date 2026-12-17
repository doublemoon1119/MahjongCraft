package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy

import net.minecraft.world.entity.Entity
import org.koin.core.context.GlobalContext

/** 實體端的牌桌忙碌時段入口。 */
object TableBusySources {
    /**
     * 伺服器端的實體來源狀態改變後重新發布。實體沒有登記或執行期已不存在時不做任何事。
     *
     * @param entity 狀態剛改變的實體。
     */
    fun refresh(entity: Entity) {
        val source = entity as? TableBusySource ?: return
        if (entity.level().isClientSide) return
        val server = entity.level().server ?: return
        GlobalContext.get().get<TableBusySourceRefresher>().refresh(server, source)
    }
}
