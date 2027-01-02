package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.jade.client

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.entity.EntityType
import snownee.jade.api.IWailaClientRegistration
import snownee.jade.api.IWailaCommonRegistration
import snownee.jade.api.IWailaPlugin

/** 可以讓準星略過部分實體的 Jade 整合。各版本的 Jade 在不同的時機登記要略過的實體，由這個類別轉接。 */
abstract class TargetHidingPlugin : IWailaPlugin {
    /**
     * 登記各物件的資訊。
     *
     * @param registration Jade 的用戶端登記入口。
     */
    protected abstract fun registerObjectInfo(registration: IWailaClientRegistration)

    /**
     * 列出準星要略過的實體。
     *
     * @param hide 每種實體呼叫一次。
     */
    protected abstract fun hideEntityTypes(hide: (EntityType<*>) -> Unit)

    final override fun registerClient(registration: IWailaClientRegistration) = registerObjectInfo(registration)

    final override fun register(registration: IWailaCommonRegistration) = hideEntityTypes { type ->
        BuiltInRegistries.ENTITY_TYPE.getResourceKey(type).ifPresent(registration.entityTypeOperations()::hide)
    }
}
