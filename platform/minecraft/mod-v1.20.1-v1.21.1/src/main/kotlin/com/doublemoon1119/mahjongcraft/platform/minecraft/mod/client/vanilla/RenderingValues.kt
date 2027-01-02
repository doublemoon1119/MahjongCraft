package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.LivingEntityRenderer

/** 不受環境影響的最大亮度。 */
const val FULL_BRIGHT_LIGHT: Int = LightTexture.FULL_BRIGHT

/** 這些版本中三叉戟模型的型別。共用的程式一律使用這個名稱。 */
typealias TridentModel = net.minecraft.client.model.TridentModel

/** 是否為原版畫生物的繪製器。 */
internal val EntityRenderer<*>.drawsLivingEntities: Boolean get() = this is LivingEntityRenderer<*, *>
