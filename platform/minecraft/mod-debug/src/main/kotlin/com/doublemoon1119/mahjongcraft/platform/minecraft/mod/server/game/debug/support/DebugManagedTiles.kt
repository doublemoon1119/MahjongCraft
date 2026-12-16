package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 在伺服器的各個世界找 [matchId] 這一場的 [tileId] 這張牌。在伺服器執行緒呼叫。
 *
 * @param server 伺服器。
 * @param matchId 牌所屬的場次。
 * @param tileId 邏輯牌識別碼。
 * @return 牌。找不到時為 null。
 */
internal fun findManagedTile(server: MinecraftServer, matchId: Uuid, tileId: Uuid): MahjongTileEntity? = server.allLevels.firstNotNullOfOrNull { level -> ManagedTileEntityIds.find(level, matchId, tileId) }
