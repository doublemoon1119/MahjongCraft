package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.OpenScreenCommand

/**
 * 開啟麻將手冊快捷畫面的客戶端指令 `/mahjongcraft_client handbook screen`。
 *
 * @param screens 開啟畫面的入口。
 */
internal class HandbookScreenCommand(screens: MahjongHandbookScreenController) : OpenScreenCommand(feature = "handbook", open = screens::openFromCommand)
