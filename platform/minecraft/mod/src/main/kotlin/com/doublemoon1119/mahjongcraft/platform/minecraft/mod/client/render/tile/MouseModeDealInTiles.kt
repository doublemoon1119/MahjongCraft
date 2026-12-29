package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity

/**
 * 決定以滑鼠模式旁觀時要染紅哪些手牌。
 *
 * @property stateStore 提供旁觀時會放銃的牌。
 * @property configStore 提供是否標示的設定。
 */
class MouseModeDealInTiles(private val stateStore: ClientMahjongStateStore, private val configStore: MahjongClientConfigStore) {
    /**
     * 這張手牌現在打出會不會讓別家和牌。沒有以滑鼠模式旁觀它的牌桌，或設定關閉時一律為 false。
     *
     * @param tile 牌的實體。
     * @return 要染紅時為 true。
     */
    fun marks(tile: MahjongTileEntity): Boolean {
        val tableId = tile.managedTableId ?: return false
        if (!tile.managedByGame || !configStore.current.mouseMode.dealInTilesEnabled) return false
        val marked = stateStore.spectatorHandAnalysis(tableId)?.dealInTileIds.orEmpty()
        return tile.logicalTileId in marked && MouseModeHook.cameraView(tableId) != null
    }
}
