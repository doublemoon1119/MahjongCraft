package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileLabelRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabel
/**
 * 管理 asset key（見 [Tile.toAssetKey]）對應牌面角落標籤（[TileLabel]）的 runtime registry。擴充只透過 [TileLabelRegistrar] 登記。
 *
 * - 比照 [TileEmojiRegistry] 的開放註冊表設計，內建與第三方牌種共用同一套 [register] 流程，不具特權。
 * - 這是給非中文圈玩家看的可切換輔助標籤（例如九筒右上角顯示 `9`），不影響牌面本身的材質。
 * - 沒有註冊標籤的 asset key（例如尚未提供標籤的第三方牌種）[find] 回傳 `null`。
 *   呈現端應視為不顯示標籤，不報錯也不顯示佔位符。
 */
interface TileLabelRegistry : TileLabelRegistrar {

    /** 凍結 registry。後續呼叫 [register] 將失敗。 */
    fun freeze()

    /**
     * 依 [assetKey] 尋找對應的牌面角落標籤。尚未註冊時回傳 `null`。
     *
     * @param assetKey 牌資產 key。
     * @return 已登記的標籤。未登記時為 `null`。
     */
    fun find(assetKey: String): TileLabel?
}
