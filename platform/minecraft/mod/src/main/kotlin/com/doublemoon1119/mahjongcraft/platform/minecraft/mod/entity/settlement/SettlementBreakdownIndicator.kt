package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/**
 * 明細區輪流顯示的指示器：有明細的玩家各一個點，目前這位的點拉長成進度條。
 *
 * @property count 有明細的玩家數。
 * @property current 目前這位在輪流順序中的位置。
 * @property progress 目前這位已播放的比例，0 到 1。暫停時停在原處。
 */
data class SettlementBreakdownIndicator(
    val count: Int,
    val current: Int,
    val progress: Float,
) {
    init {
        require(current in 0..<count)
    }
}
