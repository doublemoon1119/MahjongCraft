package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId

/** 各版本位置不同的貼圖。 */
internal object VersionedTextures {
    /** 全白貼圖。這個版本的原版沒有，使用模組自己的。 */
    val WHITE: Identifier = resourceId("mahjongcraft", "textures/misc/white.png")

    /** 原版鞘翅的貼圖。 */
    val ELYTRA: Identifier = resourceId("minecraft", "textures/entity/equipment/wings/elytra.png")
}
