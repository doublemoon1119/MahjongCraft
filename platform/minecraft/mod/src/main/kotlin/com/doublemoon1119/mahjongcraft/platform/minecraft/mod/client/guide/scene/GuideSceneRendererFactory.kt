package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer

/**
 * 為每個畫面建立自己的場景繪製器。
 *
 * @property tileFaces 印上牌面的角落標籤。
 * @property roundInfoPanel 繪製局況面板。
 * @property tableStatusPanel 繪製桌面局況面板。
 * @property playerInfoPanel 繪製玩家資訊面板。
 */
class GuideSceneRendererFactory(
    private val tileFaces: MahjongTileFaceRenderer,
    private val roundInfoPanel: RoundInfoPanelRenderer,
    private val tableStatusPanel: TableStatusPanelRenderer,
    private val playerInfoPanel: PlayerInfoPanelRenderer,
) {
    /**
     * 建立場景繪製器。
     *
     * @return 新的場景繪製器，由呼叫端釋放。
     */
    internal fun create(): GuideSceneRenderer = GuideSceneRenderer(
        tileFaces = tileFaces,
        roundInfoPanel = roundInfoPanel,
        tableStatusPanel = tableStatusPanel,
        playerInfoPanel = playerInfoPanel,
    )
}
