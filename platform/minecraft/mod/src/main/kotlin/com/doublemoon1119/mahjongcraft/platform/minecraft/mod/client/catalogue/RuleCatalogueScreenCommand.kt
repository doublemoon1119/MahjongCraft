package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.OpenScreenCommand

/**
 * 不需要加入房間的客戶端規則一覽指令 `/mahjongcraft_client catalogue screen`。
 *
 * @param screens 開啟畫面的入口。
 */
internal class RuleCatalogueScreenCommand(screens: RuleCatalogueScreenController) : OpenScreenCommand(feature = "catalogue", open = screens::openGeneral)
