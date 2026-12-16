package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import net.minecraft.server.MinecraftServer

/** 依對局目前的桌況，一次擺好整張桌面，不播動畫。 */
fun interface TableSnapshotPresenter {
    /**
     * 清除桌上這一場的牌，再把每張牌（牌牆、保留區、手牌、摸牌位、副露、移出的牌與牌河）直接擺在目前桌況的位置與姿態，
     * 並發布桌上物件、局況與玩家資訊。之後的桌況步驟以這次擺放為基準比較。只在伺服器執行緒呼叫。
     *
     * @param server 目前的伺服器。
     * @param game 要擺放的對局。
     * @return 桌子可用而且每張牌都生成時為 true。生成失敗時已生成的牌一併移除。
     */
    fun present(server: MinecraftServer, game: Game): Boolean
}
