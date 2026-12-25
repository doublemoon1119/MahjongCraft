package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import net.minecraft.network.chat.Component

/**
 * 可以選取的主題資源包。
 *
 * @property id 資源包清單使用的識別碼。
 * @property title 資源包名稱。
 * @property incompatibility 為其他 Minecraft 版本製作時的說明，仍然可以選取。與目前版本相容時為 null。
 */
data class ThemePack(
    val id: String,
    val title: Component,
    val incompatibility: Component? = null,
)
