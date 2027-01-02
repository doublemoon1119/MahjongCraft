package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatEntity
import net.minecraft.client.renderer.entity.EntityRendererProvider

/**
 * 麻將凳隱形座位的空 renderer。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
class MahjongStoolSeatEntityRenderer(
    context: EntityRendererProvider.Context,
) : CanvasEntityRenderer<MahjongStoolSeatEntity>(context)
