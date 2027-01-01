package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook

import net.minecraft.client.gui.screens.Screen
import net.minecraft.world.item.ItemStack

/**
 * 麻將手冊快捷畫面上的一個入口。
 *
 * @property icon 入口左側繪製的物品。
 * @property titleKey 入口名稱的翻譯鍵。
 * @property descriptionKey 入口說明的翻譯鍵。
 * @property requirementKey 使用入口需要的條件的翻譯鍵，代替說明顯示在名稱下方，說明改放在提示框。任何人都能使用時為 null。
 * @property open 以快捷畫面為返回目標開啟功能頁。
 */
internal data class HandbookEntry(
    val icon: ItemStack,
    val titleKey: String,
    val descriptionKey: String,
    val requirementKey: String? = null,
    val open: (returnScreen: Screen) -> Unit,
)
