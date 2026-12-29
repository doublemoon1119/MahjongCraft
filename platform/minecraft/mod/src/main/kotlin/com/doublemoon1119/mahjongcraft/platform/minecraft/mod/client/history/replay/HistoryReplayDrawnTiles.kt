package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

/**
 * 回放場景上一幀畫出的牌，供自動測試確認可見性設定。
 *
 * @property faceDownWallTiles 牌牆中牌面朝下的牌畫了幾張。
 * @property faceUpWallTiles 牌牆中翻開的牌畫了幾張。
 * @property projectedTiles 投影在桌面上的透明牌有幾張。
 * @property dealInTiles 標示為會放銃的手牌有幾張。
 */
data class HistoryReplayDrawnTiles(val faceDownWallTiles: Int, val faceUpWallTiles: Int, val projectedTiles: Int, val dealInTiles: Int)
