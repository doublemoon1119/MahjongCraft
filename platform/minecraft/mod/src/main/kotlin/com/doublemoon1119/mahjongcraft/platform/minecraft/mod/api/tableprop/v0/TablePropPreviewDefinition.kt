package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropKindDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.client.TablePropIconProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.client.TablePropPreviewProvider

/**
 * 客戶端初始化時登記的一種桌上物件預覽。
 *
 * @property definition 與伺服器登記相同的種類定義，提供識別碼與擺放用的尺寸。
 * @property iconProvider 提供與實體相同外觀的物品圖示，例如玩家資訊面板上公開標記前面的圖示。沒有時這種物件不能當圖示。
 * @property provider 建立不加入世界的實體的工廠。
 */
class TablePropPreviewDefinition(
    val definition: TablePropKindDefinition,
    val iconProvider: TablePropIconProvider? = null,
    val provider: TablePropPreviewProvider,
) {
    /** 物件種類識別碼。 */
    val id: String get() = definition.id
}
