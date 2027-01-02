package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.players.NameAndId

/**
 * 在玩家進入伺服器之前讀取他上次離開時的資料，例如位置與背包。
 *
 * 這個版本的原版在真人玩家的設定階段讀取。機器人沒有設定階段，所以由這裡讀取。初次加入的玩家沒有資料，不做任何事。
 *
 * @param server 目前伺服器。
 * @param player 要加入的玩家。
 */
internal fun loadPlayerDataBeforeJoining(server: MinecraftServer, player: ServerPlayer) {
    server.playerList.loadPlayerData(NameAndId(player.gameProfile)).ifPresent(player::loadSavedData)
}
