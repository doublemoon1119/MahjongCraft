package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer

/**
 * 在玩家進入伺服器之前讀取他上次離開時的資料，例如位置與背包。
 *
 * 這個版本的原版在加入流程中讀取，所以不做任何事。
 *
 * @param server 目前伺服器。
 * @param player 要加入的玩家。
 */
@Suppress("UnusedParameter") // 與其他版本的同名函式保持相同參數。
internal fun loadPlayerDataBeforeJoining(server: MinecraftServer, player: ServerPlayer) = Unit
