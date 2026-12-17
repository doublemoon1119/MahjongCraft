package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.client

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import net.minecraft.world.item.ItemStack

/** 客戶端主執行緒的桌上物件圖示，例如玩家資訊面板上公開標記前面的點棒圖示。 */
fun interface TablePropIconProvider {
    /**
     * 依物件內容提供畫成物品圖示的 [ItemStack]，必須與桌上那個物件的實體畫出的外觀相同。
     *
     * 框架只用來繪製，不修改也不放進任何物品欄。
     *
     * @param content 物件內容。
     * @return 畫成圖示的物品。內容無法呈現時為 null。
     */
    fun icon(content: TablePropContent): ItemStack?
}
