package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.OpenScreenCommand

/**
 * 開啟「如何開始」畫面的客戶端指令 `/mahjongcraft_client guide screen`。
 *
 * @param screens 開啟畫面的入口。
 */
internal class GuideScreenCommand(screens: GuideScreenController) : OpenScreenCommand(feature = "guide", open = screens::openFromCommand)
