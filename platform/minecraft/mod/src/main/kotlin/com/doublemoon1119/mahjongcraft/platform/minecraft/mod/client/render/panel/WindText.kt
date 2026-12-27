package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.Component

/**
 * 將座風轉成對應的本地化文字。
 *
 * @param wind 要顯示的座風。
 * @return 對應風牌翻譯 key 的文字。
 */
internal fun windText(wind: Wind): Component = Component.translatable(
    when (wind) {
        Wind.EAST -> MinecraftMessageKeys.TILE_HONOR_EAST
        Wind.SOUTH -> MinecraftMessageKeys.TILE_HONOR_SOUTH
        Wind.WEST -> MinecraftMessageKeys.TILE_HONOR_WEST
        Wind.NORTH -> MinecraftMessageKeys.TILE_HONOR_NORTH
    },
)
