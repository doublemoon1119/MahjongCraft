package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.BakedModelLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.model.BakedModel

/** 以 Fabric API 對原版模型管理器的擴充依 ID 查詢已烘焙模型。 */
object FabricBakedModelLookup : BakedModelLookup {
    override fun find(id: Identifier): BakedModel? = (Minecraft.getInstance().modelManager as FabricBakedModelManager).getModel(id)
}
