package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tableprop.ClientTablePropPreviewRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PublicPlayerIndicatorDisplayRegistry
import net.minecraft.world.item.ItemStack

/**
 * 找出公開標記旁邊要畫的圖示：
 * - 物品圖示：顯示設定指定的桌面物件種類，由那個種類的客戶端登記提供與桌上實體相同外觀的物品。
 * - 牌面範圍：顯示設定指定的一段牌面。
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
        val icon = display(indicator)?.icon ?: return null
        return tableProps.find(icon.kind)?.iconProvider?.icon(icon.content)
    }

    /**
     * @param indicator 要顯示的公開標記。
     * @return 名稱後面要畫的牌面範圍。顯示設定沒有指定時為 null。
     */
    fun resolveTileRange(indicator: PublicPlayerIndicator): TileFaceRange? = display(indicator)?.tileRange

    /**
     * @param indicator 公開標記。選項型的標記以選項查詢。
     * @return 登記的顯示設定。沒有登記時為 null。
     */
    private fun display(indicator: PublicPlayerIndicator): PublicPlayerIndicatorDisplay? = displays.find((indicator.indicatorValue as? PublicPlayerIndicatorValue.Option)?.optionId ?: indicator.id)
}
