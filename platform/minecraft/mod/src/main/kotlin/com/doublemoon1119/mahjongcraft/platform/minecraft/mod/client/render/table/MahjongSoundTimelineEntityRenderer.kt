package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongSoundTimelineEntity
import net.minecraft.client.renderer.entity.EntityRendererProvider

/**
 * 無形聲音時間線的空 renderer。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
class MahjongSoundTimelineEntityRenderer(
    context: EntityRendererProvider.Context,
) : CanvasEntityRenderer<MahjongSoundTimelineEntity>(context)
