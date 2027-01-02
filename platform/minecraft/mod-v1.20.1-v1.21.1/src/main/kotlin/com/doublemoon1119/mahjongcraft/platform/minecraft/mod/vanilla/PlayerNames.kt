package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player

/** 玩家在聊天室顯示的名字，包含隊伍的前後綴。 */
internal val Player.shownName: Component get() = displayName ?: name
