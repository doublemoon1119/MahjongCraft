package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import kotlinx.serialization.Serializable

/**
 * 玩家在滑鼠模式中點擊結算面板的空白處，表示這一頁看完了。
 *
 * 同一場的真人玩家都看完時提早換頁。伺服器只在 [page] 仍是面板目前那一頁時採用，晚到的點擊不會略過下一頁。
 *
 * @property panelId 結算面板實體的 UUID 字串。
 * @property page 看完的是第幾頁，從 0 開始。
 */
@Serializable
data class SettlementPageConfirmationDto(
    val panelId: String,
    val page: Int,
)
