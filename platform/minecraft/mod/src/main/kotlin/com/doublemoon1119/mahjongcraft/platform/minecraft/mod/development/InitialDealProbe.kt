package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 開發工具觀察開局發牌的探針，例如在生成新的牌之前放一個佔用同一個 UUID 的實體，觀察生成怎麼處理。
 *
 * - 在伺服器執行緒、發牌的呈現工作之內呼叫。
 * - 丟出的例外照呼叫位置原本的錯誤處理。
 * - 預設什麼都不做。
 */
interface InitialDealProbe {
    /**
     * 沒有實體牌牆的發牌找不到這張牌的實體，即將生成它。
     *
     * @param world 牌桌所在世界。
     * @param tableId 牌桌。
     * @param matchId 發牌所屬的場次。
     * @param tileId 即將生成的牌。
     * @param placement 牌生成的位置。
     */
    fun beforeTileSpawn(world: ServerLevel, tableId: Uuid, matchId: Uuid, tileId: Uuid, placement: MahjongTileWallPlacement) = Unit
}
