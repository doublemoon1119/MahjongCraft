package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.level.ServerPlayer

/** 讓略過建構子的玩家也有 [messageReceiver]。這個版本的收件對象就是玩家自己，不需要補。 */
@Suppress("UnusedReceiverParameter")
fun ServerPlayer.prepareMessageReceiver() = Unit
