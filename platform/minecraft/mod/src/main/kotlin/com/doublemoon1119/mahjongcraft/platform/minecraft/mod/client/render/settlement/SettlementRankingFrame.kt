package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownIndicator
import net.minecraft.network.chat.Component

/**
 * 排名頁這一幀要畫的內容。
 *
 * @property panel 量測好的內容與大小。
 * @property timeline 播放進度。
 * @property rows 每位玩家的排名列。
 * @property panelHalfWidth 目前面板寬度的一半。換頁途中與 [SettlementRankingPanel.halfWidth] 不同。
 * @property panelBottom 目前面板的下界。換頁途中與 [SettlementRankingPanel.bottom] 不同。
 * @property levels 展開明細的玩家與展開程度。
 * @property indicator 輪流展開的指示器。沒有時為 null。
 * @property hint 面板右下角的提示。沒有時為 null。
 */
internal data class SettlementRankingFrame(
    val panel: SettlementRankingPanel,
    val timeline: SettlementRankingTimeline,
    val rows: List<SettlementRankingRow>,
    val panelHalfWidth: Float,
    val panelBottom: Float,
    val levels: Map<String, Float>,
    val indicator: SettlementBreakdownIndicator?,
    val hint: Component?,
)
