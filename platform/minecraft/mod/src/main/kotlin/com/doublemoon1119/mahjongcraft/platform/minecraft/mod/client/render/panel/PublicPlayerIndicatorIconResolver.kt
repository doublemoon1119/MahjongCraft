package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tableprop.ClientTablePropPreviewRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PublicPlayerIndicatorDisplayRegistry
import net.minecraft.world.item.ItemStack

/**
 * 找出公開標記前面要畫的物品圖示：顯示設定指定的桌面物件種類，由那個種類的客戶端登記提供與桌上實體相同外觀的物品。
 *
 * @property displays 公開標記的顯示設定。
 * @property tableProps 桌面物件種類的客戶端登記。
 */
class PublicPlayerIndicatorIconResolver internal constructor(
    private val displays: PublicPlayerIndicatorDisplayRegistry,
    private val tableProps: ClientTablePropPreviewRegistry,
) {
    /**
     * @param indicator 要顯示的公開標記。
     * @return 圖示的物品。顯示設定沒有圖示，或物件種類不能當圖示時為 null。
     */
    fun resolve(indicator: PublicPlayerIndicator): ItemStack? {
        val displayId = (indicator.indicatorValue as? PublicPlayerIndicatorValue.Option)?.optionId ?: indicator.id
        val icon = displays.find(displayId)?.icon ?: return null
        return tableProps.find(icon.kind)?.iconProvider?.icon(icon.content)
    }
}
