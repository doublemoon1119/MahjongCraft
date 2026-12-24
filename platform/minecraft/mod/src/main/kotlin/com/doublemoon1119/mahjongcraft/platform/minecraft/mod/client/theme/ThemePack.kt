package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.ThemeCategory
import net.minecraft.network.chat.Component

/**
 * 可以選取的主題資源包。
 *
 * @property id 資源包清單使用的識別碼。
 * @property title 資源包名稱。
 * @property category 主題更換的部分。
 */
data class ThemePack(val id: String, val title: Component, val category: ThemeCategory)
