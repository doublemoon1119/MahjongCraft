package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/** 讀檔後接手存檔中已擺好的桌面，而不是清掉重擺。 */
fun interface TableSnapshotAdopter {
    /**
     * 接手存檔中已擺好、與 [game] 一致的桌面：不生成、不移動任何實體，只還原之後的步驟需要的呈現紀錄與手牌排列的基準。
     * 只在伺服器執行緒呼叫。
     *
     * @param server 目前的伺服器。
     * @param game 桌上呈現的對局。
     * @param arrangement 存檔時記下的擺放，以牌索引。
     * @return 桌子可用時為 true。
     */
    fun adopt(server: MinecraftServer, game: Game, arrangement: Map<Uuid, ArrangedTile>): Boolean
}
