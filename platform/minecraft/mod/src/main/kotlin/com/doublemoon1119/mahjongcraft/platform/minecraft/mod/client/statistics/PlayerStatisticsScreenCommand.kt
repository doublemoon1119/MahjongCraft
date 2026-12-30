package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.OpenScreenCommand

/**
 * 開啟對局數據畫面的客戶端指令 `/mahjongcraft_client statistics screen`。
 *
 * @param screens 開啟畫面的入口。
 */
internal class PlayerStatisticsScreenCommand(screens: PlayerStatisticsScreenController) : OpenScreenCommand(feature = "statistics", open = screens::openFromCommand)
