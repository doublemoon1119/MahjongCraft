package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.BackgroundScaling
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier

/**
 * 資源包提供的一張底圖。
 *
 * @property texture 底圖的資源識別碼。
 * @property scaling 放進不同大小的面板時的延展方式。
 */
internal data class BackgroundImage(val texture: Identifier, val scaling: BackgroundScaling)
