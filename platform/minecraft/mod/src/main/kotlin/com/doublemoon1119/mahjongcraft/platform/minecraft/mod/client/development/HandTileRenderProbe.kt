@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.SeatedHandFrame
import java.util.UUID
import kotlin.uuid.Uuid

/**
 * 開發工具觀察本機手牌擺放與牌張繪製的探針，例如確認某一幀以哪一份排列擺放手牌、哪些牌經過預設的繪製方式畫出。
 *
 * - 全部在用戶端執行緒呼叫。
 * - 擺放的幀號在每次建立本機手牌布局時加一，布局在 `GameRenderer.render` 開頭建立，同一幀的世界繪製在它之後。
 * - 預設什麼都不做。
 */
interface HandTileRenderProbe {
    /**
     * 已建立這一幀的本機手牌布局。
     *
     * @param layoutFrame 這一幀的擺放幀號。
     * @param seated 這一幀擺放本人手牌依據的資料。這一幀沒有擺放本人手牌時為 null。
     */
    fun layoutSampled(layoutFrame: Long, seated: SeatedHandFrame?) = Unit

    /**
     * 已開始接收一份本人手牌排列紀錄。
     *
     * @param layoutFrame 收到時最近一次建立布局的擺放幀號；之後的幀號才會用到這份紀錄。
     * @param tableId 桌子。
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     */
    fun handOrderResetApplied(layoutFrame: Long, tableId: Uuid, matchId: Uuid, openingGeneration: Long) = Unit

    /**
     * 一張牌已通過隱形判斷並送出牌面模型。
     *
     * @param layoutFrame 目前的擺放幀號。
     * @param entityId 牌實體的 UUID。
     * @param handLayoutOverride 是否以本機手牌布局的位置與姿態畫出。
     * @param animating 是否以共享的移動動畫畫出。
     * @param shadowPass 是否在光影模組畫陰影圖時畫出。
     */
    fun tileSubmitted(layoutFrame: Long, entityId: UUID, handLayoutOverride: Boolean, animating: Boolean, shadowPass: Boolean) = Unit
}
