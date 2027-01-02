package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType

/**
 * 載入器提供的用戶端繪製與模型登記。
 *
 * 只在用戶端使用，由用戶端進入點呼叫。登記何時生效由載入器決定，但都在第一次繪製之前。
 */
interface ClientRegistrar : ItemModelRegistrar {
    /**
     * 登記實體的繪製器。
     *
     * @param type 實體型別。
     * @param provider 建立繪製器的函式。
     */
    fun <T : Entity> registerEntityRenderer(type: EntityType<out T>, provider: EntityRendererProvider<T>)
}
