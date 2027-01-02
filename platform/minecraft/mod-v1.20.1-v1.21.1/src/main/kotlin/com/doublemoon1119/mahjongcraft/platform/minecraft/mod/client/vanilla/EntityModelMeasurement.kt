package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.world.entity.Entity
import kotlin.math.abs

/**
 * 量出實體的模型實際畫到多高。模型可以比實體的碰撞箱高或矮。
 *
 * - 走一次實體的繪製流程，只讀取頂點位置，不畫出任何內容。
 * - 陰影與除錯用的碰撞箱不列入。返回時陰影為開啟，與原版物品欄畫完生物後相同。
 * - 只看離中心 [halfWidth] 以內的部分，張開的翅膀等不影響結果。
 *
 * @param entity 要量的實體。
 * @param halfWidth 左右各看多寬，單位為格。
 * @return 腳底到最高點的高度，單位為格。這個範圍內沒有畫出東西時為 null。
 */
fun measureEntityModelHeight(entity: Entity, halfWidth: Float): Float? {
    var highest: Float? = null
    // 附魔光效會把兩個頂點接收者合併使用，同一個不能重複，所以每次都給新的。
    val consumers = MultiBufferSource { VertexPositionReader { x, y, _ -> if (abs(x) <= halfWidth) highest = maxOf(highest ?: y, y) } }
    val dispatcher = Minecraft.getInstance().entityRenderDispatcher
    val rendersHitBoxes = dispatcher.shouldRenderHitBoxes()
    dispatcher.setRenderShadow(false)
    dispatcher.setRenderHitBoxes(false)
    try {
        dispatcher.render(entity, 0.0, 0.0, 0.0, entity.yRot, 0f, PoseStack(), consumers, LightTexture.FULL_BRIGHT)
    } finally {
        dispatcher.setRenderHitBoxes(rendersHitBoxes)
        dispatcher.setRenderShadow(true)
    }
    return highest
}
