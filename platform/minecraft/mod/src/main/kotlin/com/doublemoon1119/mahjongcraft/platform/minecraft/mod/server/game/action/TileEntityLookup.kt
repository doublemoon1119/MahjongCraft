package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/** 延後的演出依呼叫端的牌識別碼找桌上的牌實體。 */
fun interface TileEntityLookup {
    /**
     * 找出 [tileId] 對應的牌實體。
     *
     * @param tileId 呼叫端的牌識別碼。
     * @return 對應的牌實體。找不到時為 null。
     */
    fun find(tileId: Uuid): MahjongTileEntity?

    companion object {
        /**
         * 以邏輯牌識別碼找 [matchId] 這一場的受管理牌，見 [ManagedTileEntityIds.find]。
         *
         * @param level 牌所在的伺服器世界。
         * @param matchId 演出所屬的場次。
         * @return 查找方式。
         */
        fun ofMatch(level: ServerLevel, matchId: Uuid): TileEntityLookup = TileEntityLookup { tileId -> ManagedTileEntityIds.find(level, matchId, tileId) }

        /**
         * 以實體 UUID 直接找牌，給不屬於任何對局的預覽牌使用。
         *
         * @param level 牌所在的伺服器世界。
         * @return 查找方式。
         */
        fun byEntityId(level: ServerLevel): TileEntityLookup = TileEntityLookup { tileId -> level.getEntity(tileId.toJavaUuid()) as? MahjongTileEntity }
    }
}
