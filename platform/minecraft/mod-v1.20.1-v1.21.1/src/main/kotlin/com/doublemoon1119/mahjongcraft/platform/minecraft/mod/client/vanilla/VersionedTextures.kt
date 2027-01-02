package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId

/** 各版本位置不同的貼圖。 */
internal object VersionedTextures {
    /** 原版的全白貼圖。 */
    val WHITE: Identifier = resourceId("minecraft", "textures/misc/white.png")

    /** 原版鞘翅的貼圖。 */
    val ELYTRA: Identifier = resourceId("minecraft", "textures/entity/elytra.png")
}
