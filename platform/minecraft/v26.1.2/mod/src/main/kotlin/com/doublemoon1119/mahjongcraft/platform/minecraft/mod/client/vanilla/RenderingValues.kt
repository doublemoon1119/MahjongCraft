package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.LivingEntityRenderer
import net.minecraft.util.LightCoordsUtil

/** 不受環境影響的最大亮度。 */
const val FULL_BRIGHT_LIGHT: Int = LightCoordsUtil.FULL_BRIGHT

/** 這個版本中三叉戟模型的型別。共用的程式一律使用這個名稱。 */
typealias TridentModel = net.minecraft.client.model.`object`.projectile.TridentModel

/** 是否為原版畫生物的繪製器。 */
internal val EntityRenderer<*, *>.drawsLivingEntities: Boolean get() = this is LivingEntityRenderer<*, *, *>
