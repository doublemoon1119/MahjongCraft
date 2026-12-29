package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 關閉旁觀時一併隱藏旁觀者看到的手牌，避免兩個設定互相矛盾。
 *
 * @receiver 要整理的設定。
 * @return 整理後的設定。開放旁觀時保持不變。
 */
@MahjongCraftPlatformApi
fun GameConfig.withConsistentSpectatorVisibility(): GameConfig = if (flowConfig.spectatingPolicy == SpectatingPolicy.DISABLED) {
    copy(flowConfig = flowConfig.copy(spectatorHandVisibility = SpectatorHandVisibility.HIDDEN))
} else {
    this
}
