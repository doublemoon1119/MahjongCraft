package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.BakedModelLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.ResourceModel
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import java.util.concurrent.ConcurrentHashMap

/** 依 ID 查詢已烘焙模型。這個版本的 Fabric API 以登記時的鍵查詢額外的模型，所以記下每個 ID 的鍵。 */
object FabricBakedModelLookup : BakedModelLookup {
    /** 登記過的模型與它的鍵。重新載入資源後沿用同一個鍵。 */
    private val keys = ConcurrentHashMap<Identifier, ExtraModelKey<ResourceModel>>()

    /**
     * 登記模型時使用的鍵。
     *
     * @param id 模型 ID。
     * @return 這個 ID 的鍵。
     */
    internal fun key(id: Identifier): ExtraModelKey<ResourceModel> = keys.computeIfAbsent(id) { ExtraModelKey.create(it::toString) }

    override fun find(id: Identifier): ResourceModel? = keys[id]?.let(Minecraft.getInstance().modelManager::getModel)
}
